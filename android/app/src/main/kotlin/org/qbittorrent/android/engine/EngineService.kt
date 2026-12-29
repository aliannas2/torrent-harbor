// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject
import org.qbittorrent.android.MainActivity
import org.qbittorrent.android.QbtApplication
import org.qbittorrent.android.R
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.api.QbtApiClient
import org.qbittorrent.android.api.endpoints.AppApi
import org.qbittorrent.android.api.endpoints.TransferApi
import java.io.File

/** Only production owner of the bridge; one engine lifetime in a dedicated :engine process. */
class EngineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clients = mutableMapOf<IBinder, Messenger>()
    private lateinit var runtime: EngineRuntime
    private var seq = 0
    private var terminal = false
    private var foreground = false
    private var networkPolicy = NetworkPolicyState.CHECKING
    private var networkBlocks = emptySet<NetworkBlock>()
    private var downloadPath: String? = null
    private var readyReported = false
    private val terminalReceived = CompletableDeferred<Unit>()
    private var stopRequestedAt: Long? = null
    private val began = SystemClock.elapsedRealtime()
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.sendingUid == Process.myUid()) when (message.what) {
            EngineIpc.REGISTER -> message.replyTo?.let { client ->
                clients[client.binder] = client
                try { client.binder.linkToDeath({ Handler(mainLooper).post { clients.remove(client.binder) } }, 0) }
                catch (_: RemoteException) { clients.remove(client.binder) }
                publish(runtime.state.value)
            }
            EngineIpc.STOP -> requestStop()
            EngineIpc.TERMINAL_RECEIVED -> if (terminal) terminalReceived.complete(Unit)
        }
        true
    })

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.engine_notification_channel), NotificationManager.IMPORTANCE_LOW))
        val keys = Credentials(this)
        val app = application as QbtApplication
        fun client(port: Int) = QbtApiClient(port, requestTimeoutMillis = 3_000) {
            try { keys.read() } catch (_: EngineFailure) { null }
        }
        runtime = EngineRuntime(scope, { withContext(Dispatchers.IO) { loadEngineBridge(this@EngineService) } }, prepare = {
            withContext(Dispatchers.IO) {
                val root = noBackupFilesDir.canonicalFile
                val storage = try { app.downloadStorage.forStartup() } catch (_: java.io.IOException) {
                    throw EngineFailure(FailureReason.STORAGE_UNAVAILABLE)
                }
                val selected = storage.availableSelection ?: throw EngineFailure(FailureReason.STORAGE_UNAVAILABLE)
                val profile = app.downloadStorage.profile
                val downloads = File(selected.path)
                val username = SessionCredentials.generate(16)
                val session = EngineSession(profile, downloads, chooseLoopbackPort(), username, SessionCredentials.generate(32))
                val python = PythonRuntime.executable(this@EngineService)
                val pending = if (python != null) PythonRuntime.prepare(this@EngineService, profile) else emptyMap()
                EngineConfigWriter(root, storage.roots.map { File(it.path) })
                    .write(profile, downloads, session.port, username, python, pending.keys)
                pending.values.forEach { java.nio.file.Files.delete(it.toPath()) }
                session
            }
        }, ready = { session ->
            withContext(Dispatchers.IO) { EngineReadiness(keys).await(session) }
            val expected = session.downloads.path
            if (AppApi(client(session.port)).defaultSavePath().trimEnd('/') != expected)
                throw EngineFailure(FailureReason.INVALID_CONFIG)
            downloadPath = expected
        }, now = SystemClock::elapsedRealtime, terminal = {
            terminal = true
            // Send terminal state before ending only this engine process; never reuse a Qt lifetime.
            publish(runtime.state.value)
            scope.launch {
                // A cold Activity may still be binding when a missing library fails immediately.
                // Wait only for delivery of terminal state, never for a new native lifetime.
                leaveForeground()
                val deliveryBudget = stopRequestedAt?.let {
                    (10_000 - (SystemClock.elapsedRealtime() - it)).coerceIn(0, 2000)
                } ?: if ((runtime.state.value as? EngineState.Failed)?.reason == FailureReason.STOP_TIMEOUT) 0 else 2000L
                withTimeoutOrNull(deliveryBudget) { terminalReceived.await() }
                stopSelf()
                Process.killProcess(Process.myPid())
            }
        })
        scope.launch {
            runtime.state.collectLatest { state ->
                publish(state)
                if (state is EngineState.Running) coroutineScope {
                    val client = client(state.port)
                    val api = TransferApi(client)
                    val settings = app.networkSettings
                    launch { ManagedTrackers(this@EngineService, app.managedTrackerSettings, AppApi(client)).run() }
                    launch {
                        val appApi = AppApi(client)
                        app.downloadStorage.states.map { it.availableSelection?.path }.distinctUntilChanged().collectLatest { path ->
                            while (path != null && path != downloadPath) {
                                // Finish one bounded request before accepting a newer selection.
                                val applied = withContext(NonCancellable) {
                                    try {
                                        appApi.setPreferences(buildJsonObject { put("save_path", path) })
                                        appApi.defaultSavePath().trimEnd('/') == path
                                    } catch (_: ApiError) { false }
                                }
                                if (applied) {
                                    downloadPath = path
                                    if (runtime.state.value == state) publish(state)
                                } else delay(2_000)
                            }
                        }
                    }
                    NetworkPolicy(setHold = { paused ->
                        if (paused) api.pauseSession(networkPolicy = true) else api.resumeSession(networkPolicy = true)
                    }, publish = { updated ->
                        if (runtime.state.value == state && networkPolicy != updated) {
                            networkPolicy = updated
                            publish(state)
                        }
                    }).run(combine(defaultNetwork(this@EngineService), settings.choices) { link, choices ->
                        link.blocks(choices)
                    }.distinctUntilChanged().onEach { blocks ->
                        networkBlocks = blocks
                        // The hold is unchanged when only the reason changes, so NetworkPolicy does not publish it.
                        if (blocks.isNotEmpty() && networkPolicy == NetworkPolicyState.PAUSED && runtime.state.value == state) publish(state)
                    }.map { it.isNotEmpty() })
                }
            }
        }
    }
    override fun onBind(intent: Intent?): IBinder = messenger.binder
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) requestStop() else runtime.start(::showForeground)
        return START_NOT_STICKY
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        // Relinquish foreground status immediately. The started service owns the bounded native
        // save until terminal delivery and stopSelf(), even if no UI client is bound.
        leaveForeground()
        requestStop(budget = true)
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun requestStop(budget: Boolean = false) {
        if (stopRequestedAt == null) stopRequestedAt = SystemClock.elapsedRealtime()
        runtime.stop(budget)
    }

    private fun showForeground() {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        try {
            startForeground(NOTIFICATION, notification(runtime.state.value), serviceType)
        } catch (_: IllegalStateException) {
            throw EngineFailure(FailureReason.FOREGROUND_START_DENIED)
        } catch (_: SecurityException) {
            throw EngineFailure(FailureReason.FOREGROUND_START_DENIED)
        }
        foreground = true
    }
    private fun leaveForeground() {
        if (!foreground) return
        foreground = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }
    private fun notification(state: EngineState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, EngineService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.engine_title)).setContentText(getString(state.messageResource()))
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.engine_stop_action), stop).build()).build()
    }
    private fun publish(runtimeState: EngineState) {
        val state = if (runtimeState is EngineState.Running) runtimeState.copy(networkPolicy = networkPolicy, downloadPath = downloadPath,
            networkBlocks = if (networkPolicy == NetworkPolicyState.PAUSED) networkBlocks else emptySet()) else runtimeState
        val data = EngineIpc.encode(state).apply { putInt("pid", Process.myPid()) }
        clients.entries.removeAll { (_, client) ->
            try { client.send(Message.obtain(null, EngineIpc.STATE).apply { this.data = data }); false }
            catch (_: RemoteException) { true }
        }
        val name = data.getString("state")
        Log.i("QbtEngine", JSONObject().put("schema", 1).put("event", "engine_state")
            .put("component", "service").put("pid", Process.myPid()).put("generation", 1)
            .put("seq", ++seq).put("elapsed_ms", SystemClock.elapsedRealtime() - began)
            .put("state", name).put("reason", data.getString("reason") ?: "NONE")
            .put("resumable", data.getBoolean("resumable")).put("network_policy", data.getString("network_policy")).toString())
        if (state is EngineState.Running && !readyReported) {
            readyReported = true
            Log.i("QbtEngine", JSONObject().put("schema", 1).put("event", "engine_api_ready")
                .put("component", "service").put("pid", Process.myPid()).put("generation", 1)
                .put("seq", ++seq).put("elapsed_ms", SystemClock.elapsedRealtime() - began)
                .put("state", "RUNNING").put("reason", "NONE").put("resumable", false)
                .put("engine_version", state.version).put("api_version", state.apiVersion)
                .put("ABI", Build.SUPPORTED_ABIS.first()).put("lock_sha256", getString(R.string.toolchain_lock_sha256)).toString())
        }
        if (foreground && !terminal) getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(state))
    }
    companion object {
        private const val CHANNEL = "engine"
        private const val NOTIFICATION = 1
        private const val ACTION_STOP = "io.github.aliannas2.torrentharbor.STOP_ENGINE"
    }
}

internal fun EngineState.messageResource(): Int = when (this) {
    is EngineState.Stopped -> if (reason == "budget") R.string.engine_budget else R.string.engine_stopped
    EngineState.Starting -> R.string.engine_starting
    is EngineState.Running -> R.string.engine_running
    EngineState.Stopping -> R.string.engine_stopping
    is EngineState.Failed -> when (reason) {
        FailureReason.ENGINE_NOT_PACKAGED -> R.string.engine_not_packaged
        FailureReason.STORAGE_UNAVAILABLE -> R.string.engine_storage_unavailable
        FailureReason.STOP_TIMEOUT -> R.string.engine_stop_timeout
        FailureReason.AUTH_FAILED -> R.string.engine_auth_failed
        FailureReason.IDENTITY_MISMATCH -> R.string.engine_identity_mismatch
        FailureReason.READY_TIMEOUT -> R.string.engine_ready_timeout
        FailureReason.KILLED -> R.string.engine_killed
        FailureReason.FOREGROUND_START_DENIED -> R.string.engine_foreground_start_denied
        else -> R.string.engine_start_failed
    }
}

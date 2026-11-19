// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.content.*
import android.os.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UI-process facade. Never casts a local Binder or calls JNI. Commands come from a visible UI. */
class EngineController(private val context: Context) {
    private val mutableState = MutableStateFlow<EngineState>(EngineState.Failed(FailureReason.ENGINE_NOT_PACKAGED))
    val state = mutableState.asStateFlow()
    @Volatile var servicePid: Int? = null
        private set
    private var service: Messenger? = null
    private var bound = false
    private var startWhenConnected = false
    private val receiver = Messenger(Handler(Looper.getMainLooper()) { message ->
        if (message.what == EngineIpc.STATE && message.sendingUid == Process.myUid()) {
            try {
                mutableState.value = EngineIpc.decode(message.data)
                servicePid = message.data.getInt("pid")
                if (state.value is EngineState.Failed || state.value is EngineState.Stopped) send(EngineIpc.TERMINAL_RECEIVED)
            } catch (_: IllegalArgumentException) { mutableState.value = EngineState.Failed(FailureReason.CORE_EXIT, true) }
        }
        true
    })
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = Messenger(binder)
            send(EngineIpc.REGISTER)
            if (startWhenConnected) { startWhenConnected = false; send(EngineIpc.START) }
        }
        override fun onServiceDisconnected(name: ComponentName) { died() }
        override fun onBindingDied(name: ComponentName) { died() }
        override fun onNullBinding(name: ComponentName) { died() }
    }
    fun connect() {
        if (!bound) bound = context.bindService(Intent(context, EngineService::class.java), connection, 0)
    }
    fun start() {
        if (state.value == EngineState.Starting || state.value == EngineState.Stopping || state.value is EngineState.Running) return
        // A terminal service kills its own process. Rebinding after death creates a fresh lifetime.
        startWhenConnected = true
        if (service != null && (state.value is EngineState.Failed || state.value is EngineState.Stopped)) return
        try {
            context.startForegroundService(Intent(context, EngineService::class.java))
            connect()
            if (service != null) { startWhenConnected = false; send(EngineIpc.START) }
        } catch (_: IllegalStateException) { mutableState.value = EngineState.Failed(FailureReason.CORE_START) }
          catch (_: SecurityException) { mutableState.value = EngineState.Failed(FailureReason.CORE_START) }
    }
    fun stop() { send(EngineIpc.STOP) }
    fun disconnect() {
        if (bound) context.unbindService(connection)
        bound = false; service = null
    }
    private fun send(command: Int) {
        try { service?.send(Message.obtain(null, command).apply { replyTo = receiver }) }
        catch (_: RemoteException) { died() }
    }
    private fun died() {
        // BIND_AUTO_CREATE must not create an automatic restart loop.
        disconnect()
        if (state.value is EngineState.Running || state.value == EngineState.Starting || state.value == EngineState.Stopping)
            mutableState.value = EngineState.Failed(FailureReason.KILLED, true)
        if (startWhenConnected) start()
    }
}

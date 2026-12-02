// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.export

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import org.qbittorrent.android.R
import org.qbittorrent.android.api.model.TorrentFile
import org.qbittorrent.android.api.model.TorrentProperties
import org.qbittorrent.android.data.DetailsRepository
import org.qbittorrent.android.data.TransferBackend
import org.qbittorrent.android.data.export.ExportCatalog
import org.qbittorrent.android.data.export.ExportRepository
import org.qbittorrent.android.ui.components.HarborScaffold
import org.qbittorrent.android.ui.components.HarborTopBar

const val EXPORT_ROUTE = "export/{hash}"

fun exportRoute(hash: String) = "export/$hash"

/**
 * Registers [EXPORT_ROUTE]. [backend] is the RUNNING session's backend or the fakeEngine fixture;
 * without one, [stopped] (the engine gate) is shown under the export top bar.
 */
fun NavGraphBuilder.exportDestinations(backend: TransferBackend?, session: String?, back: () -> Unit,
                                       stopped: @Composable () -> Unit) {
    composable(EXPORT_ROUTE, listOf(navArgument("hash") { type = NavType.StringType })) { entry ->
        val hash = entry.arguments?.getString("hash").orEmpty()
        if (backend == null) HarborScaffold(topBar = { HarborTopBar(stringResource(R.string.export_title), onBack = back) }) { p ->
            Box(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p)) { stopped() }
        } else {
            val snapshot by backend.sync.snapshot.collectAsStateWithLifecycle()
            ExportRoute(hash, DetailsCatalog(backend.details), "${session ?: "fixture"}-$hash", back,
                torrentState = snapshot.torrents[hash]?.state, fixture = backend.fixture)
        }
    }
}

private class DetailsCatalog(private val details: DetailsRepository) : ExportCatalog {
    override suspend fun properties(hash: String): TorrentProperties = details.properties(hash)
    override suspend fun files(hash: String): List<TorrentFile> = details.files(hash)
}

/** Initial picker location: primary shared storage → Documents, a folder Android accepts as a tree. */
private val DOCUMENTS_HINT: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

/** Export screen bound to WorkManager jobs, the persisted tree and the system picker. */
@Composable
fun ExportRoute(hash: String, catalog: ExportCatalog, key: String, back: () -> Unit,
                torrentState: String? = null, fixture: Boolean = false) {
    val context = LocalContext.current
    val repository = remember(context) { ExportRepository(context) }
    val viewModel: ExportViewModel = viewModel(key = "export-$key",
        factory = viewModelFactory { initializer { ExportViewModel(hash, catalog, repository, repository) } })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        viewModel.onFolderPicked(tree?.toString())
    }
    val actions = remember(viewModel, picker) {
        ExportActions(back = back, reload = viewModel::reload, chooseFolder = { picker.launch(DOCUMENTS_HINT) },
            selectPolicy = viewModel::selectPolicy, confirmReplace = viewModel::confirmReplace,
            dismissReplace = viewModel::dismissReplace, export = viewModel::export, cancel = viewModel::cancel,
            openFolder = {
                val tree = viewModel.state.value.destination?.tree?.let(Uri::parse)
                val folder = tree?.let { DocumentsContract.buildDocumentUriUsingTree(it, DocumentsContract.getTreeDocumentId(it)) }
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW)
                        .setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (_: ActivityNotFoundException) { viewModel.onOpenFolderFailed() }
                catch (_: SecurityException) { viewModel.onOpenFolderFailed() }
            })
    }
    ExportScreen(state, actions, torrentState = torrentState, fixture = fixture)
}

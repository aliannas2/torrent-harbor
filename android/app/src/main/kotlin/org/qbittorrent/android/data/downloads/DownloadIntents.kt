// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data.downloads

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.qbittorrent.android.MainActivity
import org.qbittorrent.android.QbtApplication
import org.qbittorrent.android.R

private val Context.downloadsAuthority get() = "$packageName.documents"

private fun Context.downloadDocuments() = DownloadDocuments {
    (applicationContext as QbtApplication).downloadStorage.roots(create = false)
}

internal suspend fun openDownloadFolder(context: Context, path: String? = null) {
    val id = withContext(Dispatchers.IO) {
        path?.let(::File)?.takeIf { it.isDirectory }?.let(context.downloadDocuments()::idFor)
    }
    if (id != null && context.tryLaunch(folderView(
            DocumentsContract.buildDocumentUri(context.downloadsAuthority, id), DocumentsContract.Document.MIME_TYPE_DIR,
        ).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))) return

    val root = folderView(DocumentsContract.buildRootUri(context.downloadsAuthority, DOWNLOADS_ROOT),
        DocumentsContract.Root.MIME_TYPE_ITEM)
    if (!context.tryLaunch(root)) context.downloadMessage(R.string.downloads_no_files_app)
}

private fun folderView(uri: Uri, type: String) = Intent(Intent.ACTION_VIEW).apply {
    setDataAndType(uri, type)
    // DocumentsUI otherwise reuses the task for this URI, including any folder browsed to since.
    addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
}

internal suspend fun openDownloadedFile(context: Context, path: String) {
    val file = File(path)
    val id = withContext(Dispatchers.IO) {
        file.takeIf { it.isFile }?.let(context.downloadDocuments()::idFor)
    }
    if (id == null) {
        context.downloadMessage(R.string.downloads_file_unavailable)
        return
    }
    val uri = DocumentsContract.buildDocumentUri(context.downloadsAuthority, id)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType(file.name))
        clipData = ClipData.newRawUri(file.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val ownAddActivity = ComponentName(context, MainActivity::class.java)
    // The app's Add activity also accepts .torrent and generic binary content.
    if (context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY).none {
            ComponentName(it.activityInfo.packageName, it.activityInfo.name) != ownAddActivity
        }) {
        context.downloadMessage(R.string.downloads_no_viewer)
        return
    }
    val chooser = Intent.createChooser(view, context.getText(R.string.downloads_open_file)).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ownAddActivity))
    }
    if (!context.tryLaunch(chooser)) context.downloadMessage(R.string.downloads_no_viewer)
}

private fun Context.tryLaunch(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) { false }
  catch (_: SecurityException) { false }

private fun Context.downloadMessage(message: Int) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

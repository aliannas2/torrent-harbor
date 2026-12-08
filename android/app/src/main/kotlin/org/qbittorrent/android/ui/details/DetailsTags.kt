// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.details

/**
 * Details screen tags (docs/UI-TEST-TAGS.md). Keys are torrent file keys, tracker URLs and peer keys
 * as the engine reports them. Dialog-internal tags (`confirm-*`, `*-input`, `delete-files`, `share-*`)
 * are shared with other screens and keep their names.
 */
object DetailsTags {
    const val SCREEN = "details"
    const val NAME = "details.name"
    const val TOGGLE_START = "details.action.start"
    const val TOGGLE_STOP = "details.action.stop"
    const val MENU = "details.menu"
    const val MENU_LIMITS = "details.menu.limits"
    const val MENU_LOCATION_RENAME = "details.menu.location_rename"
    const val MENU_RECHECK = "details.menu.recheck"
    const val MENU_REANNOUNCE = "details.menu.reannounce"
    const val MENU_FORCE_START = "details.menu.force_start"
    const val MENU_OPEN_FOLDER = "details.menu_open_folder"
    const val MENU_OPEN_FILE = "details.menu_open_file"
    const val MENU_EXPORT = "details.menu.export"
    const val MENU_EXPORT_FILES = "details.menu.export_files"
    const val MENU_COPY_MAGNET = "details.menu.copy_magnet"
    const val MENU_DELETE = "details.menu.delete"
    const val LIMITS_SHEET = "details.limits_sheet"
    const val LIMIT_DOWNLOAD = "details.limits.download"
    const val LIMIT_UPLOAD = "details.limits.upload"
    const val LIMIT_SHARE = "details.limits.share"
    const val LOCATION_SHEET = "details.location_sheet"
    const val LOCATION_MOVE = "details.location.move"
    const val LOCATION_RENAME = "details.location.rename"
    const val DELETE_SHEET = "details.delete_sheet"
    const val DELETE_CANCEL = "details.delete.cancel"
    const val REMOVED = "details.removed"
    const val TAB_ERROR = "details.tab_error"
    const val MESSAGE = "details.message"
    const val HEADER = "details.header"
    const val PROGRESS = "details.header.progress"
    const val PIECES = "details.header.pieces"
    const val STAT_DOWNLOAD_LIMIT = "details.stat.download_limit"
    const val STAT_UPLOAD_LIMIT = "details.stat.upload_limit"
    const val STAT_SHARE_LIMITS = "details.stat.share_limits"
    const val STAT_SAVE_PATH = "details.stat.save_path"
    const val TRACKERS_ADD = "details.trackers.add"
    const val TRACKERS_REANNOUNCE = "details.trackers.reannounce_all"

    fun tab(tab: DetailsTab) = "details.tab.${tab.key}"
    /** The scrolling content of the selected tab. */
    fun content(tab: DetailsTab) = "details.${tab.key}"
    fun file(key: String) = "details.file.$key"
    fun filePriority(key: String) = "details.file.$key.priority"
    fun fileRename(key: String) = "details.file.$key.rename"
    fun priority(name: String) = "details.file.priority.$name"
    fun tracker(url: String) = "details.tracker.$url"
    fun trackerEdit(url: String) = "details.tracker.$url.edit"
    fun trackerRemove(url: String) = "details.tracker.$url.remove"
    fun trackerReannounce(url: String) = "details.tracker.$url.reannounce"
    fun peer(key: String) = "details.peer.$key"
    fun peerBan(key: String) = "details.peer.$key.ban"

    private val DetailsTab.key get() = when (this) {
        DetailsTab.GENERAL -> "overview"
        DetailsTab.FILES -> "files"
        DetailsTab.TRACKERS -> "trackers"
        DetailsTab.PEERS -> "peers"
    }
}

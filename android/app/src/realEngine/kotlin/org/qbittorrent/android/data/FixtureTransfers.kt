// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.data

import android.content.Context

/** The default flavor never packages fixture transfer data. */
@Suppress("UNUSED_PARAMETER")
internal fun fixtureTransferBackend(context: Context): TransferBackend? = null

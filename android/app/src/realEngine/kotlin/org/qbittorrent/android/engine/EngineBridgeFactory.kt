// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

internal fun loadEngineBridge(): LifecycleBridge = NativeBridge.load()

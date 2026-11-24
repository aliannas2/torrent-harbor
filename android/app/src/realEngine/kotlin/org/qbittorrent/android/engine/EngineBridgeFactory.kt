// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

internal fun loadEngineBridge(service: android.app.Service): LifecycleBridge = NativeBridge.load(service)

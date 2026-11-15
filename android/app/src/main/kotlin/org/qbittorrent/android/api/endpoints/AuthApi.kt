// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.api.endpoints
import org.qbittorrent.android.api.QbtApiClient

/** authcontroller.cpp: cookie bootstrap only; credentials never persisted here. */
class AuthApi(private val client: QbtApiClient) {
    suspend fun login(username: String, password: String) {
        client.clearSession()
        client.post("auth", "login", mapOf("username" to username, "password" to password), cookieSession = true)
    }
    suspend fun logout() {
        try { client.post("auth", "logout", cookieSession = true) } finally { client.clearSession() }
    }
}

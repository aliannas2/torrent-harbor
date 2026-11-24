// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.engine

import android.app.Service
import android.system.ErrnoException
import android.system.Os

/** Prepares Qt Core's own JNI_OnLoad (QtAndroidPrivate::initJNI) in the :engine process.
 *
 * Qt's supported service bootstrap (QtServiceBase -> startQtAndroidPlugin) lives in the Qt Gui
 * Android platform plugin, which this headless build does not contain. Qt Core needs only what
 * QtServiceLoader would have given it: the service and the app class loader on QtNative, plus the
 * HOME/TMPDIR environment QtLoader sets. No credentials are passed through the environment.
 */
internal object QtRuntime {
    private const val QT_NATIVE = "org.qtproject.qt.android.QtNative"

    fun prepare(service: Service) {
        val qtNative = try { Class.forName(QT_NATIVE, false, service.classLoader) }
            catch (_: ClassNotFoundException) { throw UnsatisfiedLinkError("engine not packaged") }
        try {
            // Package-private in Qt 6.10.0 QtNative.java; called exactly as QtLoader/QtServiceLoader do.
            qtNative.getDeclaredMethod("setClassLoader", ClassLoader::class.java)
                .apply { isAccessible = true }.invoke(null, service.classLoader)
            qtNative.getDeclaredMethod("setService", Service::class.java)
                .apply { isAccessible = true }.invoke(null, service)
            Os.setenv("HOME", service.filesDir.absolutePath, true)
            Os.setenv("TMPDIR", service.cacheDir.absolutePath, true)
        } catch (_: ReflectiveOperationException) { throw EngineFailure(FailureReason.JNI_INIT) }
          catch (_: ErrnoException) { throw EngineFailure(FailureReason.JNI_INIT) }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import android.content.Context
import android.os.Process
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.engine.*

/** Run against fakeEngineDebug: actual remote service + stub bridge from fakeEngine source set. */
class EngineServiceDeviceTest {
    @Test fun stubServicePublishesFailureAcrossRealBinderBoundary() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        check(context.packageName.contains("fakeEngine")) { "This test requires the labelled fakeEngine flavor" }
        val controller = (context.applicationContext as QbtApplication).engineController
        ActivityScenario.launch(MainActivity::class.java).use {
            withTimeout(15_000) {
                while (controller.servicePid == null || controller.state.value !is EngineState.Failed) delay(50)
            }
            assertNotEquals(Process.myPid(), controller.servicePid)
            assertEquals(FailureReason.ENGINE_NOT_PACKAGED, (controller.state.value as EngineState.Failed).reason)
            val firstPid = controller.servicePid
            instrumentation.runOnMainSync { controller.start() }
            withTimeout(15_000) {
                while (controller.servicePid == firstPid || controller.state.value !is EngineState.Failed) delay(50)
            }
            assertNotEquals(firstPid, controller.servicePid)
            assertEquals(FailureReason.ENGINE_NOT_PACKAGED, (controller.state.value as EngineState.Failed).reason)
        }
    }
    @Test fun keystoreRoundTripAndTamperFailClosed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Separate test file directory and alias: never overwrite the engine's stored API key.
        val privateContext = object : android.content.ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = File(context.noBackupFilesDir, "credential-test").apply { mkdirs() }
        }
        val file = File(privateContext.noBackupFilesDir, "engine-api-key.enc")
        file.delete()
        try {
            val keys = Credentials(privateContext, "qbt-engine-credential-test")
            assertNull(keys.read())
            keys.write("test-only-key")
            assertEquals("test-only-key", Credentials(privateContext, "qbt-engine-credential-test").read())
            assertFalse(file.readText().contains("test-only-key"))
            val bytes = file.readBytes(); bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte(); file.writeBytes(bytes)
            try { keys.read(); fail("Tampered ciphertext accepted") }
            catch (failure: EngineFailure) { assertEquals(FailureReason.CREDENTIAL_STORE, failure.reason) }
        } finally {
            file.delete()
            java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("qbt-engine-credential-test")
        }
    }
}

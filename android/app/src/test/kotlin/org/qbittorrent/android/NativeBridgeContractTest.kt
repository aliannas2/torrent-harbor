// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import java.lang.reflect.Modifier
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.engine.NativeBridge

class NativeBridgeContractTest {
    @Test fun jniDeclarationsMatchBridgeContractWithoutLoadingALibrary() {
        val expected = mapOf("startNative" to Boolean::class.javaPrimitiveType, "requestStop" to Void.TYPE,
            "state" to Int::class.javaPrimitiveType, "lastError" to String::class.java)
        val methods = NativeBridge::class.java.declaredMethods.filter { Modifier.isNative(it.modifiers) }
        assertEquals(expected.keys, methods.map { it.name }.toSet())
        methods.forEach { method ->
            assertFalse(Modifier.isStatic(method.modifiers))
            assertEquals(expected[method.name], method.returnType)
            assertEquals(if (method.name == "startNative") List(6) { String::class.java }
                else emptyList<Class<*>>(), method.parameterTypes.toList())
        }
    }
}

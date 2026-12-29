// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.qbittorrent.android.api.ApiError
import org.qbittorrent.android.data.NetworkChoices
import org.qbittorrent.android.engine.DefaultNetwork
import org.qbittorrent.android.engine.NetworkBlock
import org.qbittorrent.android.engine.NetworkLink
import org.qbittorrent.android.engine.NetworkPolicy
import org.qbittorrent.android.engine.NetworkPolicyState
import org.qbittorrent.android.engine.NetworkPolicyState.*

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkPolicyTest {
    private val wifi = NetworkLink(wifi = true, metered = false, usable = true)
    private val cellular = NetworkLink(cellular = true, usable = true)

    @Test fun defaultsAndInheritedVpnCapabilities() {
        val defaults = NetworkChoices()
        val both = wifi.copy(cellular = true)
        assertTrue(wifi.allows(defaults))
        assertFalse(wifi.allows(defaults.copy(wifi = false)))
        assertFalse(cellular.allows(defaults))
        assertFalse(cellular.allows(defaults.copy(cellular = true)))
        assertTrue(cellular.allows(defaults.copy(cellular = true, metered = true)))
        assertFalse(both.allows(defaults))
        assertTrue(both.allows(defaults.copy(cellular = true)))
        assertFalse(wifi.allows(null))
        assertFalse(wifi.copy(usable = false).allows(defaults))
        assertFalse(NetworkLink(usable = true).allows(NetworkChoices(true, true, true)))
    }

    @Test fun blocksNameEverythingTheUserMustChange() {
        val defaults = NetworkChoices()
        assertEquals(setOf(NetworkBlock.METERED), wifi.copy(metered = true).blocks(defaults)) // A hotspot.
        assertEquals(setOf(NetworkBlock.CELLULAR, NetworkBlock.METERED), cellular.blocks(defaults))
        assertEquals(setOf(NetworkBlock.METERED), cellular.blocks(defaults.copy(cellular = true)))
        assertEquals(setOf(NetworkBlock.WIFI), wifi.blocks(defaults.copy(wifi = false)))
        assertEquals(setOf(NetworkBlock.OFFLINE), NetworkLink().blocks(defaults))
        assertEquals(setOf(NetworkBlock.SYSTEM), NetworkLink(systemBlocked = true).blocks(defaults))
        assertEquals(setOf(NetworkBlock.UNSUPPORTED), wifi.copy(unsupported = true).blocks(NetworkChoices(true, true, true)))
        assertEquals(setOf(NetworkBlock.SETTINGS_UNREAD), wifi.blocks(null))
    }

    @Test fun defaultNetworkWaitsForBothCallbacksAndIgnoresOldNetworks() {
        val tracker = DefaultNetwork<String>()
        assertEquals(NetworkLink(), tracker.available("wifi"))
        assertNull(tracker.capabilities("wifi", wifi))
        assertEquals(wifi, tracker.blocked("wifi", false))
        assertNull(tracker.available("wifi"))
        assertEquals(NetworkLink(), tracker.available("cell"))
        assertNull(tracker.lost("wifi"))
        assertNull(tracker.blocked("wifi", true))
        assertNull(tracker.capabilities("wifi", wifi))
        assertNull(tracker.blocked("cell", false))
        assertEquals(cellular, tracker.capabilities("cell", cellular))
        assertEquals(NetworkLink(systemBlocked = true), tracker.blocked("cell", true))
        assertEquals(NetworkLink(), tracker.lost("cell"))
        assertNull(tracker.lost("cell"))
    }

    @Test fun blockedStartupLossReturnAndSettingChangesAreIdempotent() = runTest {
        val link = MutableStateFlow(NetworkLink())
        val choices = MutableStateFlow(NetworkChoices())
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        backgroundScope.launch {
            NetworkPolicy({ calls += it }, { states += it }).run(
                combine(link, choices) { value, settings -> !value.allows(settings) }
            )
        }
        runCurrent()
        choices.value = NetworkChoices(metered = true) // Still offline.
        runCurrent()
        assertEquals(listOf(true), calls)
        assertEquals(listOf(PAUSED), states)
        link.value = wifi
        runCurrent()
        choices.value = NetworkChoices(wifi = false)
        runCurrent()
        link.value = NetworkLink() // Loss changes the link, but the policy stays blocked.
        runCurrent()
        link.value = wifi
        runCurrent()
        choices.value = NetworkChoices()
        runCurrent()
        link.value = NetworkLink()
        runCurrent()
        link.value = wifi
        runCurrent()
        assertEquals(listOf(true, false, true, false, true, false), calls)
        assertEquals(listOf(PAUSED, ALLOWED, PAUSED, ALLOWED, PAUSED, ALLOWED), states)
    }

    @Test fun delayedFirstDecisionLeavesStartupHeldUntilAllowed() = runTest {
        val link = MutableStateFlow<NetworkLink?>(null)
        val choices = MutableStateFlow<NetworkChoices?>(null)
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        var nativeHold = true
        backgroundScope.launch {
            NetworkPolicy({
                calls += it
                nativeHold = it
            }, { states += it }).run(combine(link, choices) { network, settings ->
                network == null || !network.allows(settings)
            })
        }
        runCurrent()
        assertTrue(nativeHold)
        assertEquals(listOf(true), calls)
        assertEquals(listOf(PAUSED), states)
        link.value = wifi
        runCurrent()
        assertTrue(nativeHold)
        assertEquals(listOf(true), calls)
        choices.value = NetworkChoices()
        runCurrent()
        assertFalse(nativeHold)
        assertEquals(listOf(true, false), calls)
        assertEquals(listOf(PAUSED, ALLOWED), states)
    }

    @Test fun firstAllowedDecisionExplicitlyReleasesOnlyThePolicyHold() = runTest {
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        backgroundScope.launch {
            NetworkPolicy({ calls += it }, { states += it }).run(MutableStateFlow(false))
        }
        runCurrent()
        assertEquals(listOf(false), calls)
        assertEquals(listOf(ALLOWED), states)
    }

    @Test fun missingFirstObservationLeavesStartupHoldUntouched() = runTest {
        val observation = CompletableDeferred<Boolean>()
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        backgroundScope.launch {
            NetworkPolicy({ calls += it }, { states += it }).run(kotlinx.coroutines.flow.flow { emit(observation.await()) })
        }
        advanceTimeBy(10_000)
        runCurrent()
        assertTrue(calls.isEmpty())
        assertTrue(states.isEmpty())
        observation.complete(true)
        runCurrent()
        assertEquals(listOf(true), calls)
        assertEquals(listOf(PAUSED), states)
    }

    @Test fun lostFirstReleaseAcknowledgmentIsRetriedIdempotently() = runTest {
        val states = mutableListOf<NetworkPolicyState>()
        var releaseCalls = 0
        var nativeHold = true
        backgroundScope.launch {
            NetworkPolicy({
                assertFalse(it)
                nativeHold = false
                if (++releaseCalls == 1) throw ApiError.Io // Qt applied the release.
            }, { states += it }, retryMillis = 100).run(MutableStateFlow(false))
        }
        runCurrent()
        assertFalse(nativeHold)
        assertEquals(listOf(ERROR), states)
        advanceTimeBy(100)
        runCurrent()
        assertEquals(2, releaseCalls)
        assertEquals(listOf(ERROR, ALLOWED), states)
    }

    @Test fun latePauseReplyIsReconciledWithoutPublishingStaleStatus() = runTest {
        val blocked = MutableStateFlow(true)
        val pauseReply = CompletableDeferred<Unit>()
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        backgroundScope.launch {
            NetworkPolicy({
                calls += it
                if (it) pauseReply.await()
            }, { states += it }).run(blocked)
        }
        runCurrent()
        blocked.value = false
        runCurrent()
        assertEquals(listOf(true), calls)
        pauseReply.complete(Unit)
        runCurrent()
        assertEquals(listOf(true, false), calls)
        assertEquals(listOf(ALLOWED), states)
    }

    @Test fun rejectedPauseRetriesWhileTheNetworkStaysBlocked() = runTest {
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        backgroundScope.launch {
            NetworkPolicy({
                calls += it
                if (calls.size == 1) throw ApiError.Forbidden
            }, { states += it }, retryMillis = 100).run(MutableStateFlow(true))
        }
        runCurrent()
        assertEquals(listOf(ERROR), states)
        advanceTimeBy(100)
        runCurrent()
        assertEquals(listOf(true, true), calls)
        assertEquals(listOf(ERROR, PAUSED), states)
    }

    @Test fun failedPauseAndResumeRetryWithoutLosingOwnership() = runTest {
        val blocked = MutableStateFlow(true)
        val calls = mutableListOf<Boolean>()
        val states = mutableListOf<NetworkPolicyState>()
        backgroundScope.launch {
            NetworkPolicy({
                calls += it
                if (calls.size <= 2) throw ApiError.Io
            }, { states += it }, retryMillis = 100).run(blocked)
        }
        runCurrent()
        assertEquals(listOf(ERROR), states)
        blocked.value = false
        runCurrent()
        assertEquals(listOf(true, false), calls)
        assertEquals(listOf(ERROR, ERROR), states)
        advanceTimeBy(99)
        runCurrent()
        assertEquals(2, calls.size)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(true, false, false), calls)
        assertEquals(listOf(ERROR, ERROR, ALLOWED), states)
    }
}

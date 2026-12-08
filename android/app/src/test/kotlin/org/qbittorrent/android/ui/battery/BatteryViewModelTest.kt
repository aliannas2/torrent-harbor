// SPDX-License-Identifier: GPL-3.0-or-later
@file:OptIn(ExperimentalCoroutinesApi::class)

package org.qbittorrent.android.ui.battery

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class FakePower(var unrestricted: Boolean = false) : BatteryOptimizations {
    override fun isUnrestricted() = unrestricted
}

internal class MemoryStore : BatteryPromptStore {
    override var snoozedUntilMillis = 0L
    override var neverAsk = false
}

class BatteryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val power = FakePower()
    private val store = MemoryStore()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // Virtual time doubles as the wall clock, so snooze deadlines follow advanceTimeBy.
    private fun TestScope.model() = BatteryViewModel(power, store, clock = { testScheduler.currentTime })

    @Test fun restrictedShowsThePrompt() = runTest(dispatcher) {
        val vm = model()
        assertEquals(BatteryUiState(unrestricted = false, prompt = true), vm.state.value)
    }

    @Test fun alreadyUnrestrictedNeverPrompts() = runTest(dispatcher) {
        power.unrestricted = true
        val vm = model()
        assertEquals(BatteryUiState(unrestricted = true), vm.state.value)
    }

    @Test fun notNowSnoozesForSevenDaysThenReturnsByItself() = runTest(dispatcher) {
        val vm = model()
        vm.notNow()
        assertFalse(vm.state.value.prompt)
        assertEquals(BatteryViewModel.SNOOZE_MILLIS, store.snoozedUntilMillis)
        advanceTimeBy(BatteryViewModel.SNOOZE_MILLIS - 1)
        vm.refresh()
        runCurrent()
        assertFalse("a resume inside the snooze keeps it hidden", vm.state.value.prompt)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(vm.state.value.prompt)
    }

    @Test fun snoozeSurvivesANewModel() = runTest(dispatcher) {
        model().notNow()
        advanceTimeBy(BatteryViewModel.SNOOZE_MILLIS / 2)
        val next = model()
        assertFalse(next.state.value.prompt)
        advanceTimeBy(BatteryViewModel.SNOOZE_MILLIS / 2)
        runCurrent()
        assertTrue(next.state.value.prompt)
    }

    @Test fun neverAskStopsThePromptButKeepsTheStatus() = runTest(dispatcher) {
        val vm = model()
        vm.neverAsk()
        advanceTimeBy(10 * BatteryViewModel.SNOOZE_MILLIS)
        vm.refresh()
        runCurrent()
        assertTrue(store.neverAsk)
        assertEquals(BatteryUiState(unrestricted = false, prompt = false), vm.state.value)
        assertFalse(model().state.value.prompt)
    }

    @Test fun allowedFromTheCardHidesItOnResumeAndOffersThePhoneStepOnce() = runTest(dispatcher) {
        val vm = model()
        vm.requestOpened()
        vm.refresh()
        assertTrue("the user declined in the system dialog", vm.state.value.prompt)
        power.unrestricted = true
        vm.refresh()
        assertEquals(BatteryUiState(unrestricted = true, prompt = false, oemStep = true), vm.state.value)
        vm.oemStepDone()
        vm.refresh()
        assertEquals(BatteryUiState(unrestricted = true), vm.state.value)
    }

    @Test fun allowedElsewhereHidesThePromptWithoutThePhoneStep() = runTest(dispatcher) {
        val vm = model()
        power.unrestricted = true
        vm.refresh()
        assertEquals(BatteryUiState(unrestricted = true), vm.state.value)
    }

    @Test fun revokedLaterShowsRestrictedAgain() = runTest(dispatcher) {
        power.unrestricted = true
        val vm = model()
        power.unrestricted = false
        vm.refresh()
        assertFalse(vm.state.value.unrestricted)
        assertTrue(vm.state.value.prompt)
    }

    @Test fun unavailableRequestSwitchesToAppSettings() = runTest(dispatcher) {
        val vm = model()
        vm.requestUnavailable()
        assertTrue(vm.state.value.requestUnavailable)
        assertTrue(vm.state.value.prompt)
    }
}

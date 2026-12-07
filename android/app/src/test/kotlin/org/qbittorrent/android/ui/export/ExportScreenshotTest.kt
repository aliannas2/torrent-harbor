// SPDX-License-Identifier: GPL-3.0-or-later
package org.qbittorrent.android.ui.export

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.qbittorrent.android.ui.createJvmComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.qbittorrent.android.data.export.ChosenFolder
import org.qbittorrent.android.data.export.ConflictPolicy
import org.qbittorrent.android.data.export.ExportFailure
import org.qbittorrent.android.data.export.ExportPhase
import org.qbittorrent.android.data.export.ExportProgress
import org.qbittorrent.android.data.export.ExportState
import org.qbittorrent.android.ui.theme.HarborTheme
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * UI-7 export goldens under src/test/screenshots, verified by every unit-test run. Re-record after an
 * intended visual change: ./gradlew recordRoborazziRealEngineDebug -Proborazzi.test.verify=false
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel5)
class ExportScreenshotTest(private val variant: Variant) {
    enum class Variant(val suffix: String, val dark: Boolean, val fontScale: Float) {
        LIGHT("light", false, 1f), DARK("dark", true, 1f), FONT_130("font130", false, 1.3f)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = Variant.entries.map { arrayOf<Any>(it) }
    }

    @get:Rule val compose = createJvmComposeRule()

    private val documents = ChosenFolder("content://synthetic/tree/documents", "Documents", canOpen = true)
    private val ready = ExportUiState(torrent = TorrentLoad.Ready("Synthetic fixture set", 4_249_832, 4), destination = documents)

    private fun show(state: ExportUiState, torrentState: String? = "stalledUP") {
        RuntimeEnvironment.setFontScale(variant.fontScale)
        compose.setContent {
            HarborTheme(darkTheme = variant.dark, dynamicColor = false) { ExportScreen(state, ExportActions(), torrentState = torrentState) }
        }
        compose.waitForIdle()
    }

    private fun capture(scene: String) = compose.onRoot().captureRoboImage("src/test/screenshots/${scene}_${variant.suffix}.png")

    private fun failed(failure: ExportFailure, scene: String) {
        show(ready.copy(job = ExportState.Failed(failure, exportedFiles = 1)))
        compose.onNodeWithTag(ExportTags.FAILURE).assertIsDisplayed()
        capture(scene)
    }

    @Test fun idleWithDestination() {
        show(ready)
        compose.onNodeWithTag(ExportTags.START).assertIsDisplayed()
        capture("export_idle")
    }

    @Test fun noDestination() {
        show(ready.copy(destination = null, pickerHint = true))
        compose.onNodeWithTag(ExportTags.DESTINATION_HINT).assertIsDisplayed()
        capture("export_no_destination")
    }

    @Test fun running() {
        show(ready.copy(job = ExportState.Running(ExportProgress(ExportPhase.COPYING, 1, 4, 524_288, 1_048_576, 2_097_152, 4_249_832))))
        compose.onNodeWithTag(ExportTags.CANCEL).assertIsDisplayed()
        capture("export_running")
    }

    @Test fun succeeded() {
        show(ready.copy(job = ExportState.Succeeded(exportedFiles = 4, skippedFiles = 0, exportedBytes = 4_249_832)))
        compose.onNodeWithTag(ExportTags.OPEN_FOLDER).assertIsDisplayed()
        capture("export_succeeded")
    }

    @Test fun notReady() {
        show(ExportUiState(torrent = TorrentLoad.NotReady("Synthetic fixture set", NotReadyReason.DOWNLOADING, 0.42), destination = documents),
            torrentState = "downloading")
        compose.onNodeWithTag(ExportTags.UNAVAILABLE).assertIsDisplayed()
        capture("export_not_ready")
    }

    @Test fun failedNoRecovery() = failed(ExportFailure.INVALID_SOURCE, "export_failed_none")

    @Test fun failedRetry() = failed(ExportFailure.VERIFICATION_FAILED, "export_failed_retry")

    @Test fun failedChooseDestination() {
        show(ready.copy(destination = null, job = ExportState.Failed(ExportFailure.PERMISSION_REVOKED)))
        compose.onNodeWithTag(ExportTags.CHOOSE_AGAIN).assertIsDisplayed()
        capture("export_failed_choose_destination")
    }

    @Test fun failedRetryOrChooseDestination() = failed(ExportFailure.DESTINATION_UNAVAILABLE, "export_failed_retry_or_choose")

    @OptIn(ExperimentalRoborazziApi::class)
    @Test fun replaceConfirmSheet() {
        show(ready.copy(policy = ConflictPolicy.KEEP_BOTH, confirmReplace = true))
        compose.onNodeWithTag(ExportTags.REPLACE_SHEET).assertIsDisplayed()
        captureScreenRoboImage("src/test/screenshots/export_replace_sheet_${variant.suffix}.png")
    }
}

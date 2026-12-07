package org.qbittorrent.android.ui.transfers

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import org.qbittorrent.android.ui.createJvmComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Q1 defect 1: a row inserted at index 0 must not land above the viewport while the user is at the top. */
@RunWith(RobolectricTestRunner::class)
class TopPinnedListStateTest {
    @get:Rule val compose = createJvmComposeRule()

    // Immutable snapshots, as TransferListScreen receives rows from the ViewModel's StateFlow.
    private var rows by mutableStateOf(List(30) { "row-%02d".format(it + 1) })
    private lateinit var listState: LazyListState

    private fun show() = compose.setContent {
        val current = rows
        listState = rememberTopPinnedListState(current.firstOrNull())
        LazyColumn(Modifier.height(400.dp).testTag("list"), listState) {
            items(current, key = { it }) { Text(it, Modifier.height(48.dp).testTag(it)) }
        }
    }

    @Test fun newFirstRowIsShownWhenUserIsAtTop() {
        show()
        compose.runOnIdle { rows = listOf("row-new") + rows }
        compose.runOnIdle { assertEquals(0, listState.firstVisibleItemIndex) }
        compose.onNodeWithTag("row-new").assertIsDisplayed()
    }

    @Test fun scrolledPositionIsKeptWhenUserIsNotAtTop() {
        show()
        compose.onNodeWithTag("list").performScrollToIndex(10)
        compose.runOnIdle { rows = listOf("row-new") + rows }
        compose.onNodeWithTag("row-11").assertIsDisplayed()
        compose.runOnIdle { assertEquals(11, listState.firstVisibleItemIndex) }
    }
}

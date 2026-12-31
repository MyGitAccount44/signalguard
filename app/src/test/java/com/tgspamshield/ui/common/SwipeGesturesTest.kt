package com.tgspamshield.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class SwipeGesturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun swipeToReplyBoxTriggersOnSwipeLeftPastThresholdAndRespectsDisabled() {
        var replyCount = 0
        var enabled by mutableStateOf(true)

        composeRule.setContent {
            TgSpamShieldTheme {
                SwipeToReplyBox(
                    enabled = enabled,
                    onReply = { replyCount++ },
                    modifier = Modifier.testTag("reply_box"),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text("Swipeable message")
                    }
                }
            }
        }

        // Small swipe left below 48.dp threshold should not trigger
        composeRule.onNodeWithTag("reply_box").performTouchInput {
            down(center)
            moveBy(Offset(-30.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, replyCount)

        // Full swipe left past 48.dp threshold triggers once and reveals indicator mid-drag
        composeRule.onNodeWithTag("reply_box").performTouchInput {
            down(centerRight - Offset(16.dp.toPx(), 0f))
            moveBy(Offset(-70.dp.toPx(), 0f))
        }
        composeRule.onNodeWithTag("swipe_reply_indicator", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("reply_box").performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, replyCount)

        // Disabled state should not trigger
        enabled = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("reply_box").performTouchInput {
            down(centerRight - Offset(16.dp.toPx(), 0f))
            moveBy(Offset(-80.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, replyCount)
    }

    @Test
    fun swipeToReplyBoxDoesNotInterceptVerticalLazyColumnScroll() {
        var replyCount = 0
        lateinit var listState: LazyListState

        composeRule.setContent {
            listState = rememberLazyListState()
            TgSpamShieldTheme {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .testTag("vertical_list"),
                ) {
                    items(30) { index ->
                        SwipeToReplyBox(
                            enabled = true,
                            onReply = { replyCount++ },
                            modifier = Modifier.testTag("item_$index"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text("Row $index")
                            }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithTag("item_1").performTouchInput {
            down(center)
            moveBy(Offset(0f, -200.dp.toPx()))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, replyCount)
        org.junit.Assert.assertTrue(
            "Expected vertical scroll to advance firstVisibleItemIndex, was ${listState.firstVisibleItemIndex}",
            listState.firstVisibleItemIndex > 0,
        )
    }

    @Test
    fun swipeToCallRowTriggersOnSwipeRightPastThresholdAndShowsCallStrip() {
        var dialCount = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                SwipeToCallRow(
                    enabled = true,
                    onDial = { dialCount++ },
                    modifier = Modifier.testTag("call_row"),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text("+15550101")
                    }
                }
            }
        }

        // Small swipe right below 56.dp threshold should not trigger
        composeRule.onNodeWithTag("call_row").performTouchInput {
            down(centerLeft + Offset(16.dp.toPx(), 0f))
            moveBy(Offset(35.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, dialCount)

        // Full swipe right past 56.dp threshold reveals green strip with "Call" and triggers on release
        composeRule.onNodeWithTag("call_row").performTouchInput {
            down(centerLeft + Offset(16.dp.toPx(), 0f))
            moveBy(Offset(80.dp.toPx(), 0f))
        }
        composeRule.onNodeWithTag("swipe_call_reveal", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Call", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("call_row").performTouchInput {
            up()
        }
        composeRule.waitForIdle()
        assertEquals(1, dialCount)
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("swipe_call_reveal", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun swipeToCallRowDoesNothingWhenDisabled() {
        var dialCount = 0

        composeRule.setContent {
            TgSpamShieldTheme {
                SwipeToCallRow(
                    enabled = false,
                    onDial = { dialCount++ },
                    modifier = Modifier.testTag("call_row_disabled"),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(16.dp),
                    ) {
                        Text("AMEX")
                    }
                }
            }
        }

        composeRule.onNodeWithTag("call_row_disabled").performTouchInput {
            down(centerLeft + Offset(16.dp.toPx(), 0f))
            moveBy(Offset(90.dp.toPx(), 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(0, dialCount)
    }
}

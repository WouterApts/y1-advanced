package y1.advanced.app.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import y1.advanced.app.ui.theme.AdvancedTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class StepSwipeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<String>()
    private val ids = mutableStateListOf("a", "b", "c").apply { repeat(20) { add("more $it") } }

    @Before
    fun setUp() = rule.setContent {
        AdvancedTheme("Light") {
            val list = rememberLazyListState()
            val swiped = rememberSwipedRow(list)
            LazyColumn(Modifier.fillMaxWidth().height(400.dp).testTag("list").closeSwipeOnBackgroundTap(swiped),
                state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(ids, key = { it }) { id ->
                    StepSwipe(id, swiped, RoundedCornerShape(8.dp), Modifier.fillMaxWidth().height(60.dp).testTag(id),
                        copy = { events += "copy $id" }, remove = { events += "remove $id"; ids -= id }) {
                        Text(id, Modifier.fillMaxSize().clickable { if (!swiped.close()) events += "tap $id" })
                    }
                }
            }
        }
    }

    /** Drags row [id] sideways by [part] of its width. The default time is slow enough not to count as a flick. */
    private fun drag(id: String, part: Float, millis: Long = 2000) {
        rule.onNodeWithTag(id).performTouchInput {
            swipe(center, center + Offset(width * part, 0f), millis)
        }
        rule.waitForIdle()
    }

    private fun assertClosed() {
        rule.onNodeWithText("Copy").assertDoesNotExist()
        rule.onNodeWithText("Remove").assertDoesNotExist()
    }

    private fun assertEvents(vararg expected: String) = assertEquals(expected.toList(), events)

    private fun rowX() = rule.onNodeWithText("a").fetchSemanticsNode().positionInRoot.x

    @Test
    fun quickReleaseSettlesOverSeveralFramesEvenWithinOneFrameOfInput() {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("a").performTouchInput {
            down(center)
            moveBy(Offset(30.dp.toPx(), 0f), 16)
            moveBy(Offset(12.dp.toPx(), 0f), 16)
            up()
        }
        rule.mainClock.advanceTimeByFrame()
        val atRelease = rowX()
        rule.mainClock.advanceTimeBy(64)
        val moving = rowX()
        rule.mainClock.advanceTimeBy(500)
        val final = rowX()
        assertTrue("positions: $atRelease $moving $final", atRelease > 0f && atRelease < moving && moving < final)
        assertEquals(with(rule.density) { 56.dp.toPx() }, final, 1f)
        assertEvents()
    }

    @Test
    fun longDragEasesBackToButtonAndCanBeTappedDuringSettling() {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("a").performTouchInput { swipe(center, centerLeft, 120) }
        rule.mainClock.advanceTimeByFrame()
        val atRelease = rowX()
        rule.mainClock.advanceTimeBy(64)
        val moving = rowX()
        val target = with(rule.density) { -76.dp.toPx() }
        assertTrue("positions: $atRelease $moving $target", atRelease < moving && moving < target)
        assertEvents()
        rule.onNodeWithText("Remove").performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(500)
        assertEvents("remove a")
        assertClosed()
    }

    @Test
    fun draggingAgainInterruptsSettlingAtTheVisiblePosition() {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("a").performTouchInput { swipe(center, centerRight, 120) }
        rule.mainClock.advanceTimeBy(48)
        val before = rowX()
        rule.onNodeWithTag("a").performTouchInput {
            down(center)
            moveBy(Offset(-24.dp.toPx(), 0f))
        }
        rule.mainClock.advanceTimeByFrame()
        val held = rowX()
        assertTrue("positions: $before $held", held > 0 && held < before)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(held, rowX(), 1f)
        rule.onNodeWithTag("a").performTouchInput {
            moveBy(Offset(-100.dp.toPx(), 0f))
            up()
        }
        rule.mainClock.advanceTimeBy(500)
        assertClosed()
        assertEvents()
    }

    @Test
    fun aShortSwipeLeftOnlyShowsRemove() {
        drag("a", -.25f)
        assertEvents()
        rule.onNodeWithText("Remove").assertIsDisplayed().performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents("remove a")
        assertClosed()
    }

    @Test
    fun aShortSwipeRightOnlyShowsCopy() {
        drag("a", .25f)
        assertEvents()
        rule.onNodeWithText("Copy").assertIsDisplayed().performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents("copy a")
        assertClosed()
    }

    @Test
    fun aQuickFlickOnlyShowsTheButton() {
        drag("a", -.15f, millis = 60)
        assertEvents()
        rule.onNodeWithText("Remove").assertIsDisplayed()
    }

    @Test
    fun aSidewaysBrushLeavesTheRowClosed() {
        drag("a", .08f)
        assertEvents()
        assertClosed()
    }

    @Test
    fun evenLongSwipesRequireATap() {
        drag("a", .48f)
        assertEvents()
        rule.onNodeWithText("Copy").assertIsDisplayed()
        drag("b", -.48f, millis = 100)
        assertEvents()
        rule.onNodeWithText("Copy").assertDoesNotExist()
        rule.onNodeWithText("Remove").assertIsDisplayed().performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents("remove b")
        assertClosed()
    }

    @Test
    fun aLongSwipeThatComesBackDoesNothing() {
        rule.onNodeWithTag("a").performTouchInput {
            down(center)
            repeat(20) { moveBy(Offset(-width * .024f, 0f), 50) }
            repeat(20) { moveBy(Offset(width * .024f, 0f), 50) }
            advanceEventTime(300)
            up()
        }
        rule.waitForIdle()
        assertEvents()
        assertClosed()
    }

    @Test
    fun closingARowWithALongSwipeDoesNotDoTheOtherAction() {
        drag("a", -.25f)
        drag("a", .48f)
        assertEvents()
        assertClosed()
    }

    @Test
    fun aTapWhileARowIsOpenOnlyClosesIt() {
        drag("a", -.25f)
        rule.onNodeWithTag("b").performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents()
        assertClosed()
        rule.onNodeWithTag("b").performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents("tap b")
    }

    @Test
    fun tappingTheGapBetweenRowsClosesTheButton() {
        drag("a", -.25f)
        rule.onNodeWithTag("list").performTouchInput { click(Offset(center.x, 66.dp.toPx())) }
        rule.waitForIdle()
        assertClosed()
        assertEvents()
    }

    @Test
    fun tappingTheShiftedContentClosesWithoutEditing() {
        drag("a", .25f)
        rule.onNodeWithTag("a").performTouchInput { click(center) }
        rule.waitForIdle()
        assertClosed()
        assertEvents()
    }

    @Test
    fun aBriefInterruptedDragReturnsToRest() {
        rule.onNodeWithTag("a").performTouchInput {
            down(center)
            moveBy(Offset(-width * .06f, 0f))
            cancel()
        }
        rule.waitForIdle()
        assertClosed()
        assertEvents()
    }

    @Test
    fun openingARowClosesTheOther() {
        drag("a", -.25f)
        drag("b", .25f)
        rule.onNodeWithText("Remove").assertDoesNotExist()
        rule.onNodeWithText("Copy").assertIsDisplayed()
        assertEvents()
    }

    @Test
    fun theNextRowOpensAfterRemovingOne() {
        drag("a", -.48f)
        rule.onNodeWithText("Remove").performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents("remove a")
        drag("b", -.25f)
        rule.onNodeWithText("Remove").assertIsDisplayed()
        assertEvents("remove a")
    }

    @Test
    fun swipingFurtherOnAnOpenRowNeverActs() {
        drag("a", .25f)
        drag("a", .48f, millis = 100)
        assertEvents()
        rule.onNodeWithText("Copy").assertIsDisplayed().performTouchInput { click(center) }
        rule.waitForIdle()
        assertEvents("copy a")
        assertClosed()
    }

    @Test
    fun scrollingClosesTheRow() {
        drag("a", -.25f)
        rule.onNodeWithTag("list").performTouchInput { swipeUp(startY = height * .6f, endY = height * .5f) }
        rule.waitForIdle()
        assertEvents()
        assertClosed()
    }
}

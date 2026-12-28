package y1.advanced.app.ui.drill

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.RunMode
import y1.advanced.app.data.Step
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.ui.editor.CustomShot
import y1.advanced.app.ui.theme.AdvancedTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp")
class FineModeTest {
    @get:Rule val compose = createComposeRule()

    private fun slider(name: String) = compose.onNodeWithContentDescription(name)
    private fun range(name: String) = slider(name).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
    private fun spoken(name: String) = slider(name).fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    /** What TalkBack asks for when it moves a slider up one place. */
    private fun increase(name: String) {
        val info: ProgressBarRangeInfo = range(name)
        val step = (info.range.endInclusive - info.range.start) / (info.steps + 1)
        slider(name).performSemanticsAction(SemanticsActions.SetProgress) { it(info.current + step) }
        if (compose.mainClock.autoAdvance) compose.waitForIdle() else compose.mainClock.advanceTimeBy(600)
    }

    /** A point on the slider's scale, this many slots and dp from the middle of its window. */
    private fun TouchInjectionScope.onScale(slots: Float, extraDp: Float = 0f): Offset {
        val label = 84.dp.toPx()
        val slot = ((width - label) / 5).coerceIn(48.dp.toPx(), 64.dp.toPx())
        return Offset(label + (width - label) / 2 + slots * slot + extraDp.dp.toPx(), centerY)
    }

    private fun showStep(step: MutableState<Step>, angle: FineSteps) = compose.setContent {
        AdvancedTheme { Column { ShotParameters(step.value, { step.value = it }, fineAngle = angle) } }
    }

    private fun fineAngle(on: Boolean) = FineSteps(ProgramLevels.fineAngle.map(Int::toFloat), on)

    private fun showQuickShot(drill: MutableState<Drill>, tip: FineTip = FineTip(false) {}) = compose.setContent {
        AdvancedTheme {
            CompositionLocalProvider(LocalFineTip provides tip) {
                CustomShot(drill.value, false, { drill.value = it }, {}, {}, "Quick Shot", { false }) {}
            }
        }
    }

    @Test fun aFlingThatIsStillMovingLeavesTheNextShotAlone() {
        for (on in listOf(true, false)) for (name in listOf("Angle", "Speed")) checkFling(on, name)
    }

    private val flung = mutableStateOf(Step(3))
    private val flungAngle = fineAngle(true)
    private var flingShown = false

    private fun checkFling(on: Boolean, name: String) {
        val first = Step(3, id = "first", speed = 1, angle = 10)
        val second = Step(3, id = "second", speed = 5, angle = 25)
        if (!flingShown) showStep(flung, flungAngle).also { flingShown = true }
        compose.runOnIdle { flung.value = first; flungAngle.on = on }
        compose.waitForIdle()
        slider(name).performTouchInput { swipe(onScale(2f), onScale(-2f), 60) }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(48)
        val left = flung.value
        assertNotEquals("the fling moves $name", first, left)
        compose.runOnUiThread { flung.value = second }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("$name, fine mode $on", second, flung.value)
        assertEquals(if (name == "Speed") 5f else 25f, range(name).current)
    }

    @Test fun randomNeverOffersAWidthFromFineMode() {
        val lines = BasicShot(runMode = RunMode.TWO_LINE, spread = 7f)
        val drill = mutableStateOf(Drill("Quick Shot", "custom", shot = lines))
        // Random's preview never stops moving, so this test moves the clock itself.
        compose.mainClock.autoAdvance = false
        fun show(shot: BasicShot) {
            compose.runOnUiThread { drill.value = drill.value.copy(shot = shot) }
            compose.mainClock.advanceTimeBy(600)
        }
        showQuickShot(drill)
        assertEquals("7°", spoken("Aim"))
        show(lines.withMode(RunMode.OSCILLATE))
        assertEquals(ProgressBarRangeInfo(5f, 2.5f..10f, 2), range("Aim"))
        increase("Aim")
        assertEquals(7.5f, drill.value.shot!!.width)
        show(lines.withMode(RunMode.OSCILLATE).withMode(RunMode.TWO_LINE))
        assertEquals(ProgressBarRangeInfo(5f, 2.5f..10f, 2), range("Aim"))
    }

    @Test fun talkBackReachesTheStopBetweenTwoNormalSteps() {
        val step = mutableStateOf(Step(3, angle = 27))
        showStep(step, fineAngle(false))
        assertEquals("27°", spoken("Angle"))
        slider("Angle").performTouchInput { click(onScale(-1f)) }
        compose.waitForIdle()
        assertEquals(25, step.value.angle)
        for (expected in listOf(27, 30, 35)) {
            increase("Angle")
            assertEquals(expected, step.value.angle)
            assertEquals("$expected°", spoken("Angle"))
        }
    }

    @Test fun aTapAnywhereInsideTheOutlineLeavesFineMode() {
        val step = mutableStateOf(Step(3, angle = 30))
        val angle = fineAngle(true)
        showStep(step, angle)
        for (side in listOf(1, -1)) {
            compose.runOnIdle { angle.on = true }
            compose.waitForIdle()
            slider("Angle").performTouchInput { click(onScale(side * .5f, side * 2f)) }
            compose.waitForIdle()
            assertEquals(30, step.value.angle)
            assertFalse(angle.on)
        }
        // Past the outline the neighbour takes over, and without fine mode it starts at the slot's own edge.
        slider("Angle").performTouchInput { click(onScale(.5f, 2f)) }
        compose.waitForIdle()
        assertEquals(35, step.value.angle)
        compose.runOnIdle { angle.on = true }
        compose.waitForIdle()
        slider("Angle").performTouchInput { click(onScale(.5f, 6f)) }
        compose.waitForIdle()
        assertEquals(36, step.value.angle)
    }

    @Test fun aTapOnANumberThatIsStillMovingDoesNothing() {
        val step = mutableStateOf(Step(3, angle = 30))
        val angle = fineAngle(true)
        showStep(step, angle)
        compose.waitForIdle()
        slider("Angle").performTouchInput { click(onScale(0f)) }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(48)
        assertFalse(angle.on)
        slider("Angle").performTouchInput { click(onScale(1f)) }
        compose.mainClock.advanceTimeBy(32)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals(30, step.value.angle)
        slider("Angle").performTouchInput { click(onScale(1f)) }
        compose.waitForIdle()
        assertEquals(35, step.value.angle)
    }

    private fun tipFits(below: Boolean) {
        showQuickShot(mutableStateOf(Drill("Quick Shot", "custom", shot = BasicShot())), FineTip(true) {})
        val screen = compose.onAllNodes(isRoot())[0].fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithText("Got it").fetchSemanticsNode().let { it.positionInRoot.y..it.positionInRoot.y + it.size.height }
        val title = compose.onNodeWithText("Fine-tune aim and angle").fetchSemanticsNode().positionInRoot.y
        val numbers = listOf("aim", "angle").map {
            compose.onNodeWithContentDescription("mode for $it", substring = true).fetchSemanticsNode().boundsInRoot
        }
        assertTrue("$button in $screen", button.endInclusive <= screen.bottom && title >= 0f)
        if (below) assertTrue(title > numbers[1].bottom) else assertTrue(button.endInclusive < numbers[0].top)
    }

    @Test fun theTipSitsBelowTheNumbers() = tipFits(below = true)

    @Test @Config(qualifiers = "w320dp-h568dp") fun onAShortScreenTheTipSitsAboveTheNumbers() = tipFits(below = false)
}

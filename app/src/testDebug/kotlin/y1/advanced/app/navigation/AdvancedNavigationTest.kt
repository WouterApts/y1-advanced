package y1.advanced.app.navigation

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.BuiltInTrainings
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.KitchenStyle
import y1.advanced.app.data.Outing
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.Training
import y1.advanced.app.data.TrainingEntry
import y1.advanced.app.data.Welcome
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.drill.CustomBagPositionsState
import y1.advanced.app.ui.drill.LocalCustomBagPositions
import y1.advanced.app.ui.theme.AdvancedTheme
import y1.advanced.app.ui.theme.LocalKitchenStyle
import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class AdvancedNavigationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var store: AdvancedStore
    private lateinit var connection: Y1Connection

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("last_y1", Context.MODE_PRIVATE).edit().clear().commit()
        store = AdvancedStore(app).apply {
            setWarningEnabled(false)
            showDynamicGuideOnEntry(false)
            setInlineDrillPreviewEnabled(false)
            markStepSwipeHintSeen()
            advanceWelcome(Welcome.Done)
        }
        connection = Y1Connection(app)
    }

    // A recreated composition alone retains the Activity's ViewModels. A killed process loses them all.
    @Composable
    private fun FreshProcess(content: @Composable () -> Unit) {
        val owner = remember { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
        DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
    }

    private fun mountApp(restorationTester: StateRestorationTester? = null, showCollectionTip: Boolean = false) {
        if (!showCollectionTip) store.markCollectionTipSeen()
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            AdvancedTheme("Light", store.sport) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(
                        LocalCustomBagPositions provides CustomBagPositionsState(
                            store.customPositions, store::saveCustomPosition, store::removeCustomPosition,
                            store::drillsUsingCustomPosition
                        ),
                        LocalKitchenStyle provides store.kitchenStyle
                    ) {
                        FreshProcess { AdvancedApp(rule.activity, store, connection) {} }
                    }
                }
            }
        }
        if (restorationTester != null) restorationTester.setContent(content)
        else rule.setContent(content)
    }

    // The ball count by its description: a bare number can also be a target or a level, and an unlimited count shows a
    // dash until it starts.
    private fun ballCount(text: String) =
        rule.onNode(hasContentDescription("Balls launched $text,", substring = true))

    private fun startDrillOfflineFromDrills(name: String) {
        rule.onNodeWithText(name).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Start").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").performClick()
        rule.waitForIdle()
    }

    @Test
    fun aFreshInstallPicksASportAndIsThenShownWhereToChangeIt() {
        store.advanceWelcome(Welcome.ChooseSport)
        mountApp()

        rule.onNodeWithText("Welcome to Y1 Advanced!").assertIsDisplayed()
        rule.onNodeWithText("Switch sports any time").assertDoesNotExist()
        rule.onNodeWithText("Padel").performClick()
        rule.waitForIdle()
        assertEquals(Sport.Padel, store.sport)
        assertEquals(Welcome.SportTip, store.welcome)
        rule.onNodeWithText("Switch sports any time").assertIsDisplayed()

        rule.onNodeWithContentDescription("Change sport").performClick()
        rule.waitForIdle()
        assertEquals(Welcome.Done, store.welcome)
        rule.onNodeWithText("Switch sports any time").assertDoesNotExist()
        rule.onNodeWithText("Tennis").assertIsDisplayed()
        rule.onNodeWithContentDescription("Selected").assertIsDisplayed()
    }

    @Test
    fun theSportTipClosesWithGotItAndLeavesTheSwitcherWorking() {
        store.advanceWelcome(Welcome.SportTip)
        mountApp()
        rule.onNodeWithText("Got it").performClick()
        rule.waitForIdle()
        assertEquals(Welcome.Done, store.welcome)
        rule.onNodeWithText("Switch sports any time").assertDoesNotExist()
        rule.onNodeWithContentDescription("Selected").assertDoesNotExist()

        rule.onNodeWithContentDescription("Y1 Advanced, sport: Tennis").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Selected").assertIsDisplayed()
    }

    @Test
    fun backClosesTheSportTip() {
        store.advanceWelcome(Welcome.SportTip)
        mountApp()
        rule.onNodeWithText("Switch sports any time").assertIsDisplayed()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(Welcome.Done, store.welcome)
        rule.onNodeWithText("Switch sports any time").assertDoesNotExist()
    }

    @Test
    fun theCollectionTipWaitsForThreeSavedDrills() {
        store.save(Drill("Rally one", "one", steps = listOf(Step(1))))
        store.save(Drill("Rally two", "two", steps = listOf(Step(2))))
        mountApp(showCollectionTip = true)
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText("Organise drills into collections").assertDoesNotExist()
        assertFalse(store.collectionTipSeen)
    }

    @Test
    fun firstVisitHighlightsTheCollectionMenuAndOpensItOnlyOnce() {
        listOf("one", "two", "three").forEachIndexed { index, id ->
            store.save(Drill("Rally $id", id, steps = listOf(Step(index + 1))))
        }
        mountApp(showCollectionTip = true)
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText("Organise drills into collections").assertIsDisplayed()
        rule.onNodeWithContentDescription("Open collections").performClick()
        rule.onNodeWithText("New collection").assertIsDisplayed()
        rule.onNodeWithText("All drills").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText("Organise drills into collections").assertDoesNotExist()
        assertTrue(store.collectionTipSeen)
    }

    @Test
    fun aLongPressAndTheMoreButtonBothOfferCollections() {
        store.save(Drill("My rally", "rally", steps = listOf(Step(1))))
        store.saveCollection("Practice", emptySet())
        mountApp()
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText("My rally").performTouchInput { longClick() }
        rule.onNode(isDialog()).assertIsDisplayed()
        rule.onNode(hasText("Sequence drill") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Copy drill?").assertDoesNotExist()
        rule.onNodeWithText("Copy").assertIsDisplayed()
        rule.onNodeWithText("Add to collection").performClick()
        rule.onNodeWithText("Done").assertDoesNotExist()
        rule.onNodeWithText("Practice").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNode(isDialog()).performTouchInput { click(center.copy(y = height * .15f)) }
        rule.waitForIdle()
        rule.onNodeWithText("Collections").assertDoesNotExist()
        assertEquals(setOf("rally"), store.drillCollections["Practice"])
        rule.onNodeWithText("My rally").performClick()
        rule.onNodeWithContentDescription("More actions for My rally").performClick()
        rule.onNode(isDialog()).assertDoesNotExist()
        rule.onNode(isPopup()).assertIsDisplayed()
        rule.onNodeWithText("Add to collection").assertIsDisplayed()
    }

    @Test
    fun drillNoteSitsBesideTargetsAboveTheInlinePreview() {
        store.setInlineDrillPreviewEnabled(true)
        store.save(Drill("My rally", "rally", steps = listOf(Step(1), Step(8)), note = "Recover."))
        mountApp()
        rule.onNodeWithText("My Drills").performClick()
        val card = rule.onNodeWithText("My rally")
        val icon = rule.onNodeWithContentDescription("View note for My rally")
        icon.assertDoesNotExist()
        rule.mainClock.autoAdvance = false
        card.performClick()
        rule.mainClock.advanceTimeBy(600)
        val court = rule.onNode(hasContentDescription("Animated 3D court preview", substring = true),
            useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val button = icon.fetchSemanticsNode().boundsInRoot
        assertTrue(button.left > court.left + court.width * .8f && button.right <= court.right)
        val target = rule.onNodeWithContentDescription("Target 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(target.center.y, button.center.y, 1f)
        assertTrue(button.bottom <= court.top)
        icon.performTouchInput { click() }
        rule.mainClock.advanceTimeBy(350)
        rule.onNodeWithText("Recover.").assertIsDisplayed()
        rule.onNodeWithText("Close").performClick()
        rule.mainClock.advanceTimeBy(350)
        rule.onNodeWithText("Start").assertIsDisplayed()
        card.performClick()
        rule.mainClock.advanceTimeBy(500)
        icon.assertDoesNotExist()
    }

    @Test
    fun drillNotesShowBesideTargetsWhenInlinePreviewIsOff() {
        val name = "Cross-court forehand and backhand recovery"
        val drill = Drill(name, "rally", steps = listOf(Step(1)))
        store.save(drill)
        mountApp()
        rule.onNodeWithText("My Drills").performClick()
        val card = rule.onNodeWithText(name)
        val icon = rule.onNodeWithContentDescription("View note for $name")
        icon.assertDoesNotExist()
        val bounds = card.fetchSemanticsNode().boundsInRoot
        card.performTouchInput { longClick() }
        rule.onNodeWithText("Add note").assertDoesNotExist()
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle { store.save(drill.copy(note = "Split step.")) }
        assertEquals(bounds.height, card.fetchSemanticsNode().boundsInRoot.height)
        icon.assertDoesNotExist()
        card.performClick()
        val noteBounds = icon.fetchSemanticsNode().boundsInRoot
        val target = rule.onNodeWithContentDescription("Target 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(noteBounds.center.x > bounds.left + .85f * bounds.width)
        assertEquals(target.center.y, noteBounds.center.y, 1f)
        rule.onNodeWithText("Split step.").assertDoesNotExist()
        icon.performTouchInput { click() }
        rule.onNodeWithText("Split step.").assertIsDisplayed()
        rule.onNode(hasText("Edit") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        rule.onNodeWithText("Close").performClick()
        rule.onNodeWithText("Start").assertIsDisplayed()
        card.performClick()
        icon.assertDoesNotExist()
        card.performClick()
        rule.onNodeWithContentDescription("More actions for $name").performClick()
        rule.onNodeWithText("Copy").assertIsDisplayed()
        rule.onNodeWithText("Edit note").assertDoesNotExist()
    }

    @Test
    fun longNoteCanBeChangedAndClearedInSaveDrill() {
        val longNote = (1..18).joinToString("\n") { "Cue $it" }
        store.save(Drill("My rally", "rally", steps = listOf(Step(1)), note = longNote))
        mountApp()
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText("My rally").performClick()
        val field = rule.onNode(hasSetTextAction() and hasText("Note"))
        fun openNote() {
            rule.onNodeWithText("Edit").performClick()
            rule.onNodeWithText("Details").performClick()
        }
        fun save() {
            rule.onNode(hasText("Done") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Save").performClick()
            rule.waitForIdle()
        }
        openNote()
        rule.onNodeWithText(longNote).assertIsDisplayed()
        val height = field.fetchSemanticsNode().boundsInRoot.height
        field.performTextReplacement("  Stay low.  ")
        save()
        assertEquals("Stay low.", AdvancedStore(rule.activity).drills.single().note)
        openNote()
        // A long note scrolls inside the field, so the dialog's buttons stay where they are.
        assertEquals(height, field.fetchSemanticsNode().boundsInRoot.height)
        field.performTextReplacement("  ")
        save()
        assertEquals("", store.drills.single().note)
        rule.onNodeWithContentDescription("View note for My rally").assertDoesNotExist()
    }

    @Test
    fun quickShotNoteBelongsToTheSavedDrillAndSurvivesCopying() {
        mountApp()
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithText("Quick Shot").onFirst().performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Save drill").performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Add note").performClick()
        rule.mainClock.advanceTimeBy(400)
        val note = "Loose grip.\nFinish high."
        rule.onNode(hasSetTextAction() and hasText("Note")).performTextReplacement(note)
        rule.mainClock.advanceTimeBy(100)
        rule.onNode(hasText("Save drill") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals("", store.custom.note)
        val saved = store.drills.single()
        assertEquals(note, saved.note)
        val icon = rule.onNodeWithContentDescription("View note for ${saved.name}")
        icon.assertIsDisplayed()
        rule.onNodeWithText(saved.name).performClick()
        icon.assertDoesNotExist()
        rule.onNodeWithText(saved.name).performTouchInput { longClick() }
        rule.onNodeWithText("Copy").performClick()
        rule.onNodeWithText(note).assertIsDisplayed()
        rule.onNode(hasText("Copy") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        rule.waitForIdle()
        assertEquals(listOf(note, note), store.drills.map { it.note })
    }

    @Test
    fun playlistAndSessionNotesAreReadOnly() {
        store.save(Drill("My rally", "rally", steps = listOf(Step(1)), note = "Recover."))
        store.saveTraining(Training("My practice", entries = listOf(TrainingEntry("rally"))))
        mountApp()
        rule.onNodeWithText("Training").performClick()
        rule.onNodeWithText("My practice").performClick()
        val icon = rule.onNodeWithContentDescription("View note for My rally")
        icon.assertDoesNotExist()
        rule.onNodeWithText("My rally").performClick()
        icon.performClick()
        rule.onNodeWithText("Recover.").assertIsDisplayed()
        rule.onNode(hasText("Edit") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        rule.onNodeWithText("Close").performClick()
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        icon.assertDoesNotExist()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("My rally").performClick()
        ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(600)
        ShadowLooper.idleMainLooper()
        rule.onNodeWithText("Recover.").assertExists()
        rule.onNodeWithText("Edit").assertDoesNotExist()
        rule.onNodeWithContentDescription("Close").performSemanticsAction(SemanticsActions.OnClick)
        ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(600)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
    }

    @Test
    fun trainingLongPressOffersActionsBeforeCopying() {
        store.saveTraining(Training("My practice"))
        mountApp()
        rule.onNodeWithText("Training").performClick()
        rule.onNodeWithText("Basics").performTouchInput { longClick() }
        rule.onNode(isDialog()).assertIsDisplayed()
        rule.onNodeWithText("Delete").assertDoesNotExist()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("My practice").performTouchInput { longClick() }
        rule.onNode(isDialog()).assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
        rule.onNodeWithText("Rename").assertIsDisplayed()
        rule.onNodeWithText("Cover").assertIsDisplayed()
        rule.onNodeWithText("Delete").assertIsDisplayed()
        rule.onNodeWithText("Copy training?").assertDoesNotExist()
        rule.onNodeWithText("Copy").performClick()
        rule.onNodeWithText("Copy training?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(1, store.trainings.size)
        rule.onNodeWithText("My practice").performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        rule.onNodeWithText("Delete this training?").assertIsDisplayed()
        rule.onNodeWithText("Delete").performClick()
        assertTrue(store.trainings.isEmpty())
    }

    @Test
    fun quickEditCommitsOnlyOnDoneAndOverwritesOnlyOnExit() {
        val step = Step(3, aim = 0f)
        val drill = Drill("Repeat", steps = listOf(step, step.copy(id = "second")), note = "Recover.")
        store.save(drill)
        val restore = StateRestorationTester(rule)
        mountApp(restore)
        rule.onNodeWithText("My Drills").performClick()
        startDrillOfflineFromDrills(drill.name)
        fun second() = rule.onAllNodesWithContentDescription("Target 3").onLast().performClick()
        rule.onNodeWithContentDescription("Play preview").performClick()
        second()
        rule.onNodeWithText("Quick Edit Shot 2").assertIsDisplayed()
        rule.onNodeWithContentDescription("Previous shot").assertDoesNotExist()
        rule.onNodeWithContentDescription("Next shot").assertDoesNotExist()
        rule.onNodeWithText("Test shot").assertDoesNotExist()
        rule.onNodeWithContentDescription("Increase Count").performClick()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("Target 3").assertCountEquals(2)
        second()
        rule.onNodeWithContentDescription("Increase Count").performClick()
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Done").performClick()
        rule.onNode(hasContentDescription(", 2 balls", substring = true)).assertIsDisplayed()
        assertEquals(drill.steps, store.drills.single().steps)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Save changes?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Overwrite drill").performClick()
        rule.onNodeWithText("My Drills").assertIsDisplayed()
        val saved = AdvancedStore(rule.activity).drills.single()
        assertEquals(drill.id, saved.id)
        assertEquals("Recover.", saved.note)
        assertEquals(step, saved.steps.first())
        assertEquals("second", saved.steps.last().id)
        assertEquals(2, saved.steps.last().count)
    }

    @Test
    fun quickEditCopyKeepsTheOriginalAndAnUnchangedShotDoesNotPrompt() {
        val drill = Drill("Loop", steps = listOf(Step(1)), tags = listOf("Practice"), note = "Split step")
        store.save(drill)
        store.select(drill.id)
        mountApp()
        fun start() {
            rule.onNodeWithText("Start drill").performClick()
            rule.onNodeWithText("Preview offline").performClick()
            rule.onNodeWithContentDescription("Target 1").performClick()
        }
        start()
        rule.onNodeWithContentDescription("Increase Count").performClick()
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithContentDescription("Target 1, 2 balls").performClick()
        rule.onNodeWithContentDescription("Decrease Count").performClick()
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Save changes?").assertDoesNotExist()
        start()
        rule.onNodeWithContentDescription("Speed").performSemanticsAction(SemanticsActions.SetProgress) { it(8f) }
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Save as new drill").performClick()
        rule.onNodeWithText("Loop - copy").assertIsDisplayed()
        rule.onNodeWithText("Save drill").performClick()
        rule.waitForIdle()
        assertEquals(drill.steps, store.drills.first().steps)
        val copy = store.drills.last()
        assertTrue(copy.id != drill.id && copy.steps.single().id != drill.steps.single().id)
        assertEquals(8, copy.steps.single().speed)
        assertEquals(drill.note, copy.note)
        assertEquals(drill.tags, copy.tags)
    }

    @Test
    fun overwritingFromTheEditorRefreshesItsWorkingCopy() {
        val drill = Drill("Editor rally", steps = listOf(Step(1), Step(3)))
        store.save(drill)
        mountApp()
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText(drill.name).performClick()
        rule.onNodeWithText("Edit").performClick()
        rule.onNodeWithContentDescription("Add target 5").performClick()
        startFromEditorPreviewSheet(drill.name)
        rule.onNodeWithContentDescription("Target 3").performClick()
        rule.onNodeWithContentDescription("Increase Count").performClick()
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Overwrite drill").performClick()
        rule.onNodeWithText("3 steps  ·  4 balls").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("My Drills").assertIsDisplayed()
        assertEquals(4, store.drills.single().balls)
    }

    @Test
    fun trainingPromptsBeforeChangingDrillsAndProtectsBuiltIns() {
        val builtIn = store.presets.first { it.drill?.steps?.isNotEmpty() == true }
        val drill = Drill("Rally", steps = listOf(Step(3)))
        store.save(drill)
        val training = Training("Rounds", entries = listOf(TrainingEntry(builtIn.id), TrainingEntry(drill.id)))
        store.saveTraining(training)
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        fun editFirst() {
            rule.onAllNodes(hasContentDescription("Target ", substring = true)).onFirst().performClick()
            rule.onNodeWithContentDescription("Increase Count").performClick()
            rule.onNodeWithText("Done").performClick()
        }
        editFirst()
        rule.onNodeWithText("Next drill").performClick()
        rule.onNodeWithText("Overwrite drill").assertDoesNotExist()
        rule.onNodeWithText("Save as new drill").assertIsDisplayed()
        rule.onNodeWithText("Discard").performClick()
        rule.onNodeWithText("Drill 2 of 2").assertIsDisplayed()
        editFirst()
        rule.onNodeWithContentDescription("Previous drill").performClick()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Finish training").performClick()
        rule.onNodeWithText("Discard").performClick()
        rule.onNodeWithText("Drill 2 of 2").assertDoesNotExist()
        assertEquals(drill.steps, store.drills.single().steps)
    }

    @Test
    fun startingThreeStepDrillAfterSingleVisitSessionDoesNotCrash() {
        val oneStep = Drill("Single Step", id = "d-1", steps = listOf(Step(5, feed = 9)))
        val threeStep = Drill("Three Step", id = "d-3", steps = listOf(Step(1, feed = 5), Step(3, feed = 7), Step(9, feed = 8)))
        store.save(oneStep)
        store.save(threeStep)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        startDrillOfflineFromDrills("Single Step")
        ballCount("0").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        startDrillOfflineFromDrills("Three Step")

        rule.onNodeWithText("Three Step").assertIsDisplayed()
        ballCount("0").assertIsDisplayed()
        rule.onNodeWithContentDescription("Target 9").assertIsDisplayed()
    }

    @Test
    fun startingSingleStepDrillAfterAdvancingMultiStepSessionDoesNotCrash() {
        val twoStep = Drill("Two Step", id = "d-2", steps = listOf(Step(2, feed = 9), Step(8, feed = 9)))
        val oneStep = Drill("One Step", id = "d-1", steps = listOf(Step(5, feed = 9)))
        store.save(twoStep)
        store.save(oneStep)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        startDrillOfflineFromDrills("Two Step")

        // Advance past visit 0 (feed 9 = 1500 ms) so the first session reaches visit 1.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Play preview").performClick()
        rule.mainClock.advanceTimeByFrame()
        ShadowSystemClock.advanceBy(Duration.ofMillis(2000))
        rule.mainClock.advanceTimeBy(2000)
        rule.onNodeWithContentDescription("Pause preview").performClick()
        rule.mainClock.advanceTimeBy(300)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        startDrillOfflineFromDrills("One Step")

        rule.onNodeWithText("One Step").assertIsDisplayed()
        ballCount("0").assertIsDisplayed()
        rule.onNodeWithText("0:00").assertIsDisplayed()
    }

    @Test
    fun discardingEditorChangesAndReopeningShowsSavedDrill() {
        val saved = Drill("Saved Seq", id = "d-seq", steps = listOf(Step(1), Step(3)))
        store.save(saved)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Saved Seq").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 steps  ·  2 balls").assertIsDisplayed()

        rule.onNodeWithContentDescription("Add target 5").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Discard").performClick()
        rule.waitForIdle()

        // The discarded step must not return.
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 steps  ·  2 balls").assertIsDisplayed()
    }

    @Test
    fun editorTestShotAlwaysWarnsAndDoesNotQueueWhileDisconnected() {
        store.setWarningEnabled(false)
        store.save(Drill("Test rally", steps = listOf(Step(1), Step(3, count = 5))))
        val restore = StateRestorationTester(rule)
        mountApp(restore)
        rule.onNodeWithText("My Drills").performClick()
        rule.onNodeWithText("Test rally").performClick()
        rule.onNodeWithText("Edit").performClick()
        rule.onNode(hasContentDescription("Edit shot 2,", substring = true)).performClick()
        rule.onNodeWithText("Test shot").performClick()
        rule.onNodeWithText("Danger").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Edit Shot 2").assertIsDisplayed()
        rule.onNodeWithText("Connect to your Y1").assertDoesNotExist()
        rule.onNodeWithText("Test shot").performClick()
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Danger").assertIsDisplayed()
        rule.onNodeWithText("Continue").performClick()
        rule.onNodeWithText("Connect to your Y1").assertIsDisplayed()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onNodeWithText("Edit Shot 2").assertIsDisplayed()
        assertEquals(null, connection.control.pending)
        assertEquals(null, connection.control.program)
    }

    @Test
    fun theShotEditorMovesToThePreviousAndNextShot() {
        store.save(Drill("Three Shots", id = "d-three", steps = listOf(Step(1), Step(3), Step(5))))
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Three Shots").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNode(hasContentDescription("Edit shot 1,", substring = true)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit Shot 1").assertIsDisplayed()
        rule.onNodeWithText("1 / 3").assertIsDisplayed()
        // The first shot has nothing before it.
        rule.onNodeWithContentDescription("Previous shot").assertIsNotEnabled()

        rule.onNodeWithContentDescription("Next shot").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit Shot 2").assertIsDisplayed()
        rule.onNodeWithContentDescription("Next shot").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit Shot 3").assertIsDisplayed()
        rule.onNodeWithText("3 / 3").assertIsDisplayed()
        rule.onNodeWithContentDescription("Next shot").assertIsNotEnabled()

        rule.onNodeWithContentDescription("Previous shot").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit Shot 2").assertIsDisplayed()
        rule.onNodeWithText("2 / 3").assertIsDisplayed()

        // Moving between shots changes nothing in the drill.
        rule.onNodeWithText("Done").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()
    }

    private fun startFromEditorPreviewSheet(title: String) {
        // The 3D preview animates without end, so drive the clock by hand until Start dismisses it.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Preview $title").performClick()
        ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(600)
        ShadowLooper.idleMainLooper()
        rule.onNodeWithText("Start").performSemanticsAction(SemanticsActions.OnClick)
        ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(600)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").performClick()
        rule.waitForIdle()
    }

    @Test
    fun editorPreviewRoundTripPreservesUnsavedChanges() {
        val saved = Drill("Round Trip", id = "d-rt", steps = listOf(Step(1), Step(3)))
        store.save(saved)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Round Trip").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Add target 5").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()

        startFromEditorPreviewSheet("Round Trip")

        rule.onNodeWithContentDescription("Target 5").assertIsDisplayed()

        // Back returns to the editor with the unsaved step intact.
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()
    }

    @Test
    fun fastTapFromRandomEditorThroughDrillsToSequenceEditorDoesNotCrash() {
        val node = DrillState(listOf(Step(3)), x = 120f, y = 120f, id = "n1")
        val dynamic = Drill("Dynamic One", id = "d-dyn", graph = RandomGraph(listOf(node), startId = node.id))
        val sequence = Drill("Sequence One", id = "d-seq", steps = listOf(Step(2), Step(7)))
        store.save(dynamic)
        store.save(sequence)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Dynamic One").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()

        // Freeze the clock so RandomEditor is still leaving (200 ms) when Sequence Editor enters.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.advanceTimeBy(32)
        rule.onNodeWithText("Sequence One").performClick()
        rule.mainClock.advanceTimeBy(120)
        rule.onNodeWithText("Drill pattern").assertExists()

        rule.onAllNodesWithText("Edit").onFirst().performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(400)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        rule.onNodeWithText("Sequence One").assertIsDisplayed()
        rule.onNodeWithText("2 steps  ·  2 balls").assertIsDisplayed()
    }

    @Test
    fun processDeathOnPreviewRestoresPausedWithUnsavedEditorDrillAndReturnsToEditor() {
        store.markCollectionTipSeen()
        val saved = Drill("Restore Drill", id = "d-res", steps = listOf(Step(1, feed = 9), Step(3, feed = 9)))
        store.save(saved)
        var registry by mutableStateOf(SaveableStateRegistry(null) { true })
        var mounted by mutableStateOf(true)
        rule.setContent {
            if (mounted) {
                CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                    AdvancedTheme("Light", store.sport) {
                        Surface(color = MaterialTheme.colorScheme.background) {
                            CompositionLocalProvider(
                                LocalCustomBagPositions provides CustomBagPositionsState(
                                    store.customPositions, store::saveCustomPosition, store::removeCustomPosition,
                                    store::drillsUsingCustomPosition
                                )
                            ) {
                                FreshProcess { AdvancedApp(rule.activity, store, connection) {} }
                            }
                        }
                    }
                }
            }
        }

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Restore Drill").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Add target 5").performClick()
        rule.waitForIdle()
        startFromEditorPreviewSheet("Restore Drill")

        // Start preview, advance 3500 ms (2 balls at feed 9), then simulate process death while running.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Play preview").performClick()
        rule.mainClock.advanceTimeByFrame()
        ShadowSystemClock.advanceBy(Duration.ofMillis(3500))
        rule.mainClock.advanceTimeBy(3500)
        ballCount("2").assertIsDisplayed()

        val savedBundle = rule.runOnUiThread { registry.performSave() }
        mounted = false
        rule.mainClock.advanceTimeByFrame()
        ShadowLooper.idleMainLooper()
        val beforeSleep = SystemClock.elapsedRealtime()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        assert(SystemClock.elapsedRealtime() > beforeSleep)
        registry = SaveableStateRegistry(savedBundle) { true }
        mounted = true
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        // The unsaved 3-step drill comes back paused, with no credit for the time away.
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
        ballCount("2").assertIsDisplayed()
        rule.onNodeWithText("0:03").assertIsDisplayed()
        rule.onNodeWithContentDescription("Target 5").assertIsDisplayed()

        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()
    }

    @Test
    fun processDeathOnEditorPreservesUnsavedChanges() {
        val saved = Drill("Editor Restore", id = "d-ed", steps = listOf(Step(1), Step(4)))
        store.save(saved)
        val restorationTester = StateRestorationTester(rule)
        mountApp(restorationTester)

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Editor Restore").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Add target 9").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        rule.onNodeWithText("Editor Restore").assertIsDisplayed()
        rule.onNodeWithText("3 steps  ·  3 balls").assertIsDisplayed()
    }

    @Test
    fun startConnectsFirstRestoresTheRequestedDrillAndPreviewSkipsTheWarning() {
        store.setWarningEnabled(true)
        val chosen = Drill("Warning restore", id = "d-warning", steps = listOf(Step(9)))
        store.save(chosen)
        store.select(chosen.id)
        val restore = StateRestorationTester(rule)
        mountApp(restore)
        rule.onNodeWithText("Start drill").performClick()
        // No Y1 is connected, so the connect panel comes first.
        rule.onNodeWithText("Danger").assertDoesNotExist()
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Preview offline").performClick()
        rule.onNodeWithText("Danger").assertDoesNotExist()
        rule.onNodeWithText("Warning restore").assertIsDisplayed()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
    }

    @Test
    fun aTrainingIsMarkedAsPlayedOnlyOnceItsSessionOpens() {
        val training = BuiltInTrainings.forSport(store.sport).first()
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        assertEquals(null, store.outing)
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        assertEquals(training.id, store.outing?.trainingId)
    }

    @Test
    fun homeShowsTheTrainingAndTheDrillThatWillResume() {
        val training = BuiltInTrainings.forSport(store.sport).first()
        val items = store.itemsOf(training)
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("SELECTED").assertIsDisplayed()
        rule.onNodeWithText(training.name).assertIsDisplayed()
        rule.onNodeWithText(items.first().name).assertIsDisplayed()
        rule.onNodeWithText("Drill 1 of ${items.size}").assertDoesNotExist()
        rule.runOnIdle { store.playOuting(training.id, items[1].entry.id, System.currentTimeMillis()) }
        rule.onNodeWithText(items[1].name).assertIsDisplayed()
        rule.onNodeWithText("Drill 2 of ${items.size}").assertDoesNotExist()
        rule.onNodeWithText("Continue training").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun homeShowsDrillTagsWithoutTargetChipsAndQuickShotStatsInsteadOfTags() {
        val drill = Drill("Forehand practice", steps = listOf(Step(5)), tags = listOf("Forehand"))
        val quick = Drill("Single feed", shot = store.custom.shot, tags = listOf("Backhand"))
        store.save(drill)
        store.save(quick)
        store.select(drill.id)
        mountApp()
        rule.onNodeWithContentDescription("Forehand", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Target 5", useUnmergedTree = true).assertDoesNotExist()
        rule.runOnIdle { store.select(quick.id) }
        rule.onNodeWithContentDescription("Backhand", useUnmergedTree = true).assertDoesNotExist()
        listOf("Speed", "Aim", "Angle", "Spin", "Feed").forEach {
            rule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed()
        }
        fun bounds(label: String) = rule.onNodeWithText(label, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val mode = bounds("Mode")
        val badge = bounds(quick.shot!!.runMode.label)
        assertTrue(badge.top >= mode.bottom && badge.left <= mode.right && badge.right >= mode.left)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun homeCourtKeepsItsSizeAboveDrillTagsAndQuickShotSettings() {
        mountApp()
        fun court() = rule.onNodeWithTag("Home landing court", useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val height = with(rule.density) { 67.dp.roundToPx().toFloat() }
        for (sport in Sport.entries) {
            val drill = Drill("Volley", steps = listOf(Step(5)), bagPosition = sport.backPosition, tags = listOf("Touch"))
            val dynamic = Drill("Alternating forehands and backhands", bagPosition = sport.backPosition,
                graph = RandomGraph(listOf(DrillState(listOf(Step(3), Step(7)), 0f, 0f))), tags = listOf("Volley"))
            val quick = Drill("Alternating forehands and backhands with recovery", bagPosition = sport.backPosition,
                shot = BasicShot(recoveryCheck = true))
            rule.runOnIdle {
                store.chooseSport(sport)
                store.save(drill)
                store.save(dynamic)
                store.save(quick)
                store.select(drill.id)
            }
            val before = court()
            assertEquals(height, before.height, .5f)
            assertEquals(height * 2 * ShotGeometry.courtHalfWidth(sport) / ShotGeometry.courtHalf(sport), before.width, .6f)
            val tags = rule.onNodeWithContentDescription("Touch", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue(tags.top > before.bottom)

            rule.runOnIdle { store.select(dynamic.id) }
            val random = court()
            assertEquals(before.size, random.size)
            val dynamicTag = rule.onNodeWithText("Dynamic", useUnmergedTree = true).assertIsDisplayed()
            assertTrue(dynamicTag.fetchSemanticsNode().boundsInRoot.top > random.bottom)
            rule.onNodeWithContentDescription("Volley", useUnmergedTree = true).assertIsDisplayed()

            rule.runOnIdle { store.select(quick.id) }
            val after = court()
            assertEquals(before.size, after.size)
            assertEquals(before.right, after.right)
            val mode = rule.onNodeWithText("Mode", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val note = rule.onNodeWithText("Recovery Check", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(mode.top > maxOf(after.bottom, note.bottom))
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactHomeKeepsQuickShotBelowTheConnectionControls() {
        store.select(CUSTOM_ID)
        mountApp()
        val court = rule.onNodeWithTag("Home landing court", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(with(rule.density) { 67.dp.roundToPx().toFloat() }, court.height, .5f)
        fun bounds(label: String) = rule.onNodeWithText(label, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("SELECTED").top > bounds("Connect").bottom)
        assertTrue(bounds("Mode").top > court.bottom)
        rule.onNodeWithText("Start Quick Shot").assertIsDisplayed()
    }

    @Test
    fun homeTilesStayInPlaceWhenSelectionHeightChanges() {
        val training = Training("Empty training")
        store.saveTraining(training)
        store.select(training.id)
        mountApp()
        fun tileBounds() = listOf("Training", "My Drills", "New Drill", "Quick Shot").map {
            rule.onAllNodesWithText(it).onLast().fetchSemanticsNode().boundsInRoot
        }
        val before = tileBounds()
        rule.runOnIdle { store.select(CUSTOM_ID) }
        rule.onNodeWithText("Aim", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(before, tileBounds())
    }

    @Test
    fun homeSelectedQuickShotOpensScratchEditorWithStart() {
        mountApp()

        // FlightCourt animates without end, so step the clock by hand.
        rule.mainClock.autoAdvance = false
        rule.onAllNodesWithText("Quick Shot").onFirst().performClick()
        rule.mainClock.advanceTimeBy(400)

        // Only the scratch Quick Shot shows Start beside Save drill.
        rule.onNodeWithText("Start").assertIsDisplayed()
        rule.onNodeWithText("Save drill").assertIsDisplayed()

        rule.onNodeWithText("Start").performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Preview offline").performSemanticsAction(SemanticsActions.OnClick)
        ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(500)
        ShadowLooper.idleMainLooper()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
        rule.onNodeWithText("Quick Shot").assertIsDisplayed()
        assert(store.drills.none { it.id == CUSTOM_ID })
    }

    @Test
    fun exitingSessionDisablesPlaybackMidExitAnimation() {
        val oneStep = Drill("Exit Guard", id = "d-exit", steps = listOf(Step(5, feed = 9)))
        store.save(oneStep)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()
        startDrillOfflineFromDrills("Exit Guard")

        // While the session leaves for Drills, its Play button must be disabled.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.advanceTimeBy(48)
        rule.onNodeWithContentDescription("Play preview").assertIsNotEnabled()
        rule.mainClock.advanceTimeBy(400)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("My Drills").assertIsDisplayed()
    }

    @Test
    fun lapsedOutingReconcilesSessionBackToPlaylist() {
        val training = BuiltInTrainings.forSport(store.sport).first()
        store.select(training.id)
        mountApp()

        rule.onNodeWithText("Start training").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Next drill").assertIsDisplayed()

        val future = System.currentTimeMillis() + Outing.Lapse + 60_000L
        rule.runOnUiThread { store.lapseOuting(future) }
        rule.waitForIdle()

        // Back on the playlist, not stuck with dead Next and Play buttons.
        rule.onNodeWithText("Start training").assertIsDisplayed()
    }

    @Test
    fun tapOnDepartingSettingsCannotOpenCalibration() {
        mountApp()
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText(TrajectoryCalibration.title).assertIsDisplayed()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.advanceTimeBy(48)
        rule.onNodeWithText(TrajectoryCalibration.title).performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("My Drills").assertIsDisplayed()
    }

    @Test
    fun sessionStartedFromBuiltinDetailReturnsToThatDetail() {
        store.select(Sport.Tennis.firstPreset)
        mountApp()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Toss").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Start").performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Preview offline").performSemanticsAction(SemanticsActions.OnClick)
        ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(500)
        ShadowLooper.idleMainLooper()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Customize").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("Back").onLast().performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("Create training").assertIsDisplayed()
    }

    @Test
    fun copyingABuiltInTrainingAsksForANameFirst() {
        val basics = BuiltInTrainings.forSport(store.sport).first()
        mountApp()
        rule.onNodeWithText("Training").performClick()
        rule.onNodeWithText(basics.name).performClick()
        rule.onNodeWithContentDescription("Copy to My Trainings").performClick()
        rule.onNodeWithText("Copy training?").assertIsDisplayed()
        rule.onNodeWithText("Basics - copy").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        assertTrue(store.trainings.isEmpty())

        rule.onNodeWithContentDescription("Copy to My Trainings").performClick()
        rule.onNodeWithText("Copy").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Basics - copy"), store.trainings.map { it.name })
        assertEquals("Basics - copy 2", store.suggestTrainingCopyName(basics))
    }

    @Test
    fun nextOfflineDrillReplacesSessionAndBackReturnsToPlaylist() {
        val training = BuiltInTrainings.forSport(store.sport).first()
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        rule.onNodeWithText("Next drill").performClick()
        rule.onNodeWithText("Drill 2 of ${training.entries.size}").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Continue").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("My Drills").assertIsDisplayed()
    }

    @Test
    fun previousOfflineDrillGoesBackOneDrillAndIsMissingOnTheFirst() {
        val training = BuiltInTrainings.forSport(store.sport).first()
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        rule.onNodeWithContentDescription("Previous drill").assertDoesNotExist()
        rule.onNodeWithText("Next drill").performClick()
        rule.onNodeWithText("Drill 2 of ${training.entries.size}").assertIsDisplayed()
        rule.onNodeWithContentDescription("Previous drill").performClick()
        rule.onNodeWithText("Drill 1 of ${training.entries.size}").assertIsDisplayed()
        assertEquals(training.entries.first().id, store.outing?.entryId)
    }

    @Test
    fun aSessionStartsWithItsPlacesBallLimitAndChangesItBeforePlay() {
        val drill = Drill("Limit Guard", id = "d-limit", steps = listOf(Step(5)))
        store.save(drill)
        val training = Training("Limits", "t-limit", listOf(TrainingEntry(drill.id, "e-limit", balls = 30)))
        store.saveTraining(training)
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("Start training").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        rule.onNodeWithText("0/30").assertIsDisplayed()
        rule.onNodeWithContentDescription("Increase ball limit").performClick()
        rule.onNodeWithText("0/35").assertIsDisplayed()
        rule.onNodeWithContentDescription("Play preview").performClick()
        rule.onNodeWithContentDescription("Decrease ball limit").assertIsNotEnabled()
        // The session's change stays in the session.
        assertEquals(30, store.training(training.id)?.entries?.single()?.balls)
    }

    @Test
    fun drillCardsShowTheBagPositionAndTheTargetsWhenOpened() {
        val node = DrillState(listOf(Step(3), Step(3)), x = 120f, y = 120f, id = "n1")
        val dynamic = Drill("Dynamic Card", id = "d-dyn", graph = RandomGraph(listOf(node), startId = node.id))
        val sequence = Drill("Sequence Card", id = "d-seq", steps = listOf(Step(2), Step(7)))
        val corner = CustomBagPosition(name = "Deuce corner", x = -2.5f, fromBack = 4f, angleDeg = 15)
        val custom = Drill("Custom Card", id = "d-custom", steps = listOf(Step(5)), customBag = corner)
        store.save(dynamic)
        store.save(sequence)
        store.save(custom)
        store.select(sequence.id)
        mountApp()

        rule.onNodeWithText("My Drills").performClick()
        rule.waitForIdle()

        // Closed cards: no type chip bar, no overflow menu, the bag position written out, and no targets. A dynamic
        // drill says so with a tag.
        rule.onNodeWithText("All").assertDoesNotExist()
        rule.onNodeWithContentDescription("More actions for Sequence Card").assertDoesNotExist()
        rule.onAllNodesWithContentDescription("Bag position: Baseline").onFirst().assertIsDisplayed()
        rule.onNodeWithContentDescription("Dynamic, in random order").assertDoesNotExist()
        rule.onNode(hasText("Dynamic Card") and hasText("Dynamic")).assertIsDisplayed()
        rule.onNode(hasText("Sequence Card") and hasText("Dynamic")).assertDoesNotExist()

        // A custom position shows only its parameters on the card; screen readers still hear its name. Each card
        // also holds an unseen copy of its closed contents that sizes the name, so one of the two lines shows.
        rule.onNodeWithContentDescription("Bag position: Deuce corner, Left 2.5 m · 4 m · +15°").assertIsDisplayed()
        rule.onNodeWithText("Deuce corner", useUnmergedTree = true).assertDoesNotExist()
        val lines = rule.onAllNodesWithText("Left\u202F2.5m\u2002|\u20024m\u2002|\u2002+15°", useUnmergedTree = true)
        lines.assertCountEquals(2)
        assertEquals(1, (0 until 2).count { lines[it].isDisplayed() })

        // Opening a card shows the overflow menu plus Edit and Start.
        rule.onNodeWithText("Sequence Card").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("More actions for Sequence Card").assertIsDisplayed()
        rule.onNodeWithText("Edit").assertIsDisplayed()
        rule.onNodeWithText("Start").assertIsDisplayed()

        // An open dynamic card shows each target number once.
        rule.onNodeWithText("Dynamic Card").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Dynamic, in random order").assertIsDisplayed()
        rule.onAllNodesWithContentDescription("Target 3").assertCountEquals(1)
        rule.onNodeWithContentDescription("Target 3").assertIsDisplayed()
    }

    @Test
    fun newTrainingPlaylistDecouplesBrowseFromStartAndPromptsCopyOnCustomize() {
        val training = BuiltInTrainings.forSport(store.sport).first()
        val items = store.itemsOf(training)
        val secondName = items[1].name
        store.select(training.id)
        mountApp()

        // Start drill 1, then return so Continue is anchored to drill 1.
        rule.onNodeWithText("Start training").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Continue").assertIsDisplayed()

        // Expanding drill 2 lets you browse without changing Continue, and exposes Start here + Customize.
        rule.onNodeWithText(secondName).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Continue").assertIsDisplayed()
        rule.onNodeWithText("Start here").assertIsDisplayed()
        rule.onNodeWithText("Customize").assertIsDisplayed()

        // Customize prompts with a copy explanation before opening the editor.
        rule.onNodeWithText("Customize").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Customize a copy?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Customize a copy?").assertDoesNotExist()

        // Confirming Copy & edit opens the editor with a copy of the built-in drill.
        rule.onNodeWithText("Customize").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Copy & edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Save drill").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.waitForIdle()

        // Start here starts directly from drill 2.
        rule.onNodeWithText("Start here").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Drill 2 of ${items.size}").assertIsDisplayed()
    }

    @Test
    fun homeSelectedSavedDrillOpensMyDrillsExpandedAndEditorSavesDirectly() {
        val drill = Drill("Baseline Focus", id = "d-home", steps = listOf(Step(11)))
        store.save(drill)
        store.select(drill.id)
        mountApp()

        rule.onNodeWithText("Baseline Focus").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("My Drills").assertIsDisplayed()
        rule.onNodeWithText("Edit").assertIsDisplayed()

        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Details").assertIsDisplayed()
        rule.onNodeWithText("Save").assertIsNotEnabled()

        rule.onNodeWithContentDescription("Add target 15").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Save").assertIsEnabled()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("My Drills").assertIsDisplayed()
        assertEquals(listOf(11, 15), store.drills.single().steps.map { it.target })
    }

    @Test
    fun settingsGroupsDrillCardCustomizationUnderAppearance() {
        mountApp()
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Appearance").assertIsDisplayed()
        rule.onNodeWithText("Kitchen Color").assertDoesNotExist()
        rule.onNodeWithText("3D preview on open").assertDoesNotExist()
        rule.onNodeWithText("Drill cards").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3D preview on open").assertIsDisplayed()
        rule.onNodeWithText("Preview speed").assertIsDisplayed()
        rule.onNodeWithText("Court side").assertIsDisplayed()
        rule.onNodeWithText("Bag position").assertIsDisplayed()
    }

    @Test
    fun pickleballSettingsLetsUserChooseDarkOrLightKitchen() {
        store.chooseSport(Sport.Padel)
        mountApp()
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Kitchen Color").assertDoesNotExist()

        store.chooseSport(Sport.Pickleball)
        rule.waitForIdle()
        rule.onNodeWithText("Kitchen Color").assertIsDisplayed()
        rule.onNodeWithText("Dark").assertIsDisplayed()
        rule.onNodeWithText("Light").assertIsDisplayed()
        assertEquals(KitchenStyle.Light, store.kitchenStyle)

        rule.onNodeWithText("Dark").performClick()
        rule.waitForIdle()
        assertEquals(KitchenStyle.Dark, store.kitchenStyle)

        rule.onNodeWithText("Light").performClick()
        rule.waitForIdle()
        assertEquals(KitchenStyle.Light, store.kitchenStyle)
    }

    @Test
    fun calibrationLaunchAlwaysShowsDangerWarningEvenWithSafetyReminderOff() {
        store.setWarningEnabled(false)
        store.markCalibrationGuideSeen()
        mountApp()
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TrajectoryCalibration.title).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Launch").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Danger").assertIsDisplayed()
        rule.onNodeWithText("Continue sends one test ball. Keep the launch path clear and stand away from the ball outlet.")
            .assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Danger").assertDoesNotExist()
    }
}

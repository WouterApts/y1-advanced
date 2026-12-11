package y1.advanced.app.navigation

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BuiltInTrainings
import y1.advanced.app.data.CUSTOM_ID
import y1.advanced.app.data.CustomBagPosition
import y1.advanced.app.data.Drill
import y1.advanced.app.data.DrillState
import y1.advanced.app.data.Outing
import y1.advanced.app.data.RandomGraph
import y1.advanced.app.data.Sport
import y1.advanced.app.data.Step
import y1.advanced.app.data.Training
import y1.advanced.app.data.TrainingEntry
import y1.advanced.app.data.Welcome
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.ui.calibration.TrajectoryCalibration
import y1.advanced.app.ui.drill.CustomBagPositionsState
import y1.advanced.app.ui.drill.LocalCustomBagPositions
import y1.advanced.app.ui.theme.AdvancedTheme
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
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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

    private fun mountApp(restorationTester: StateRestorationTester? = null) {
        val content: @androidx.compose.runtime.Composable () -> Unit = {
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
    fun aFreshInstallPicksASportThenLearnsWhereToChangeIt() {
        store.advanceWelcome(Welcome.ChooseSport)
        mountApp()

        rule.onNodeWithText("Welcome to Y1 Advanced!").assertIsDisplayed()
        rule.onNodeWithText("Padel").performClick()
        rule.waitForIdle()
        assertEquals(Sport.Padel, store.sport)
        assertEquals(Welcome.SportTip, store.welcome)

        // Tapping the highlighted header ends the tip and opens the sport menu.
        rule.onNodeWithText("Switch sport here").assertIsDisplayed()
        rule.onNodeWithContentDescription("Change sport").performClick()
        rule.waitForIdle()
        assertEquals(Welcome.Done, store.welcome)
        rule.onNodeWithText("Switch sport here").assertDoesNotExist()
        rule.onNodeWithText("Tennis").assertIsDisplayed()
        rule.onNodeWithContentDescription("Selected").assertIsDisplayed()
    }

    @Test
    fun aTapAnywhereEndsTheSportTip() {
        store.advanceWelcome(Welcome.SportTip)
        mountApp()

        rule.onNodeWithText("Switch sport here").assertIsDisplayed()
        rule.onRoot().performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals(Welcome.Done, store.welcome)
        rule.onNodeWithText("Switch sport here").assertDoesNotExist()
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
        rule.onNodeWithContentDescription("Step 3, target 9").assertIsDisplayed()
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

        rule.onNodeWithContentDescription("Step 3, target 5").assertIsDisplayed()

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
        rule.onNodeWithContentDescription("Step 3, target 5").assertIsDisplayed()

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
        rule.onNodeWithText("Start").performClick()
        // No Y1 is connected, so the connect panel comes first.
        rule.onNodeWithText("Extreme Danger").assertDoesNotExist()
        restore.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Preview offline").performClick()
        rule.onNodeWithText("Extreme Danger").assertDoesNotExist()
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
    fun homeTilesStayInPlaceWhenSelectionHeightChanges() {
        val training = Training("Empty training")
        store.saveTraining(training)
        store.select(training.id)
        mountApp()
        fun tileBounds() = listOf("Training", "My Drills", "New Drill", "Quick Shot").map {
            rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot
        }
        val before = tileBounds()
        rule.runOnIdle { store.select(CUSTOM_ID) }
        rule.onNodeWithText("Aim", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(before, tileBounds())
    }

    @Test
    fun homeSelectedQuickShotOpensScratchEditorWithStart() {
        store.select(CUSTOM_ID)
        mountApp()

        // FlightCourt animates without end, so step the clock by hand.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Quick shot").performClick()
        rule.mainClock.advanceTimeBy(400)

        // Only the scratch Quick Shot shows Start beside Save drill.
        rule.onNodeWithText("Start").assertIsDisplayed()
        rule.onNodeWithText("Save drill").assertIsDisplayed()

        rule.onNodeWithText("Start").performClick()
        rule.mainClock.advanceTimeBy(400)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Quick shot").assertIsDisplayed()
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
        rule.onNodeWithText("Drill 2 of ${training.entries.size} · Preview").assertIsDisplayed()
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
        rule.onNodeWithText("Drill 2 of ${training.entries.size} · Preview").assertIsDisplayed()
        rule.onNodeWithContentDescription("Previous drill").performClick()
        rule.onNodeWithText("Drill 1 of ${training.entries.size} · Preview").assertIsDisplayed()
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
        val node = DrillState(listOf(Step(3)), x = 120f, y = 120f, id = "n1")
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

        // An open dynamic card shows its targets.
        rule.onNodeWithText("Dynamic Card").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Dynamic, in random order").assertIsDisplayed()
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
        rule.onNodeWithText("Drill 2 of ${items.size} · Preview").assertIsDisplayed()
    }
}

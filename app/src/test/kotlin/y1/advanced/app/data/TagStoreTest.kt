package y1.advanced.app.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TagStoreTest {
    private lateinit var app: Application

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun aFirstLaunchStartsWithTheTennisQuickShot() {
        val custom = AdvancedStore(app).custom
        assertEquals(CUSTOM_ID, custom.id)
        assertEquals(BagPosition.BASELINE, custom.placement)
        assertEquals(BasicShot(speed = 10, angle = 30, spin = 0, feed = 7, runMode = RunMode.NORMAL, aim = 0f), custom.shot)
    }

    @Test fun onlyAFreshInstallIsWelcomedAndTheStepIsSaved() {
        assertEquals(Welcome.ChooseSport, AdvancedStore(app).welcome)
        AdvancedStore(app).advanceWelcome(Welcome.SportTip)
        assertEquals(Welcome.SportTip, AdvancedStore(app).welcome)

        // Data saved before the welcome existed means the app is already in use.
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().putString("sport", "Padel").commit()
        assertEquals(Welcome.Done, AdvancedStore(app).welcome)
    }

    @Test fun drillCardSettingsUseDefaultsUntilTheUserSavesChoices() {
        val store = AdvancedStore(app)
        assertEquals(CourtSide.Left, store.courtSide)
        assertEquals(BagStyle.Graphic, store.bagStyle)
        assertEquals(StartButton.Below, store.startButton)

        store.changeCourtSide(CourtSide.Right)
        store.changeBagStyle(BagStyle.Text)
        store.changeStartButton(StartButton.Above)

        val reloaded = AdvancedStore(app)
        assertEquals(CourtSide.Right, reloaded.courtSide)
        assertEquals(BagStyle.Text, reloaded.bagStyle)
        assertEquals(StartButton.Above, reloaded.startButton)
    }

    @Test fun renameMergeAndDeleteReachEveryDrillAndAreSaved() {
        val store = AdvancedStore(app)
        store.save(Drill("Slice", "a", steps = listOf(Step(6)), tags = listOf("Backhands", "Slice")))
        store.save(Drill("Rally", "b", steps = listOf(Step(7)), tags = listOf("Backhand", "Footwork")))
        store.addRecord(SessionRecord("Slice", 0, 1, balls = 10, ms = 1000, tags = listOf("Backhands"), training = false))
        val savedAt = store.drills.first { it.id == "a" }.updatedAt

        // Renaming onto an existing tag merges the two under its spelling, in drills and history alike.
        store.renameTag("backhands", "BACKHAND")
        assertEquals(listOf("Backhand", "Footwork", "Slice"), store.allTags)
        assertEquals(listOf("Backhand", "Slice"), store.drills.first { it.id == "a" }.tags)
        assertEquals(listOf("Backhand"), store.history.single().tags)
        assertEquals(savedAt, store.drills.first { it.id == "a" }.updatedAt)

        // Deleting takes the tag off the drills but leaves past sessions as they were.
        store.renameTag("Backhand", "")
        assertEquals(listOf("Footwork", "Slice"), store.allTags)
        assertEquals(listOf("Backhand"), store.history.single().tags)

        val reloaded = AdvancedStore(app)
        assertEquals(listOf("Footwork", "Slice"), reloaded.allTags)
        assertEquals(0, reloaded.tagLibrary.uses("Backhand"))
        assertEquals(1, reloaded.tagLibrary.uses("footwork"))
    }

    @Test fun drillFilterStaysPerSportFollowsRenamesAndMakesWayForASavedDrill() {
        val store = AdvancedStore(app)
        store.save(Drill("Slice", "a", steps = listOf(Step(6)), tags = listOf("Backhand", "Slice")))
        store.save(Drill("Rally", "b", steps = listOf(Step(7)), tags = listOf("Backhand")))
        store.drillFilter = DrillFilter(type = DrillType.Sequence, tags = listOf("Backhand", "Slice"))

        store.chooseSport(Sport.Padel)
        assertEquals(DrillFilter(), store.drillFilter)
        store.chooseSport(Sport.Tennis)
        assertEquals(listOf("Backhand", "Slice"), store.drillFilter.tags)

        store.renameTag("slice", "Chip")
        assertEquals(listOf("Backhand", "Chip"), store.drillFilter.tags)

        // Only the tag that hides Rally goes; the rest of the filter stays.
        store.revealDrill("b")
        assertEquals(DrillFilter(type = DrillType.Sequence, tags = listOf("Backhand")), store.drillFilter)

        assertEquals(DrillFilter(), AdvancedStore(app).drillFilter)
    }
}

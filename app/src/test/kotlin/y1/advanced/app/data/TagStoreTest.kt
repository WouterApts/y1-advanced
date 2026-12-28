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

    @Test fun aFirstLaunchSelectsTheStarterQuickShotForEitherSport() {
        val store = AdvancedStore(app)
        val shot = BasicShot(speed = 10, angle = 30, spin = 0, feed = 7, runMode = RunMode.TWO_LINE, aim = 0f)
        for ((sport, placement) in listOf(Sport.Tennis to BagPosition.BASELINE, Sport.Padel to BagPosition.GLASS)) {
            store.chooseSport(sport)
            assertEquals(CUSTOM_ID, store.selected)
            assertEquals(CUSTOM_ID, store.custom.id)
            assertEquals(placement, store.custom.placement)
            assertEquals(shot, store.custom.shot)
            assertEquals(emptyList<String>(), selectionOf(store.custom, null)?.tags)
        }
    }

    @Test fun reopeningKeepsTheLoadedDrillAndTheEditedQuickShot() {
        val store = AdvancedStore(app)
        val edited = store.custom.copy(shot = BasicShot(speed = 8))
        store.saveCustom(edited)
        val loaded = Drill("Rally", "rally", steps = listOf(Step(7)))
        store.save(loaded)
        store.select(loaded.id)

        val reloaded = AdvancedStore(app)
        assertEquals(loaded.id, reloaded.selected)
        assertEquals(edited, reloaded.custom)
    }

    @Test fun theQuickShotNeverHasTags() {
        // Earlier versions stored the Quick Shot with three tags, which every drill saved from it then got.
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit()
            .putString("custom", """{"name":"Quick Shot","id":"custom","shot":{"speed":8},"tags":["Baseline","Forehand"]}""").commit()
        val store = AdvancedStore(app)
        assertEquals(8, store.custom.shot?.speed)
        assertEquals(emptyList<String>(), store.custom.tags)

        // A built-in drill that is customized and started without saving becomes the Quick Shot.
        store.saveCustom(store.custom.copy(tags = listOf("Net")))
        assertEquals(emptyList<String>(), store.custom.tags)
        assertEquals(emptyList<String>(), AdvancedStore(app).custom.tags)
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
        assertEquals(PreviewSpeed.Real, store.previewSpeed)
        assertEquals(KitchenStyle.Light, store.kitchenStyle)

        store.changeCourtSide(CourtSide.Right)
        store.changeBagStyle(BagStyle.Text)
        store.changePreviewSpeed(PreviewSpeed.Fast)
        store.changeKitchenStyle(KitchenStyle.Dark)

        val reloaded = AdvancedStore(app)
        assertEquals(CourtSide.Right, reloaded.courtSide)
        assertEquals(BagStyle.Text, reloaded.bagStyle)
        assertEquals(PreviewSpeed.Fast, reloaded.previewSpeed)
        assertEquals(KitchenStyle.Dark, reloaded.kitchenStyle)
    }

    @Test fun historyKeepsTheUnsavedShotAndTrainingAcrossLibraryChangesAndRestart() {
        val store = AdvancedStore(app)
        val quick = store.custom
        val solo = Outing("", startedAt = 0).add("", 12, 24_000, 30_000, DrillSnapshot(quick).pack())
        store.addRecord(solo.soloRecord()!!)
        store.saveCustom(quick.copy(shot = BasicShot(speed = 4)))
        val saved = quick.duplicate("Warmup").copy(tags = listOf("Slice"))
        store.save(saved)
        val entry = TrainingEntry(saved.id)
        val training = Training("Saturday", entries = listOf(entry))
        store.saveTraining(training)
        store.playOuting(training.id, entry.id, 100_000)
        store.addOutingProgress(training.id, entry.id, 10, 32_000, 140_000, DrillSnapshot(saved).pack())
        store.save(saved.copy(name = "Later", shot = BasicShot(speed = 5)))
        store.endOuting(300_000)
        store.renameTag("Slice", "Chip")
        store.remove(saved)

        val restored = AdvancedStore(app).history
        assertEquals(quick, DrillSnapshot.unpack(restored.last().versions.single().snapshot)!!.drill)
        val row = restored.first().drills.single()
        assertEquals("Warmup", row.name)
        assertEquals(saved.tags, restored.first().tags)
        assertEquals(saved, DrillSnapshot.unpack(row.versions.single().snapshot)!!.drill)
        assertEquals(32_000L, restored.first().totalMs)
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

    @Test fun sampleHistoryFollowsSportSwitchesAndReloadsWithoutChangingRealHistory() {
        val store = AdvancedStore(app)
        store.showSampleHistory(true)
        assertEquals(0, store.history.size)
        for (sport in Sport.entries) {
            store.chooseSport(sport)
            val shown = store.shownHistory
            val presetIds = store.presets.map { it.id }.toSet()
            val trainingIds = store.builtInTrainings.map { it.id }.toSet()
            assertEquals(true, store.sampleHistory != null)
            assertEquals(true, shown.isNotEmpty())
            assertEquals(true, shown.filter { it.training }.all { it.sourceId in trainingIds })
            assertEquals(true, shown.filter { !it.training }.all { it.sourceId in presetIds })
            assertEquals(0, store.history.size)
        }

        val reloaded = AdvancedStore(app)
        assertEquals(Sport.Pickleball, reloaded.sport)
        assertEquals(true, reloaded.sampleHistory != null)
        assertEquals(true, reloaded.shownHistory.isNotEmpty())

        reloaded.showSampleHistory(false)
        assertEquals(null, reloaded.sampleHistory)
        assertEquals(0, reloaded.shownHistory.size)
        assertEquals(null, AdvancedStore(app).sampleHistory)
    }

    @Test fun theFineTuneTipWaitsForASavedDrillOrAFinishedSession() {
        val store = AdvancedStore(app)
        assertEquals(false, store.fineTipDue)
        store.addRecord(SessionRecord("Quick Shot", startedAt = 0, endedAt = 60_000, balls = 20, ms = 60_000, training = false))
        assertEquals(true, store.fineTipDue)
        store.markFineTipSeen()
        assertEquals(false, store.fineTipDue)
        assertEquals(false, AdvancedStore(app).fineTipDue)

        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().commit()
        val saved = AdvancedStore(app)
        saved.save(Drill("Rally", "rally", steps = listOf(Step(7))))
        assertEquals(true, saved.fineTipDue)
    }
}

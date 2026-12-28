package y1.advanced.app.data

import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val customBag = CustomBagPosition(id = "bag-1", name = "Wide left", x = -1.2f, fromBack = 1.5f, angleDeg = 10)
    private val sequence = Drill("Cross court", "d-seq",
        steps = listOf(Step(3, id = "s1", speed = 8), Step(7, id = "s2", speed = 9)),
        bagPosition = BagPosition.BASELINE, customBag = customBag, tags = listOf("Forehand", "Footwork"))
    private val dynamic = Drill("Random rally", "d-dyn",
        bagPosition = BagPosition.M2,
        graph = RandomGraph(states = listOf(DrillState(listOf(Step(6, id = "rs1")), .5f, .5f, id = "n1")), startId = "n1"),
        tags = listOf("Match"))
    private val single = Drill("Deep lob", "d-one",
        bagPosition = BagPosition.M1,
        shot = BasicShot(speed = 7, angle = 45, spin = -1, feed = 4, runMode = RunMode.TWO_LINE))
    private val trainingA = Training("Saturday", "t-1",
        entries = listOf(TrainingEntry("d-seq", "e1"), TrainingEntry("D1", "e2")),
        cover = CoverArt.ForehandMan.key)
    private val trainingB = Training("Photo cover", "t-2",
        entries = listOf(TrainingEntry("d-one", "e3")),
        cover = "photo:local-only.jpg")

    @Test fun onlyAFileWithFineStepsNeedsTheNewVersion() {
        fun version(drill: Drill): Int {
            val backup = buildBackup(Sport.Tennis, emptyList(), listOf(drill), emptyList(), emptySet(), setOf(drill.id))
            assertEquals(listOf(drill), decodeBackup(encodeBackup(backup)).getOrThrow().drills)
            return backup.version
        }
        val usual = Step(3, angle = 25, aim = 7.5f)
        assertEquals(1, version(Drill("Usual", steps = listOf(Step(3), usual))))
        assertEquals(2, version(Drill("Angle", steps = listOf(usual, usual.copy(angle = 27)))))
        assertEquals(2, version(Drill("Aim", steps = listOf(usual.copy(aim = 7f)))))
        assertEquals(1, version(Drill("Shot", shot = BasicShot(runMode = RunMode.TWO_LINE))))
        assertEquals(2, version(Drill("Width", shot = BasicShot(runMode = RunMode.TWO_LINE, spread = 5.5f))))
        assertEquals(2, version(Drill("Dynamic", graph = RandomGraph(listOf(DrillState(listOf(usual.copy(angle = 31)), 0f, 0f))))))
    }

    @Test fun roundTripPreservesDrillsTrainingsCustomBagsAndArtCoversOnly() {
        val backup = buildBackup(
            sport = Sport.Tennis,
            allTrainings = listOf(trainingA, trainingB),
            allDrills = listOf(sequence, dynamic, single),
            allCustomPositions = listOf(customBag),
            selectedTrainingIds = setOf("t-1", "t-2"),
            selectedDrillIds = setOf("d-seq", "d-dyn", "d-one"),
            now = 1_700_000_000_000L
        )
        val raw = encodeBackup(backup)
        val decoded = decodeBackup(raw).getOrThrow()

        assertEquals(1, decoded.version)
        assertEquals(Sport.Tennis, decoded.sport)
        assertEquals(2, decoded.trainings.size)
        assertEquals(CoverArt.ForehandMan.key, decoded.trainings[0].cover)
        assertNull(decoded.trainings[1].cover)
        assertEquals(3, decoded.drills.size)
        assertEquals(listOf(customBag), decoded.customPositions)
    }

    @Test fun exportingATrainingAutomaticallyIncludesReferencedDrills() {
        val backup = buildBackup(
            sport = Sport.Tennis,
            allTrainings = listOf(trainingA),
            allDrills = listOf(sequence, dynamic),
            allCustomPositions = listOf(customBag),
            selectedTrainingIds = setOf("t-1"),
            selectedDrillIds = emptySet()
        )
        assertEquals(listOf("t-1"), backup.trainings.map { it.id })
        assertEquals(listOf("d-seq"), backup.drills.map { it.id })
        assertEquals(listOf(customBag), backup.customPositions)
    }

    @Test fun importIsIdempotentAndNonDestructiveOnCollisions() {
        val backup = buildBackup(
            sport = Sport.Tennis,
            allTrainings = listOf(trainingA),
            allDrills = listOf(sequence, dynamic),
            allCustomPositions = listOf(customBag),
            selectedTrainingIds = setOf("t-1"),
            selectedDrillIds = setOf("d-seq", "d-dyn")
        )

        val first = mergeBackup(emptyList(), emptyList(), emptyList(), backup, setOf("t-1"), setOf("d-seq", "d-dyn"), now = 100L)
        assertEquals(2, first.drillsAdded)
        assertEquals(1, first.trainingsAdded)
        assertEquals(listOf("bag-1"), first.customPositions.map { it.id })

        val repeat = mergeBackup(first.drills, first.trainings, first.customPositions, backup, setOf("t-1"), setOf("d-seq", "d-dyn"), now = 200L)
        assertEquals(0, repeat.drillsAdded)
        assertEquals(0, repeat.trainingsAdded)
        assertEquals(first.drills.size, repeat.drills.size)
        assertEquals(first.trainings.size, repeat.trainings.size)

        // A changed drill with the same name and id keeps the existing drill and remaps the imported training.
        val modified = sequence.copy(steps = listOf(Step(11, id = "s9", speed = 10)))
        val modifiedBackup = backup.copy(drills = listOf(modified), trainings = listOf(trainingA))
        val collided = mergeBackup(first.drills, first.trainings, first.customPositions, modifiedBackup, setOf("t-1"), setOf("d-seq"), now = 300L)
        assertEquals(1, collided.drillsAdded)
        assertEquals(1, collided.trainingsAdded)
        val addedDrill = collided.drills.last()
        assertEquals("Cross court 2", addedDrill.name)
        assertNotEquals("d-seq", addedDrill.id)
        val addedTraining = collided.trainings.last()
        assertEquals("Saturday 2", addedTraining.name)
        assertEquals(listOf(addedDrill.id, "D1"), addedTraining.entries.map { it.drillId })
    }

    @Test fun drillNotesSurviveBackupAndCountWhenCheckingForDuplicates() {
        val old = decodeBackup("""{"version":1,"drills":[{"id":"d-seq","name":"Cross court"}]}""").getOrThrow()
        assertEquals("", old.drills.single().note)
        val annotated = sequence.copy(note = "Recover to the centre.\nSplit step.")
        val decoded = decodeBackup(encodeBackup(LibraryBackup(drills = listOf(annotated)))).getOrThrow()
        val merged = mergeBackup(listOf(sequence), emptyList(), emptyList(), decoded, emptySet(), setOf(sequence.id))
        assertEquals(listOf("", annotated.note), merged.drills.map { it.note })
    }

    @Test fun invalidOrEmptyBackupsAreRejected() {
        assertTrue(decodeBackup("not json").isFailure)
        assertTrue(decodeBackup("""{"version":1,"sport":"Tennis","trainings":[],"drills":[]}""").isFailure)
        assertTrue(decodeBackup("""{"version":99,"sport":"Tennis","drills":[{"name":"A"}]}""").isFailure)
    }
}

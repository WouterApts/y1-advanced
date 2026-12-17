package y1.advanced.app.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class SampleSessionsTest {
    private val presets = listOf("D1" to "Toss", "D2" to "Baseline", "D4" to "Volley", "D5" to "Overhead", "D6" to "Moonball")
        .map { (id, name) -> Preset(id, name, "Basic", emptyList(), emptyList()) }
    private val today = LocalDate.of(2026, 12, 3)
    private val sessions = sampleSessions(presets, BuiltInTrainings.forSport(Sport.Tennis), today, ZoneOffset.UTC)

    @Test fun samplesSpanSixWeeksEndingTodayNewestFirst() {
        assertEquals(sessions.sortedByDescending { it.startedAt }, sessions)
        assertEquals(sessions.size, sessions.map { it.id }.toSet().size)
        assertEquals(today, sessions.first().day(ZoneOffset.UTC))
        assertEquals(today.minusDays(41), sessions.last().day(ZoneOffset.UTC))
        assertTrue(sessions.any { it.training && !it.complete })
        assertTrue(sessions.filter { it.training }.all { record -> record.drills.sumOf { it.balls } == record.balls })
    }

    @Test fun todaysDrillsCanJoinTodaysTrainingAndPointAtBuiltIns() {
        val drills = sessions.filter { !it.training && it.day(ZoneOffset.UTC) == today }
        assertEquals(2, drills.size)
        assertTrue(drills.all { drill -> presets.any { it.id == drill.sourceId && it.name == drill.name } })
        val trainings = sessions.trainingsForAll(drills, ZoneOffset.UTC)
        assertEquals(today, trainings.first().day(ZoneOffset.UTC))
    }

    @Test fun samplesAreTheSameAllDay() {
        assertEquals(sessions, sampleSessions(presets, BuiltInTrainings.forSport(Sport.Tennis), today, ZoneOffset.UTC))
        assertTrue(sampleSessions(emptyList(), BuiltInTrainings.forSport(Sport.Tennis), today).isEmpty())
    }

    @Test fun padelAndPickleballSamplesUseTheirOwnPresetsAndTrainings() {
        val cases = listOf(
            Sport.Padel to listOf(padelTestPreset()),
            Sport.Pickleball to pickleballPresets()
        )
        for ((sport, sportPresets) in cases) {
            val trainings = BuiltInTrainings.forSport(sport)
            val generated = sampleSessions(sportPresets, trainings, today, ZoneOffset.UTC)
            assertTrue(generated.isNotEmpty())
            assertEquals(generated.size, generated.map { it.id }.toSet().size)
            val presetIds = sportPresets.map { it.id }.toSet()
            val trainingIds = trainings.map { it.id }.toSet()
            assertTrue(generated.filter { it.training }.all { it.sourceId in trainingIds })
            assertTrue(generated.filter { !it.training }.all { it.sourceId in presetIds })
        }
    }
}

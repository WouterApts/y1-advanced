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
}

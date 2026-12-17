package y1.advanced.app.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SupportPromptTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun record(i: Int) = SessionRecord("Session $i", i * 1000L, i * 1000L + 500L, balls = 10, ms = 500L)

    @Before fun clear() {
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun queuesAfterFiveSessionsOnADayLaterThanMilestoneAndOnlyOnce() {
        val day1 = LocalDate.of(2026, 12, 13)
        val day2 = day1.plusDays(1)
        val store = AdvancedStore(app)

        repeat(3) { store.addRecord(record(it)) }
        store.chooseSport(Sport.Padel)
        store.addRecord(record(3))
        store.queueSupportPrompt(day1, enabled = true)
        assertFalse(store.supportPromptPending)

        store.addRecord(record(4))
        store.queueSupportPrompt(day1, enabled = true)
        assertFalse(store.supportPromptPending)

        store.addRecord(record(5))
        store.queueSupportPrompt(day1, enabled = true)
        assertFalse(store.supportPromptPending)

        val nextDay = AdvancedStore(app)
        assertFalse(nextDay.supportPromptPending)
        nextDay.addRecord(record(6))
        nextDay.queueSupportPrompt(day2, enabled = true)
        assertTrue(nextDay.supportPromptPending)

        nextDay.markSupportPromptShown()
        assertFalse(nextDay.supportPromptPending)
        nextDay.addRecord(record(7))
        nextDay.queueSupportPrompt(day2.plusDays(1), enabled = true)
        assertFalse(nextDay.supportPromptPending)
    }

    @Test fun automaticPromptIsOffByDefault() {
        val store = AdvancedStore(app)
        repeat(6) { store.addRecord(record(it)) }
        store.queueSupportPrompt(LocalDate.of(2026, 12, 13))
        store.queueSupportPrompt(LocalDate.of(2026, 12, 14))
        assertFalse(store.supportPromptPending)
    }
}

package y1.advanced.app.navigation

import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BuiltInTrainings
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Step
import y1.advanced.app.data.Welcome
import y1.advanced.app.machine.Y1Connection
import y1.advanced.app.ui.theme.AdvancedTheme
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A release build plays sessions on the Y1 only. Clearing the debuggable flag makes this debug test run as one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ReleasePlaybackTest {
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
            markCollectionTipSeen()
            advanceWelcome(Welcome.Done)
        }
        connection = Y1Connection(app)
    }

    private fun debuggable(on: Boolean) {
        val info = rule.activity.applicationInfo
        info.flags = if (on) info.flags or ApplicationInfo.FLAG_DEBUGGABLE else info.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
    }

    private fun mountApp(restore: StateRestorationTester? = null) {
        val content: @Composable () -> Unit = {
            AdvancedTheme("Light", store.sport) {
                Surface(color = MaterialTheme.colorScheme.background) { AdvancedApp(rule.activity, store, connection) {} }
            }
        }
        if (restore != null) restore.setContent(content) else rule.setContent(content)
    }

    @Test
    fun releaseStartDrillOffersOnlyTheY1() {
        debuggable(false)
        val chosen = Drill("Release drill", id = "d-release", steps = listOf(Step(9)))
        store.save(chosen)
        store.select(chosen.id)
        mountApp()
        rule.onNodeWithText("Start drill").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Connect to your Y1").assertIsDisplayed()
        rule.onNodeWithText("Preview offline").assertDoesNotExist()
    }

    @Test
    fun releaseStartTrainingOffersOnlyTheY1() {
        debuggable(false)
        val training = BuiltInTrainings.forSport(store.sport).first()
        store.select(training.id)
        mountApp()
        rule.onNodeWithText("Start training").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Preview offline").assertDoesNotExist()
        assertEquals(null, store.outing)
    }

    @Test
    fun aRestoredPreviewClosesInRelease() {
        debuggable(true)
        val chosen = Drill("Restored preview", id = "d-restored", steps = listOf(Step(9)))
        store.save(chosen)
        store.select(chosen.id)
        val restore = StateRestorationTester(rule)
        mountApp(restore)
        rule.onNodeWithText("Start drill").performClick()
        rule.onNodeWithText("Preview offline").performClick()
        rule.onNodeWithContentDescription("Play preview").assertIsDisplayed()

        debuggable(false)
        restore.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Play preview").assertDoesNotExist()
        rule.onNodeWithText("Start drill").assertIsDisplayed()
    }
}

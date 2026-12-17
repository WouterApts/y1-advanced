package y1.advanced.app.ui.library

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import y1.advanced.app.data.AdvancedStore
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Step
import y1.advanced.app.ui.theme.AdvancedTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class DrillFilterTest {
    @get:Rule val compose = createComposeRule()

    @Before fun showDrills() {
        val store = AdvancedStore(ApplicationProvider.getApplicationContext())
        store.markCollectionTipSeen()
        store.save(Drill("Rally", steps = listOf(Step(7)), tags = listOf("Footwork", "Topspin")))
        store.save(Drill("Serve", shot = BasicShot(), tags = listOf("Lob")))
        compose.setContent {
            AdvancedTheme {
                Drills(store, "", null, false, back = {}, edit = {}, create = {}, start = { _, _ -> })
            }
        }
    }

    private fun openFilters() = compose.onNodeWithContentDescription("Sort and filter drills").performClick()
    private fun tag(name: String) = compose.onNode(hasText(name) and isToggleable())
    private fun type(name: String) = compose.onNode(hasText(name) and hasAnyAncestor(isDialog()))

    // Dispatch to the sheet's own window under Robolectric.
    private fun SemanticsNodeInteraction.tap() = assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)

    @Test fun zeroMatchesKeepEachTagSelectableAcrossReopening() {
        openFilters()
        tag("Footwork").tap()
        tag("Lob").assertTextContains("0").tap()
        tag("Footwork").assertIsOn()
        tag("Lob").assertIsOn()
        tag("Topspin").tap()
        compose.onNodeWithText("Show 0 drills").assertIsNotEnabled()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
            .performSemanticsAction(SemanticsActions.Dismiss)
        compose.onNodeWithText("No matching drills").assertIsDisplayed()

        openFilters()
        tag("Footwork").assertIsOn()
        tag("Topspin").assertIsOn()
        tag("Lob").assertIsOn().tap()
        compose.onNodeWithText("Show 1 drill").tap()
        compose.onNodeWithText("Rally").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove tag Footwork").performClick()
        compose.onNodeWithContentDescription("Remove tag Topspin").assertIsDisplayed()
        compose.onNodeWithText("Clear").performClick()
        compose.onNodeWithText("Serve").assertIsDisplayed()
    }

    @Test fun twoTapsBeforeTheNextFrameKeepBothTags() {
        openFilters()
        val first = tag("Footwork").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        val second = tag("Lob").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnIdle {
            first()
            second()
        }
        tag("Footwork").assertIsOn()
        tag("Lob").assertIsOn()
    }

    @Test fun typeAndBagCanChangeIndependentlyOfTagsEvenWhenUnused() {
        openFilters()
        type("Dynamic").tap()
        tag("Lob").tap()
        compose.onNodeWithContentDescription("On the T").tap()
        type("Dynamic").assertIsSelected()
        type("Quick Shot").tap()
        tag("Lob").assertIsOn()
        compose.onNodeWithText("Show 0 drills").assertIsNotEnabled()
        compose.onNodeWithContentDescription("On the T").assertIsSelected().tap()
        compose.onNodeWithText("Show 1 drill").assertIsEnabled()
        compose.onNodeWithText("Clear filters").tap()
        compose.onNodeWithText("Show 2 drills").assertIsEnabled()
        tag("Lob").assertIsOff()
    }
}

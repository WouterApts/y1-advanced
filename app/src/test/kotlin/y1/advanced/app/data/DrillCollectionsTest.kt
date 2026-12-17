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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DrillCollectionsTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    @Before fun clear() {
        app.getSharedPreferences("advanced", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun collectionsFollowDrillIdsAndStaySeparateBySport() {
        val store = AdvancedStore(app)
        val drill = Drill("Forehands", "fh", steps = listOf(Step(1)))
        store.save(drill)
        assertFalse(store.collectionTipSeen)
        store.markCollectionTipSeen()
        store.saveCollection(" Practice ", setOf("fh", "missing"))
        store.setMembership(Favourites, "fh", true)
        store.save(drill.copy(name = "Renamed"))
        val reopened = AdvancedStore(app)
        assertTrue(reopened.collectionTipSeen)
        assertEquals(setOf("fh"), reopened.drillCollections["Practice"])
        assertEquals(setOf("fh"), reopened.drillCollections[Favourites])
        reopened.chooseSport(Sport.Padel)
        assertEquals(mapOf(Favourites to emptySet<String>()), reopened.drillCollections)
        assertTrue(reopened.collectionTipSeen)
        reopened.chooseSport(Sport.Tennis)
        reopened.setMembership(Favourites, "fh", false)
        assertEquals(setOf("fh"), reopened.drillCollections["Practice"])
        reopened.remove(drill)
        assertTrue(AdvancedStore(app).drillCollections.values.all { it.isEmpty() })
    }

    @Test fun editingAndDeletingCollectionsDoesNotChangeTheDrills() {
        val store = AdvancedStore(app)
        store.save(Drill("Forehands", "fh", steps = listOf(Step(1))))
        val saved = store.drills
        store.saveCollection("Warmup", emptySet())
        for (name in listOf(" FAVOURITES ", "all drills", "My Drills", "warmup")) {
            assertTrue(store.collectionNameTaken(name))
        }
        store.saveCollection("Warm-up", setOf("fh"), "Warmup")
        assertFalse("Warmup" in store.drillCollections)
        assertEquals(setOf("fh"), store.drillCollections["Warm-up"])
        store.removeCollection("Warm-up")
        assertEquals(saved, AdvancedStore(app).drills)
    }
}

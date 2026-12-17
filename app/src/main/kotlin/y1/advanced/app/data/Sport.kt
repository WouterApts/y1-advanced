package y1.advanced.app.data

import y1.advanced.app.geometry.PadelCourt
import y1.advanced.app.geometry.PickleballCourt
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.geometry.TennisCourt
import androidx.compose.runtime.*
import kotlinx.serialization.Serializable
import java.util.UUID

// The bag's back stands on the mark, [metres] in front of the baseline.
private fun onMark(metres: Float) = (metres + ShotGeometry.bagBack) / TennisCourt.half

// Padel depth is also a fraction of the tennis half court, so ShotGeometry.bagZ works for both sports.
private fun onPadelMark(metres: Float) = 1f - (PadelCourt.half - metres - ShotGeometry.bagBack) / TennisCourt.half

private fun onPickleballMark(metres: Float) = 1f - (PickleballCourt.half - metres - ShotGeometry.bagBack) / TennisCourt.half

enum class Sport(val label: String, private val prefix: String, val firstPreset: String) {
    // Tennis keys have no prefix.
    Tennis("Tennis", "", "D1"), Padel("Padel", "padel.", "P1"), Pickleball("Pickleball", "pickleball.", "PB1");

    fun key(name: String) = prefix + name
    // These are getters because Sport and BagPosition refer to each other.
    val bagPositions: List<BagPosition> get() = when (this) {
        Tennis -> listOf(BagPosition.BASELINE, BagPosition.M1, BagPosition.M2, BagPosition.M3, BagPosition.M4, BagPosition.T)
        Padel -> listOf(BagPosition.GLASS, BagPosition.PADEL_M1, BagPosition.PADEL_M2, BagPosition.PADEL_T,
            BagPosition.PADEL_SERVICE_LEFT, BagPosition.PADEL_SERVICE_RIGHT)
        Pickleball -> listOf(BagPosition.PICKLEBALL_BASELINE, BagPosition.PICKLEBALL_M1, BagPosition.PICKLEBALL_M2,
            BagPosition.PICKLEBALL_M3, BagPosition.PICKLEBALL_KITCHEN)
    }
    val backPosition: BagPosition get() = when (this) {
        Tennis -> BagPosition.BASELINE
        Padel -> BagPosition.GLASS
        Pickleball -> BagPosition.PICKLEBALL_BASELINE
    }
    // Null defaults to tennis baseline for backwards compatibility with older saved drills.
    val newDrillBag: BagPosition? get() = if (this == Tennis) null else backPosition
}

@Serializable
enum class BagPosition(val label: String, val depth: Float, val description: String = label,
    val sport: Sport = Sport.Tennis, val x: Float = 0f) {
    BASELINE("B", onMark(0f), "Baseline"),
    T("On the T", onMark(TennisCourt.half - TennisCourt.service)),
    CLOSE("At the net", 1.12f),
    M1("1 meter", onMark(1f)), M2("2 meters", onMark(2f)),
    M3("3 meters", onMark(3f)), M4("4 meters", onMark(4f)),
    GLASS("Glass", onPadelMark(0f), "Back glass", Sport.Padel),
    PADEL_M1("1 meter", onPadelMark(1f), sport = Sport.Padel),
    PADEL_M2("2 meters", onPadelMark(2f), sport = Sport.Padel),
    PADEL_T("On the T", onPadelMark(PadelCourt.half - PadelCourt.service), sport = Sport.Padel),
    // Legacy positions kept so older saved drills still load.
    PADEL_LEFT("Left corner", onPadelMark(0f), sport = Sport.Padel, x = -PadelCourt.cornerX),
    PADEL_RIGHT("Right corner", onPadelMark(0f), sport = Sport.Padel, x = PadelCourt.cornerX),
    PADEL_SERVICE_LEFT("Service line left", onPadelMark(PadelCourt.half - PadelCourt.service), sport = Sport.Padel,
        x = -PadelCourt.serviceSideX),
    PADEL_SERVICE_RIGHT("Service line right", onPadelMark(PadelCourt.half - PadelCourt.service), sport = Sport.Padel,
        x = PadelCourt.serviceSideX),
    PICKLEBALL_BASELINE("B", onPickleballMark(0f), "Baseline", Sport.Pickleball),
    PICKLEBALL_M1("1 meter", onPickleballMark(1f), sport = Sport.Pickleball),
    PICKLEBALL_M2("2 meters", onPickleballMark(2f), sport = Sport.Pickleball),
    PICKLEBALL_M3("3 meters", onPickleballMark(3f), sport = Sport.Pickleball),
    // Neo calls this TEE.
    PICKLEBALL_KITCHEN("Kitchen line", onPickleballMark(PickleballCourt.half - PickleballCourt.kitchen),
        sport = Sport.Pickleball);
}

@Serializable
data class CustomBagPosition(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** Metres; negative is the player's left. */
    val x: Float = 0f,
    /** Metres from the baseline or the back glass. */
    val fromBack: Float = 0f,
    /** 0° faces the net; positive turns right. */
    val angleDeg: Int = 0,
    val sport: Sport = Sport.Tennis
)

internal fun customBagMaxX(sport: Sport): Float = if (sport == Sport.Pickleball) 4f else 5f

internal fun customBagMaxDepth(sport: Sport): Float = when (sport) {
    Sport.Tennis -> 11f
    Sport.Padel -> 10f
    Sport.Pickleball -> 6f
}

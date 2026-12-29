package y1.advanced.app.data

import y1.advanced.app.machine.ProgramLevels
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.*
import kotlinx.serialization.json.Json
import org.json.JSONArray

data class Preset(val id: String, val name: String, val category: String, val details: List<Pair<String, String>>,
    val visits: List<SessionVisit>, val placement: BagPosition = BagPosition.BASELINE,
    val shots: List<BasicShot> = emptyList(), val drill: Drill? = null) {
    val summary get() = details.filter { it.first in setOf("Speed", "Feed", "Angle") }
        .joinToString("  ·  ") { "${it.first}\u00A0${it.second}" }.ifEmpty { details.last().second }
}

/** A built-in that plays a whole drill, such as the Advanced training's. */
internal fun builtInPreset(drill: Drill, category: String) = Preset(drill.id, drill.name, category,
    listOf("Position" to (drill.customBag?.name ?: drill.placement.label)) + shotStats(drill.graph?.playableTargets?.map { BasicShot(it.speed, it.angle, it.spin, it.feed) }
        ?: drill.shots),
    drill.shot?.let { listOf(SessionVisit(it.feed)) } ?: drill.steps.map { SessionVisit(it.feed, it.count.coerceIn(ProgramLevels.count)) }, drill.placement,
    shots = listOfNotNull(drill.shot), drill = drill)

internal fun padelPresets(): List<Preset> {
    fun basic(id: String, name: String, shot: BasicShot, bag: BagPosition = BagPosition.GLASS) =
        Preset(id, name, "Basic", listOf("Position" to bag.label) + shotStats(listOf(shot)),
            listOf(SessionVisit(shot.feed)), bag, listOf(shot))

    // Keep P1's original back-glass trajectory. The side feeds cross from the opposite service line.
    return listOf(
        basic("P1", "Back Glass", BasicShot(speed = 11, angle = 25, feed = 7)),
        basic("P2", "Left-Right Volleys", BasicShot(speed = 9, angle = 25, feed = 9, runMode = RunMode.TWO_LINE, spread = 5f)),
        basic("P3", "Smash", BasicShot(speed = 6, angle = 60, feed = 7)),
        basic("P4", "Deep Forehand Bandeja", BasicShot(speed = 8, angle = 55, feed = 6, aim = 7.5f)),
        basic("P5", "Left Side Glass", BasicShot(speed = 8, angle = 25, feed = 7, aim = -5f), BagPosition.PADEL_SERVICE_RIGHT),
        basic("P6", "Right Side Glass", BasicShot(speed = 8, angle = 25, feed = 7, aim = 5f), BagPosition.PADEL_SERVICE_LEFT)
    )
}

// Y1PB Basic drills mapped to Advanced speed levels, some with a faster feed; Neo's TEE is the kitchen line.
internal fun pickleballPresets(): List<Preset> {
    class Basic(val id: String, val name: String, val bag: BagPosition, val neoSpeed: Int, val angle: Int, val spin: Int,
        val feed: Int)
    val kitchen = BagPosition.PICKLEBALL_KITCHEN
    val baseline = BagPosition.PICKLEBALL_BASELINE
    val y1pb = y1.advanced.app.machine.MachineModel.Y1PB
    return listOf(
        Basic("PB1", "Baseline Drive", kitchen, 5, 35, 1, 6),
        Basic("PB2", "Serve Return", baseline, 7, 5, 0, 6),
        Basic("PB3", "Cross Dink", kitchen, 1, 50, 0, 8),
        Basic("PB4", "Drop Shot", baseline, 4, 40, 0, 6),
        Basic("PB5", "Overhead", baseline, 5, 60, 0, 6),
        Basic("PB6", "Drip Shot", baseline, 5, 30, 0, 7),
    ).map { basic ->
        val shot = BasicShot(speed = y1pb.tables.levelForNeo(basic.neoSpeed), angle = basic.angle, spin = basic.spin,
            feed = basic.feed)
        Preset(basic.id, basic.name, "Basic", listOf("Position" to basic.bag.label) + shot.details(),
            listOf(SessionVisit(shot.feed)), basic.bag, listOf(shot))
    }
}

private fun shotOf(shot: org.json.JSONObject) = BasicShot(shot.getInt("speed"), shot.getInt("launchAngle"),
    shot.getInt("spin"), shot.getInt("feed"),
    RunMode.entries.firstOrNull { it.name == shot.optString("runMode") } ?: RunMode.NORMAL,
    spread = if (shot.has("spread")) shot.getDouble("spread").toFloat() else null)

internal fun loadAdvancedPresets(context: Context, json: Json, asset: String): List<Preset> =
    context.assets.open(asset).bufferedReader().use { file ->
        json.decodeFromString<List<Drill>>(file.readText()).map { builtInPreset(it, "Advanced") }
    }

/** Basics from y1_presets.json and Advanced from y1_advanced_drills.json, which is in the app's own drill format. */
internal fun loadTennisPresets(context: Context, json: Json): List<Preset> =
    context.assets.open("y1_presets.json").bufferedReader().use { file ->
        val rows = JSONArray(file.readText())
        (0 until rows.length()).map {
            val r = rows.getJSONObject(it)
            val visits = mutableListOf<SessionVisit>()
            val shots = mutableListOf<BasicShot>()
            val placement = BagPosition.valueOf(r.getString("depth"))
            val details = buildList {
                add("Position" to placement.label)
                r.optJSONObject("singleShot")?.let { shot ->
                    val basic = shotOf(shot)
                    addAll(basic.details())
                    visits.add(SessionVisit(basic.feed))
                    shots.add(basic)
                    if (shot.has("runMode")) add("Pattern" to basic.runMode.label)
                }
            }
            Preset(r.getString("id"), r.getString("name"), r.getString("category"), details, visits, placement, shots)
        }
    } + loadAdvancedPresets(context, json, "y1_advanced_drills.json")

internal fun Preset.cardDrill(): Drill {
    drill?.let { return it }
    val tags = BuiltInTags.of(id)
    return Drill(name, id, bagPosition = placement, shot = shots.firstOrNull(), tags = tags)
}

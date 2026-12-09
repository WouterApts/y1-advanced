package y1.advanced.app.data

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
    listOf("Position" to drill.placement.label) + shotStats(drill.graph?.targets?.map { BasicShot(it.speed, it.angle, it.spin, it.feed) }
        ?: drill.shots),
    drill.shot?.let { listOf(SessionVisit(it.feed)) } ?: drill.steps.map { SessionVisit(it.feed, it.count) }, drill.placement,
    shots = listOfNotNull(drill.shot), drill = drill)

// A function, not a value, so it is never built before BagPosition.GLASS exists.
internal fun padelTestPreset() = BasicShot(speed = 11, angle = 25, spin = 0, feed = 3).let { shot ->
    Preset("P1", "Test shot", "Test", listOf("Position" to BagPosition.GLASS.label) + shot.details(),
        listOf(SessionVisit(shot.feed)), BagPosition.GLASS, listOf(shot))
}

private fun shotOf(shot: org.json.JSONObject) = BasicShot(shot.getInt("speed"), shot.getInt("launchAngle"),
    shot.getInt("spin"), shot.getInt("feed"),
    RunMode.entries.firstOrNull { it.name == shot.optString("runMode") } ?: RunMode.NORMAL,
    spread = if (shot.has("spread")) shot.getDouble("spread").toFloat() else null)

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
    } + context.assets.open("y1_advanced_drills.json").bufferedReader().use { file ->
        json.decodeFromString<List<Drill>>(file.readText()).map { builtInPreset(it, "Advanced") }
    }

internal fun Preset.cardDrill(): Drill {
    drill?.let { return it }
    val tags = BuiltInTags.of(id)
    return Drill(name, id, bagPosition = placement, shot = shots.firstOrNull(), tags = tags)
}

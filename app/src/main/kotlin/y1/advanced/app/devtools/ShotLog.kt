package y1.advanced.app.devtools

import y1.advanced.app.data.BagPosition
import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Sport
import y1.advanced.app.geometry.ShotGeometry
import y1.advanced.app.machine.MachineModel
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.Y1Program
import y1.advanced.app.machine.entry
import y1.advanced.app.machine.machine
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.serialization.json.*
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

private fun signed(value: Int) = when {
    value > 0 -> "+$value"
    value < 0 -> "−${-value}"
    else -> "0"
}

/** [elevation] is a raw elevation between Neo's levels, and [angle] is the level below it. */
internal data class PlanShot(val block: String, val speed: Int, val angle: Int, val spin: Int = 0, val aim: Int = 0,
    val elevation: Int? = null, val model: MachineModel = MachineModel.Y1) {
    val label get() = "Speed $speed · ${elevation?.let { "raw $it" } ?: "$angle°"} · Spin ${signed(spin)} · " +
        "Aim ${signed(aim)}°"
    fun program(feed: Int, count: Int) = recorderProgram(BasicShot(speed, angle, spin, feed, aim = aim.toFloat()), count, elevation, model)
}

// Below the angle where they clear the net, slow speeds skip every other angle. Neighbouring speeds skip different
// angles, so together they still cover every elevation.
private fun fewerAngles(speed: Int) = if (speed % 2 == 1) listOf(10, 20, 30, 40, 50, 60) else listOf(15, 25, 35, 45, 55, 60)

// Every angle from [everyFrom], and fewer below it.
private fun sweepAngles(speed: Int, everyFrom: Int) = (fewerAngles(speed) + (everyFrom..60 step 5)).distinct().sorted()

/** Keep this order. Logs refer to the index. */
internal enum class RecorderPlan(val title: String, val bag: BagPosition, sweep: List<Pair<Int, List<Int>>>,
    spin: List<Pair<Int, List<Int>>>, aim: List<Pair<Int, List<Int>>>, rightAim: List<Pair<Int, List<Int>>> = emptyList()) {
    Baseline("Baseline", BagPosition.BASELINE,
        sweep = listOf(5 to 45, 6 to 25, 7 to 20, 8 to 15, 9 to 15).map { (speed, from) -> speed to sweepAngles(speed, from) } +
            (10..12).map { it to ProgramLevels.angle.toList() },
        spin = emptyList(),
        aim = listOf(12 to listOf(15, 25, 35, 50), 11 to listOf(20, 30, 45), 10 to listOf(25, 35, 50),
            8 to listOf(40), 6 to listOf(50))),
    T("On the T", BagPosition.T,
        // The model puts speeds 1 and 2 into the net at every angle from the T.
        sweep = (1..2).map { it to fewerAngles(it) } +
            listOf(3 to 35, 4 to 25, 5 to 15, 6 to 10, 7 to 10).map { (speed, from) -> speed to sweepAngles(speed, from) },
        spin = emptyList(),
        aim = listOf(7 to listOf(25, 45), 6 to listOf(35))),
    Spin("Spin", BagPosition.BASELINE,
        sweep = emptyList(),
        spin = listOf(7 to listOf(40, 50, 60), 8 to listOf(30, 40, 55), 10 to listOf(25, 35, 50), 12 to listOf(20, 30, 45)),
        aim = emptyList()),
    RightAim("Right aim", BagPosition.BASELINE,
        sweep = emptyList(),
        spin = emptyList(),
        aim = emptyList(),
        rightAim = listOf(12 to ProgramLevels.angle.toList(), 10 to ProgramLevels.angle.toList())),
    PickleballBaseline("Baseline", BagPosition.PICKLEBALL_BASELINE,
        sweep = listOf(4 to 35, 5 to 25, 6 to 20, 7 to 15, 8 to 10).map { (speed, from) -> speed to sweepAngles(speed, from) } +
            (9..12).map { it to ProgramLevels.angle.toList() },
        spin = emptyList(),
        aim = listOf(10 to listOf(10, 20, 30), 9 to listOf(15, 25, 35, 50), 8 to listOf(20, 30, 45),
            7 to listOf(25, 40), 6 to listOf(45))),
    PickleballKitchen("Kitchen line", BagPosition.PICKLEBALL_KITCHEN,
        sweep = listOf(1 to 40, 2 to 30, 3 to 20, 4 to 15, 5 to 10).map { (speed, from) -> speed to sweepAngles(speed, from) },
        spin = emptyList(),
        aim = listOf(5 to listOf(20, 35), 4 to listOf(30))),
    PickleballSpin("Spin", BagPosition.PICKLEBALL_BASELINE,
        sweep = emptyList(),
        spin = listOf(6 to listOf(40, 50, 60), 8 to listOf(30, 40, 55), 10 to listOf(20, 30, 45), 11 to listOf(15, 25, 35)),
        aim = emptyList()),
    PickleballRightAim("Right aim", BagPosition.PICKLEBALL_BASELINE,
        sweep = emptyList(),
        spin = emptyList(),
        aim = emptyList(),
        rightAim = listOf(10 to ProgramLevels.angle.toList(), 8 to ProgramLevels.angle.toList()));

    val sport: Sport get() = bag.sport
    val shots: List<PlanShot> = buildList {
        val model = bag.sport.machine
        for ((speed, angles) in sweep) for (angle in angles) add(PlanShot("Sweep", speed, angle, model = model))
        for ((speed, angles) in spin) angles.forEachIndexed { i, angle ->
            for (level in if (i == 1) listOf(-2, -1, 1, 2) else listOf(-2, 2)) add(PlanShot("Spin", speed, angle, level, model = model))
        }
        for ((speed, angles) in aim) for (angle in angles) for (level in ProgramLevels.neoAim)
            if (level < 0) add(PlanShot("Aim", speed, angle, aim = level, model = model))
        for ((speed, angles) in rightAim) for (angle in angles) for (level in ProgramLevels.neoAim)
            if (level > 0) add(PlanShot("Aim", speed, angle, aim = level, model = model))
    }
    val speeds = shots.map { it.speed }.distinct().sorted()
    val label get() = when (this) {
        Spin, PickleballSpin -> "$title · ${bag.description}"
        else -> if (speeds == (speeds.first()..speeds.last()).toList()) "$title · Speed ${speeds.first()}–${speeds.last()}"
            else "$title · Speed ${speeds.joinToString(" & ")}"
    }

    companion object {
        // Increase when the plan changes.
        const val version = 9
        // Baseline's no-spin sweep has not changed since version 8, so the Spin test also reads those logs.
        const val sameSweepSince = 8
        fun forSport(sport: Sport): List<RecorderPlan> =
            if (sport == Sport.Pickleball) entries.filter { it.sport == Sport.Pickleball }
            else entries.filter { it.sport == Sport.Tennis }
    }
}

internal enum class Landing(val key: String) { Bounce("bounce"), Net("net"), Unseen("unseen") }

internal data class LoggedBall(val id: Int, val shot: Int, val landing: String, val x: Float?, val z: Float?)

internal data class RecorderSession(
    val file: File, val plan: RecorderPlan, val ballsPerShot: Int, val feed: Int,
    val balls: List<LoggedBall> = emptyList(), val position: Int = 0, val nextId: Int = 1
) {
    val bag get() = plan.bag
    fun ballsAt(shot: Int) = balls.count { it.shot == shot }

    /** [noSpin] holds the Baseline logs' landings by speed and angle. */
    fun noSpinNets(index: Int, noSpin: Map<Pair<Int, Int>, List<String>>): Pair<Int, Int>? {
        val shot = plan.shots.getOrNull(index)?.takeIf { it.spin != 0 } ?: return null
        val seen = noSpin[shot.speed to shot.angle].orEmpty().filter { it != Landing.Unseen.key }
        return if (seen.isEmpty()) null else seen.count { it == Landing.Net.key } to seen.size
    }

    fun nextNotNetted(index: Int, noSpin: Map<Pair<Int, Int>, List<String>>): Int = (index + 1..plan.shots.lastIndex)
        .firstOrNull { noSpinNets(it, noSpin)?.let { (net, seen) -> net == seen } != true } ?: plan.shots.lastIndex
}

/** Each record is written to disk before [append] returns. A copy of the file is kept in Downloads/Y1 Advanced. */
internal class JsonLines(context: Context, folder: String) {
    private val app = context.applicationContext
    val dir = File(app.filesDir, folder).apply { mkdirs() }
    private val mirrorQueue = Executors.newSingleThreadExecutor()

    fun newFile(prefix: String): File {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        var file = File(dir, "$prefix-$stamp.jsonl")
        var n = 2
        while (file.exists()) file = File(dir, "$prefix-$stamp-${n++}.jsonl")
        return file
    }

    fun append(file: File, record: JsonObject): Boolean = runCatching {
        // A line cut short by a crash must not swallow the next record.
        val needsBreak = file.length() > 0 && RandomAccessFile(file, "r").use { it.seek(file.length() - 1); it.read() != '\n'.code }
        FileOutputStream(file, true).use { out ->
            if (needsBreak) out.write('\n'.code)
            out.write((record.toString() + "\n").toByteArray())
            out.flush()
            out.fd.sync()
        }
        mirror(file)
    }.isSuccess

    fun export(file: File, target: Uri): Boolean = runCatching {
        app.contentResolver.openOutputStream(target, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
    }.isSuccess

    private fun mirror(file: File) = mirrorQueue.execute {
        runCatching {
            val resolver = app.contentResolver
            val marker = File(file.path + ".mirror")
            fun write(target: Uri) = resolver.openOutputStream(target, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            val known = marker.takeIf { it.exists() }?.readText()?.let(Uri::parse)
            if (known == null || runCatching { write(known) }.isFailure) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.Downloads.RELATIVE_PATH, DownloadsFolder)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@runCatching
                marker.writeText(uri.toString())
                write(uri)
            }
        }
    }

    companion object {
        const val DownloadsFolder = "Download/Y1 Advanced"
    }
}

/** The developer tools' logs: one JSON Lines file per session. */
internal class ShotLog(context: Context) {
    private val app = context.applicationContext
    private val lines = JsonLines(app, "shot-log")
    private val dir = lines.dir

    fun latest(sport: Sport = Sport.Tennis): RecorderSession? {
        val allowed = RecorderPlan.forSport(sport).toSet()
        return dir.listFiles { file -> file.name.endsWith(".jsonl") }
            ?.sortedByDescending { it.lastModified() }
            ?.firstNotNullOfOrNull { read(it)?.takeIf { s -> s.plan in allowed } }
    }

    fun create(plan: RecorderPlan, ballsPerShot: Int, feed: Int): RecorderSession {
        val bag = plan.bag
        val sport = bag.sport
        val prefix = if (sport == Sport.Pickleball) "y1pb-shots" else "y1-shots"
        val session = RecorderSession(lines.newFile(prefix), plan, ballsPerShot, feed)
        append(session, buildJsonObject {
            put("type", "session")
            put("format", 1)
            put("plan", RecorderPlan.version)
            put("test", plan.name)
            put("sport", sport.name)
            put("model", sport.machine.modelNumber)
            put("started", now())
            put("app", runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull())
            put("device", android.os.Build.MODEL)
            put("bag", bag.name)
            put("bagZ", round(ShotGeometry.bagZ(bag)))
            put("ballsPerShot", ballsPerShot)
            put("wheels", "advanced")
            put("feed", feed)
            put("coordinates", "metres; net at z = 0, receiving baseline at z = ${ShotGeometry.courtHalf(sport)}; " +
                "x is positive to the right seen from the receiving end (Neo's Right, negative aim is left)")
        })
        return session
    }

    fun append(session: RecorderSession, record: JsonObject): Boolean = lines.append(session.file, record)

    fun export(session: RecorderSession, target: Uri): Boolean = lines.export(session.file, target)

    private fun read(file: File): RecorderSession? {
        var session: RecorderSession? = null
        val balls = mutableListOf<LoggedBall>()
        var position = 0
        var nextId = 1
        var samePlan = true
        file.forEachLine { line ->
            val o = runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return@forEachLine
            fun int(key: String) = o[key]?.jsonPrimitive?.intOrNull
            fun float(key: String) = o[key]?.jsonPrimitive?.floatOrNull
            when (o["type"]?.jsonPrimitive?.contentOrNull) {
                "session" -> {
                    val plan = RecorderPlan.entries.firstOrNull { it.name == o["test"]?.jsonPrimitive?.contentOrNull }
                    samePlan = (int("plan") ?: 1) == RecorderPlan.version && plan != null
                    if (plan != null) session = RecorderSession(file, plan, int("ballsPerShot") ?: 2, int("feed") ?: 1)
                }
                "ball" -> {
                    val id = int("id") ?: return@forEachLine
                    balls += LoggedBall(id, int("shot") ?: 0, o["landing"]?.jsonPrimitive?.contentOrNull ?: "", float("x"), float("z"))
                    nextId = maxOf(nextId, id + 1)
                }
                "undo" -> int("id")?.let { id -> balls.removeAll { it.id == id } }
                "position" -> position = int("shot") ?: position
            }
        }
        // A log from an earlier plan stays as it is, and a new log starts.
        if (!samePlan) return null
        return session?.let { it.copy(balls = balls, position = position.coerceIn(it.plan.shots.indices), nextId = nextId) }
    }

    fun noSpinLandings(sport: Sport = Sport.Tennis): Map<Pair<Int, Int>, List<String>> {
        val baselineName = if (sport == Sport.Pickleball) RecorderPlan.PickleballBaseline.name else RecorderPlan.Baseline.name
        val found = mutableMapOf<Pair<Int, Int>, MutableList<String>>()
        dir.listFiles { file -> file.name.endsWith(".jsonl") }?.forEach { file ->
            val records = runCatching { file.readLines() }.getOrDefault(emptyList())
                .mapNotNull { line -> runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull() }
            fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.contentOrNull
            fun JsonObject.number(key: String) = this[key]?.jsonPrimitive?.intOrNull
            val header = records.firstOrNull { it.text("type") == "session" } ?: return@forEach
            if (header.number("plan") !in RecorderPlan.sameSweepSince..RecorderPlan.version ||
                header.text("test") != baselineName) return@forEach
            val undone = records.filter { it.text("type") == "undo" }.mapNotNull { it.number("id") }.toSet()
            for (ball in records) {
                if (ball.text("type") != "ball" || ball.number("id") in undone) continue
                if (ball.number("spin") != 0 || ball.number("aim") != 0) continue
                val speed = ball.number("speed") ?: continue
                val angle = ball.number("angle") ?: continue
                found.getOrPut(speed to angle) { mutableListOf() } += ball.text("landing").orEmpty()
            }
        }
        return found
    }

    companion object {
        fun now(): String = OffsetDateTime.now().toString()
        fun round(value: Float) = Math.round(value * 100) / 100.0
    }
}

/** Loops one shot until it changes. [elevation] replaces the raw elevation, to test values between Neo's levels. */
internal fun recorderProgram(shot: BasicShot, count: Int, elevation: Int? = null,
    model: MachineModel = MachineModel.Y1): Result<Y1Program> = runCatching {
    val tables = model.tables
    require(elevation == null || elevation in tables.elevationRange) { "Elevation outside Neo's range." }
    val entry = shot.entry(tables.pan(shot.aim), count.coerceIn(ProgramLevels.count), 0, model)
    Y1Program(listOf(if (elevation == null) entry else entry.copy(elevation = elevation)), model)
}

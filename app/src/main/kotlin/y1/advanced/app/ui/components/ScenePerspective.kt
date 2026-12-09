package y1.advanced.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import kotlin.math.sqrt

/** Court metres for the painted scenes: x across, y from the near end towards the far end, z up. */
internal class ScenePoint(val x: Float, val y: Float, val z: Float = 0f) {
    operator fun minus(o: ScenePoint) = ScenePoint(x - o.x, y - o.y, z - o.z)
    infix fun dot(o: ScenePoint) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: ScenePoint) = ScenePoint(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun unit() = sqrt(this dot this).let { ScenePoint(x / it, y / it, z / it) }
}

/** A pinhole camera at [eye] that looks at [target] and puts the centre of view at [anchor]. */
internal class SceneCamera(private val eye: ScenePoint, target: ScenePoint, private val focal: Float,
    private val anchor: Offset) {
    private val forward = (target - eye).unit()
    private val right = (forward cross ScenePoint(0f, 0f, 1f)).unit()
    private val up = right cross forward

    /** Null when [point] is behind the camera. */
    fun project(point: ScenePoint): Offset? {
        val d = point - eye
        val z = d dot forward
        if (z <= Near) return null
        return Offset(anchor.x + focal * (d dot right) / z, anchor.y - focal * (d dot up) / z)
    }

    /** Clipped where it passes behind the camera. Null when nothing is in front of it. */
    fun path(points: List<ScenePoint>): Path? {
        val view = points.map { (it - eye).let { d -> ScenePoint(d dot right, d dot up, d dot forward) } }
        val kept = ArrayList<ScenePoint>(view.size + 1)
        view.forEachIndexed { i, a ->
            val b = view[(i + 1) % view.size]
            if (a.z > Near) kept += a
            if ((a.z > Near) != (b.z > Near)) {
                val t = (Near - a.z) / (b.z - a.z)
                kept += ScenePoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, Near)
            }
        }
        if (kept.size < 3) return null
        return Path().apply {
            kept.forEachIndexed { i, p ->
                val x = anchor.x + focal * p.x / p.z
                val y = anchor.y - focal * p.y / p.z
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    private companion object {
        const val Near = .2f
    }
}

/** A rectangle on the ground. */
internal fun sceneRect(x0: Float, y0: Float, x1: Float, y1: Float) =
    listOf(ScenePoint(x0, y0), ScenePoint(x1, y0), ScenePoint(x1, y1), ScenePoint(x0, y1))

/** An upright panel from (x0, y0) to (x1, y1), [height] tall. */
internal fun sceneWall(x0: Float, y0: Float, x1: Float, y1: Float, height: Float) =
    listOf(ScenePoint(x0, y0), ScenePoint(x1, y1), ScenePoint(x1, y1, height), ScenePoint(x0, y0, height))

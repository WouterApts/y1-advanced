package y1.advanced.app.ui.components

import y1.advanced.app.data.Sport
import y1.advanced.app.ui.theme.AdvancedRed
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.unit.dp

/**
 * Icons that Material Icons lacks. The paths come from Material Symbols Rounded (Apache 2.0) unless a comment says
 * otherwise.
 */
object AdvancedIcons {
    /** Drawn for this app on the 24 dp grid. */
    val Padel: ImageVector by lazy {
        fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
            moveTo(cx - r, cy)
            arcToRelative(r, r, 0f, true, true, r * 2, 0f)
            arcToRelative(r, r, 0f, true, true, -r * 2, 0f)
            close()
        }
        val cx = 12.0f
        ImageVector.Builder("Padel", 24.dp, 24.dp, 24f, 24f)
            // The even-odd fill cuts out the face holes and the throat.
            .addGroup(rotate = -45f, pivotX = cx, pivotY = 12.0f, scaleX = 1.1f, scaleY = 1.1f,
                translationX = 0.5f, translationY = 0.5f)
            .path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(cx, 1.5f)
                curveTo(cx + 4.0f, 1.5f, cx + 6.3f, 4.1f, cx + 6.3f, 7.8f)
                curveTo(cx + 6.3f, 11.4f, cx + 4.4f, 13.8f, cx + 2.4f, 15.9f)
                curveTo(cx + 1.5f, 16.9f, cx + 1.0f, 17.7f, cx + 1.0f, 18.6f)
                lineTo(cx + 1.0f, 21.3f)
                lineTo(cx + 1.25f, 21.95f)
                quadTo(cx + 1.35f, 22.5f, cx + 0.75f, 22.5f)
                lineTo(cx - 0.75f, 22.5f)
                quadTo(cx - 1.35f, 22.5f, cx - 1.25f, 21.95f)
                lineTo(cx - 1.0f, 21.3f)
                lineTo(cx - 1.0f, 18.6f)
                curveTo(cx - 1.0f, 17.7f, cx - 1.5f, 16.9f, cx - 2.4f, 15.9f)
                curveTo(cx - 4.4f, 13.8f, cx - 6.3f, 11.4f, cx - 6.3f, 7.8f)
                curveTo(cx - 6.3f, 4.1f, cx - 4.0f, 1.5f, cx, 1.5f)
                close()
                // Throat.
                moveTo(cx, 14.15f)
                lineTo(cx + 1.15f, 14.15f)
                quadTo(cx + 1.75f, 14.15f, cx + 1.45f, 14.75f)
                lineTo(cx + 0.38f, 16.4f)
                quadTo(cx, 16.95f, cx - 0.38f, 16.4f)
                lineTo(cx - 1.45f, 14.75f)
                quadTo(cx - 1.75f, 14.15f, cx - 1.15f, 14.15f)
                close()
                // Face holes.
                val dx = 2.15f
                val dy = 2.1f
                val cy = 7.7f
                val holes = listOf(
                    -0.5f to -1.5f, 0.5f to -1.5f,
                    -1.5f to -0.5f, -0.5f to -0.5f, 0.5f to -0.5f, 1.5f to -0.5f,
                    -1.5f to 0.5f, -0.5f to 0.5f, 0.5f to 0.5f, 1.5f to 0.5f,
                    -0.5f to 1.5f, 0.5f to 1.5f
                )
                for ((col, row) in holes) circle(cx + col * dx, cy + row * dy, 0.65f)
            }
            .clearGroup()
            // Ball.
            .path(fill = SolidColor(Color.Black)) { circle(19.4f, 4.6f, 2.4f) }
            .build()
    }

    /** Drawn for this app. */
    fun y1Mark(numeral: Color): ImageVector = ImageVector.Builder("Y1Mark", 48.dp, 33.dp, 88f, 60f)
        .path(fill = SolidColor(AdvancedRed)) {
            // Left arm of the Y.
            moveTo(.25f, 0f); lineTo(3.25f, 0f); lineTo(23.75f, 15f); lineTo(17.75f, 30f); close()
            // Main bar of the Y.
            moveTo(10.25f, 60f); lineTo(34.25f, 0f); lineTo(46.25f, 0f); lineTo(46.25f, 60f); close()
        }
        .path(fill = SolidColor(numeral)) {
            moveTo(51.75f, 0f); lineTo(63.75f, 0f); lineTo(87.75f, 60f); lineTo(51.75f, 60f); close()
        }
        .build()

    val Trash: ImageVector by lazy {
        symbol("Trash", "M280-120q-33 0-56.5-23.5T200-200v-520q-17 0-28.5-11.5T160-760q0-17 11.5-28.5T200-800h160" +
            "q0-17 11.5-28.5T400-840h160q17 0 28.5 11.5T600-800h160q17 0 28.5 11.5T800-760q0 17-11.5 28.5T760-720v520" +
            "q0 33-23.5 56.5T680-120H280Zm400-600H280v520h400v-520ZM400-280q17 0 28.5-11.5T440-320v-280" +
            "q0-17-11.5-28.5T400-640q-17 0-28.5 11.5T360-600v280q0 17 11.5 28.5T400-280Zm160 0q17 0 28.5-11.5" +
            "T600-320v-280q0-17-11.5-28.5T560-640q-17 0-28.5 11.5T520-600v280q0 17 11.5 28.5T560-280ZM280-720v520-520Z")
    }

    /** Drawn for this app. The gaps on each side of the slash are cut out, so the icon tints as one colour. */
    val NoBall: ImageVector by lazy {
        ImageVector.Builder("NoBall", 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(
                // The disc above the slash, the disc below it, then the slash with round ends.
                "M7.429,4.247A9,9 0 0,1 19.753,16.571Z" +
                "M16.571,19.753A9,9 0 0,1 4.247,7.429Z" +
                "M4.107,2.693L21.307,19.893A1,1 0 0,1 19.893,21.307L2.693,4.107A1,1 0 0,1 4.107,2.693Z"),
                fill = SolidColor(Color.Black))
            .build()
    }

    // Material Symbols use a 960 unit grid whose y axis runs from -960 to 0.
    private fun symbol(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 960f, 960f)
        .addGroup(translationY = 960f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .clearGroup()
        .build()
}

internal val Sport.icon get() = if (this == Sport.Padel) AdvancedIcons.Padel else Icons.Rounded.SportsTennis

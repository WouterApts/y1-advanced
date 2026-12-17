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
import androidx.compose.ui.graphics.StrokeCap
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
    /** The near half of the court, as shown on a drill card. */
    val Court: ImageVector by lazy {
        ImageVector.Builder("Court", 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(
                "M6,2.5H18Q21,2.5 21,5.5V18.5Q21,21.5 18,21.5H6Q3,21.5 3,18.5V5.5Q3,2.5 6,2.5Z"),
                stroke = SolidColor(Color.Black), strokeLineWidth = 2f)
            .addPath(addPathNodes("M6.5,2.5V21.5M17.5,2.5V21.5M6.5,12.5H17.5M12,2.5V12.5M12,20V21.5"),
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round)
            .build()
    }

    val Tennis: ImageVector by lazy {
        val s = 0.0394f
        val tx = 11.4f
        val ty = 12.4f
        ImageVector.Builder("Tennis", 24.dp, 24.dp, 24f, 24f)
            .addGroup(rotate = 135f, pivotX = 200f, pivotY = 2f, scaleX = s, scaleY = s,
                translationX = tx - 200f, translationY = ty - 2f)
            .addPath(addPathNodes(
                "M-163 2C-163-95-67-174 44-174C114-174 150-160 198-122C254-78 313-27 363-27" +
                "C372-27 373-32 384-32H514C528-32 531-37 544-37Q563-37 563-18V22Q563 41 544 41" +
                "C531 41 528 36 514 36H384C373 36 372 31 363 31C313 31 254 82 198 126" +
                "C150 164 114 178 44 178C-67 178-163 99-163 2Z" +
                "M260-26Q260-39 272-32Q298-16 329-5Q341 2 329 9Q298 20 272 36Q260 43 260 30Z" +
                "M5-128Q5-141 18-141H34Q43-141 43-132V-114Q43-105 34-105H14Q5-105 5-114Z" +
                "M57-132Q57-141 66-141H82Q95-141 95-128V-114Q95-105 86-105H66Q57-105 57-114Z" +
                "M-47-114Q-47-122-38-126L-22-132Q-9-136-9-125V-114Q-9-105-18-105H-38Q-47-105-47-114Z" +
                "M109-125Q109-136 122-132L138-126Q147-122 147-114Q147-105 138-105H118Q109-105 109-114Z" +
                "M-109-70Q-94-91-79-91H-72Q-63-91-63-82V-64Q-63-55-72-55H-101Q-119-55-109-70Z" +
                "M161-82Q161-91 170-91H177Q192-91 207-70Q217-55 199-55H170Q161-55 161-64Z" +
                "M-130-20Q-127-41-111-41H-72Q-63-41-63-32V-14Q-63-5-72-5H-120Q-132-5-130-20Z" +
                "M161-32Q161-41 170-41H209Q225-41 228-20Q230-5 218-5H170Q161-5 161-14Z" +
                "M-38 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M14 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M66 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M118 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M-38 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M14 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M66 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M118 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M-38 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M14 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M66 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M118 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M-38 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M14 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M66 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M118 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z" +
                "M5 132Q5 145 18 145H34Q43 145 43 136V118Q43 109 34 109H14Q5 109 5 118Z" +
                "M57 136Q57 145 66 145H82Q95 145 95 132V118Q95 109 86 109H66Q57 109 57 118Z" +
                "M-47 118Q-47 126-38 130L-22 136Q-9 140-9 129V118Q-9 109-18 109H-38Q-47 109-47 118Z" +
                "M109 129Q109 140 122 136L138 130Q147 126 147 118Q147 109 138 109H118Q109 109 109 118Z" +
                "M-109 74Q-94 95-79 95H-72Q-63 95-63 86V68Q-63 59-72 59H-101Q-119 59-109 74Z" +
                "M161 86Q161 95 170 95H177Q192 95 207 74Q217 59 199 59H170Q161 59 161 68Z" +
                "M-130 24Q-127 45-111 45H-72Q-63 45-63 36V18Q-63 9-72 9H-120Q-132 9-130 24Z" +
                "M161 36Q161 45 170 45H209Q225 45 228 24Q230 9 218 9H170Q161 9 161 18Z"),
                fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd)
            .clearGroup()
            .path(fill = SolidColor(Color.Black)) { circle(19.4f, 19.4f, 2.4f) }
            .build()
    }

    val Pickleball: ImageVector by lazy {
        val cx = 12.0f
        val w = 5.7f
        ImageVector.Builder("Pickleball", 24.dp, 24.dp, 24f, 24f)
            .addGroup(rotate = -45f, pivotX = cx, pivotY = 12.0f, scaleX = 1.06f, scaleY = 1.06f,
                translationX = 0.5f, translationY = 0.5f)
            .path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(cx - 2.7f, 1.6f)
                lineTo(cx + 2.7f, 1.6f)
                curveTo(cx + 4.55f, 1.6f, cx + w, 2.95f, cx + w, 4.7f)
                lineTo(cx + w, 10.6f)
                curveTo(cx + w, 12.6f, cx + 4.35f, 14.0f, cx + 2.65f, 15.5f)
                curveTo(cx + 1.58f, 16.5f, cx + 1.05f, 17.2f, cx + 1.05f, 18.1f)
                lineTo(cx + 1.05f, 21.35f)
                lineTo(cx + 1.32f, 21.95f)
                quadTo(cx + 1.42f, 22.5f, cx + 0.82f, 22.5f)
                lineTo(cx - 0.82f, 22.5f)
                quadTo(cx - 1.42f, 22.5f, cx - 1.32f, 21.95f)
                lineTo(cx - 1.05f, 21.35f)
                lineTo(cx - 1.05f, 18.1f)
                curveTo(cx - 1.05f, 17.2f, cx - 1.58f, 16.5f, cx - 2.65f, 15.5f)
                curveTo(cx - 4.35f, 14.0f, cx - w, 12.6f, cx - w, 10.6f)
                lineTo(cx - w, 4.7f)
                curveTo(cx - w, 2.95f, cx - 4.55f, 1.6f, cx - 2.7f, 1.6f)
                close()
                moveTo(cx - 2.15f, 13.7f)
                lineTo(cx + 2.15f, 13.7f)
                quadTo(cx + 2.75f, 13.7f, cx + 2.3f, 14.2f)
                lineTo(cx + 0.44f, 16.45f)
                quadTo(cx, 16.95f, cx - 0.44f, 16.45f)
                lineTo(cx - 2.3f, 14.2f)
                quadTo(cx - 2.75f, 13.7f, cx - 2.15f, 13.7f)
                close()
            }
            .clearGroup()
            .path(fill = SolidColor(Color.Black)) { circle(19.4f, 4.6f, 2.4f) }
            .build()
    }

    /** Drawn for this app on the 24 dp grid. */
    val Padel: ImageVector by lazy {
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

    /** A blank note with a folded corner, drawn for this app. */
    val Note: ImageVector by lazy {
        ImageVector.Builder("Note", 24.dp, 24.dp, 24f, 24f)
            .addPath(addPathNodes(
                "M6.5,3H17.5Q21,3 21,6.5V14Q21,15 20.25,15.75L15.75,20.25Q15,21 14,21H6.5" +
                "Q3,21 3,17.5V6.5Q3,3 6.5,3ZM14,21V16.5Q14,14 16.5,14H21"),
                stroke = SolidColor(Color.Black), strokeLineWidth = 2f)
            .build()
    }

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

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, true, r * 2, 0f)
        arcToRelative(r, r, 0f, true, true, -r * 2, 0f)
        close()
    }

    // Material Symbols use a 960 unit grid whose y axis runs from -960 to 0.
    private fun symbol(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 960f, 960f)
        .addGroup(translationY = 960f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .clearGroup()
        .build()
}

internal val Sport.icon get() = when (this) {
    Sport.Tennis -> AdvancedIcons.Tennis
    Sport.Padel -> AdvancedIcons.Padel
    Sport.Pickleball -> AdvancedIcons.Pickleball
}

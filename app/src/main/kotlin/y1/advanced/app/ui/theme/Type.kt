package y1.advanced.app.ui.theme

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.*

private val Base = Typography()

val AdvancedTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Black, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1.2).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 28.sp, letterSpacing = (-.2).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = .1.sp),
    bodyLarge = Base.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = Base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = .1.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = .2.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = .3.sp))

internal val SelectedBadgeStyle = AdvancedTypography.labelSmall.copy(fontStyle = FontStyle.Italic)

internal val TagChipStyle = AdvancedTypography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp,
    fontWeight = FontWeight.Medium, letterSpacing = .1.sp)

internal val BrandTitleStyle = AdvancedTypography.titleLarge.copy(fontWeight = FontWeight.Black, lineHeight = 22.sp,
    letterSpacing = (-.5).sp)

internal val SportBadgeStyle = AdvancedTypography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
    fontStyle = FontStyle.Italic, lineHeight = 20.sp, letterSpacing = .4.sp)

internal val PageTitleStyles = listOf(1f, .9f, .8f).map { scale ->
    val title = AdvancedTypography.headlineSmall
    title.copy(fontSize = title.fontSize * scale, lineHeight = title.lineHeight * scale)
}

/** A custom bag position's name above its parameters, small enough for both lines in a drill card's bag view. */
internal val BagNameStyle = AdvancedTypography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp,
    lineHeight = 16.sp, letterSpacing = 0.sp)

internal val BookmarkLabelStyle = AdvancedTypography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp)

internal val DrillNameStyles = listOf(1f, .95f, .9f, .85f, .8f).map { scale ->
    val title = AdvancedTypography.titleLarge
    title.copy(fontSize = title.fontSize * scale, lineHeight = title.lineHeight * scale)
}

internal val SelectionNameStyles = (26 downTo 16).map { size ->
    AdvancedTypography.titleLarge.copy(fontSize = size.sp, lineHeight = (size * 1.12f).sp)
}

object NumberStyle {
    val Badge = AdvancedTypography.labelSmall.copy(fontFeatureSettings = "tnum")
    val Chance = AdvancedTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val TagCount = Badge.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val Small = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum")
    val Medium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp, fontFeatureSettings = "tnum")
    val Total = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, fontFeatureSettings = "tnum")
    val Pill = Small.copy(fontWeight = FontWeight.ExtraBold)
    val PillLarge = Medium.copy(fontWeight = FontWeight.ExtraBold)
    val Large = TextStyle(fontWeight = FontWeight.Black, fontSize = 30.sp, lineHeight = 34.sp, fontFeatureSettings = "tnum")
    val LargeLong = Large.copy(fontSize = 24.sp, lineHeight = 28.sp)
    val Hero = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-.8).sp,
        fontFeatureSettings = "tnum")
    val Giant = TextStyle(fontWeight = FontWeight.Black, fontSize = 60.sp, lineHeight = 66.sp, letterSpacing = (-1.2).sp,
        fontFeatureSettings = "tnum")
    val BatteryDigits = SpanStyle(letterSpacing = (-.045).em)
    val BatteryPercent = SpanStyle(fontSize = .58.em, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
    val Suffix = SpanStyle(fontSize = .72.em, fontWeight = FontWeight.SemiBold)
    val Minus = SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = .7f))
    val Point = SpanStyle(fontSize = .7.em)
}

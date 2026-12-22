// The old logo on Home and the welcome screen, from AdvancedIcons in app/.../ui/components/AdvancedIcons.kt.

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

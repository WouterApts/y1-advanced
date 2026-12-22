# Unused

Code the app no longer uses, kept so it can be brought back. Nothing in this folder is compiled.

## drill-card-styles

The two drill card styles that lost to the side view card:

- **Court chart**: a top-down chart of the target half beside the drill's name, bag and tags. Home used the same
  layout for the selected drill.
- **Bag badge**: the drill's name with a small badge naming the bag position.

In debug builds the D key used to step through the three styles.

- `DrillChart.kt` is the court chart, moved here unchanged from `app/.../ui/drill/`.
- `ChartAndBadgeCards.kt` holds the pieces that were cut out of other files, each under a heading naming the file it
  came from, with comments showing where it plugged in. It also records how the side view cards used to behave in a
  training, before they took on the chart style's behaviour.

## home-up-next

The Home selection that replaced the SELECTED line for a short while: "Up next" or "In progress" with "Drill n of m"
for a training, the training or drill name with the bag line and a chevron, and one grey detail line ("Dynamic · 4
targets", "Sequence · 6 steps", or a quick shot's mode, speed and feed). The SELECTED line with the target trail,
settings and tags came back in its place.

- `SelectionSummary.kt` and `SelectionSummary.swift` are the Android and iOS files as they were, unchanged.
- The detail line came from `Selection.homeDetail`, which was removed from `Selection.kt` and `Selection.swift`:

```kotlin
internal val homeDetail: String get() = when {
    training?.size == 0 -> "No drills yet"
    training != null -> name
    randomized -> "Dynamic · ${targets.size} " + if (targets.size == 1) "target" else "targets"
    targets.isNotEmpty() -> "Sequence · ${targets.size} " + if (targets.size == 1) "step" else "steps"
    else -> (drill?.shot ?: preset?.shots?.singleOrNull())?.let {
        "${it.runMode.label} · Speed ${it.speed} · Feed ${it.feed}"
    } ?: kind
}
```

## legacy-logo

The first logo, replaced on 2026-12-22: a red Y in two pieces, with a small left arm and a wide rising bar, beside a
black 1.

- `android/` holds the four launcher icon drawables. To bring the logo back, copy them over the ones in
  `app/src/main/res/drawable/`.
- `Y1Mark.kt` and `Y1Mark.swift` are the logo in the Home header and on the welcome screen.
- `ios/` holds the app icon and the About icons. `iOS/tools/build_assets.py` drew them from these shapes:

```python
ICON_SHAPES = [
    ("#CC3045", [(27, 36), (28.8, 36), (41.1, 45), (37.5, 54)]),
    ("#CC3045", [(33, 72), (47.4, 36), (54.6, 36), (54.6, 72)]),
    ("#111111", [(57.9, 36), (65.1, 36), (79.5, 72), (57.9, 72)]),
]
```

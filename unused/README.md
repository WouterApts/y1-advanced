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

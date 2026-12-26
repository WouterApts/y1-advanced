# Contributing to Y1 Advanced

Thanks for helping. This file covers what you need to know before you open a pull request: how the code is organised and which file holds what, the design rules the app keeps to, how to add a sport or a machine, and how to test.

If you plan something large, such as a new sport, open an issue first so we can agree on the approach before you write much code.

## Safety

This app drives a machine that fires balls. Before you send any new kind of write to a real machine, read the safety section of [PROTOCOL.md](PROTOCOL.md). 
In short: try it on the virtual machine first, then on the real one with low speeds. We will not merge a pull request that sends unverified values to a machine.

## How the code is organised

- Kotlin, Jetpack Compose and Material 3, in one activity ([MainActivity.kt](app/src/main/kotlin/y1/advanced/app/MainActivity.kt)). [AdvancedApp.kt](app/src/main/kotlin/y1/advanced/app/navigation/AdvancedApp.kt) hosts the Navigation Compose graph, with typed routes in [AdvancedNavigation.kt](app/src/main/kotlin/y1/advanced/app/navigation/AdvancedNavigation.kt).
- The code is in `app/src/main/kotlin/y1/advanced/app`, in one package per area:

  | Package | What it holds |
  |---|---|
  | `navigation` | The app's root, the navigation graph and routes, and the prompts any screen can raise |
  | `data` | Drills, sports, built-ins, trainings, history records and tags, and `AdvancedStore`, which saves them |
  | `machine` | The Y1: Bluetooth connection, the drill packet, playback commands and status reports |
  | `geometry` | Court measurements and the flight model |
  | `ui.theme` | Colours, type, shapes and `AdvancedTheme` |
  | `ui.components` | Pieces many screens use: buttons, page titles, icons, menus, tags and the name dialogs |
  | `ui.drill` | Drill views several screens share: cards, previews, the 3D court, bag placement, step controls and the selection summary |
  | `ui.home`, `ui.library`, `ui.editor`, `ui.training`, `ui.session`, `ui.history`, `ui.settings`, `ui.calibration` | One screen or a group of related screens each, with their state and view models |
  | `ui.machine` | The machine popups and the danger warning |
  | `devtools` | Tools in debug builds: the shot recorder, the feed timing test and the design shortcuts |

  Unit tests are in `app/src/test/kotlin`, in the package of the code they test.
- Each screen has its own file. The table under [Where things are](#where-things-are) says which file holds what. Keep it up to date when you add or move a file.
- Saved drills, collections, trainings, history and settings are stored as JSON in SharedPreferences by `AdvancedStore` ([AdvancedStore.kt](app/src/main/kotlin/y1/advanced/app/data/AdvancedStore.kt)). They are read by class and enum names, so do not rename a serialised class, field or enum value without a migration. [proguard-rules.pro](app/proguard-rules.pro) keeps `@Serializable` classes, enums and `java.io.Serializable` classes intact while letting R8 optimise the rest.
- Each sport keeps its own drills, collections, trainings, history and built-ins. Tennis uses the plain preference keys, other sports a prefix (`Sport.key`).
- The app is portrait only, and Home never scrolls: when the selection needs more room, the machine picture shrinks.
- Give every screen a `@Preview` with sample data, wrapped in `AdvancedTheme { Surface(color = MaterialTheme.colorScheme.background) { … } }`.

### Adding a screen

1. Create the screen in its own file, in the `ui` package for its area, starting with `PageTitle`.
2. Add a serialisable route in AdvancedNavigation.kt and register it in the NavHost in AdvancedApp.kt.
3. Add a preview, and a row in the [Where things are](#where-things-are) table.

## Design rules

The app is used on court, often with sweaty hands and a quick glance between shots. Actions that matter during a session must be large and easy to hit: the danger warning, connecting to the machine, the Out of balls alert, and Play and Pause.

### No explanatory text

Phone screens are small. Do not add captions or sentences that explain a control or describe the screen, such as "Ring marks the playing step". If a control is unclear without a sentence, fix the design: an icon, a short label on the control, a visual state (ring, fill, colour), or a better position.

Visible text is fine for names, values and units, short labels on buttons, fields and sections, errors that block an action, safety warnings, status reported by the machine, and one short line in an empty state. Put explanations for screen readers in `contentDescription` or `stateDescription`.

### Do not put everything in cards

Use a rounded, bordered card only for a distinct object you tap or that stands on its own, such as Home's four tiles, drill cards and training cards. Group other controls with spacing, dividers, section headings, type weight or a change of background tone. Never wrap a single control in a card, and never put a card inside a card.

### Theme

Colours, type and shapes live in `ui.theme`: [Color.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Color.kt), [Type.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Type.kt) and [Theme.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Theme.kt). Shared buttons and titles are in `ui.components`. Screen files should not contain hex colours, `fontSize`, `fontWeight` or new `RoundedCornerShape` values. If a screen needs something the theme lacks, add it to the theme, with a colour for both the light and the dark scheme. Material 3 fills any colour role you leave out with its default purple.

- Red (`primary`) is for the screen's main action and Start buttons only. Court green (`secondary`) is for creating things and quiet accents. Blue (`colorScheme.bluetooth`) is for Bluetooth only. Secondary text is `onSurfaceVariant`, lines and borders `outlineVariant`.
- For text, use the `MaterialTheme.typography` roles: `headlineSmall` for page titles, `titleLarge` for section headings and card names, `titleMedium` for control labels, `bodySmall` for details under a name, `labelLarge` for buttons. Numbers that change in place use `NumberStyle`, which has tabular figures so a running timer does not shift.
- For corners, use `MaterialTheme.shapes`: `extraSmall` (8 dp) for chips and badges, `small` (12 dp) for small buttons, `medium` (16 dp) for buttons and list items, `large` (22 dp) for tiles and cards, `extraLarge` (28 dp) for popups and sheets.

### Buttons

A button's fill shows how much it matters. Use the lightest treatment that still reads as a button, and build filled buttons on `ColouredButton` or `GreyButton` rather than a bare Material `Button`.

| Component | Use |
|---|---|
| `PrimaryButton` (red) | The action that moves the user on, and Start. One per screen. |
| `CreateButton` (green) | Making something new, such as Create drill |
| `SecondaryButton` (grey) | An action next to a red one, such as Edit next to Start |
| `MenuValueButton` (grey) | A setting with a menu that shows its value |
| Icon button, no fill | Back, ⋮ and other small or occasional actions |
| Text button | Dialog actions |

A title bar holds the back arrow and at most two actions; put more in a ⋮ menu. A bottom bar holds one red button, at most one grey button and at most two icon buttons. Every gesture, such as a swipe or a long press, needs a visible alternative.

### Labels

- Buttons use sentence case ("Start training", "Save drill"). Page, tile and section titles keep title case ("My Drills", "Quick Shot").
- "Angle" is always the vertical launch angle. "Aim" is left and right.
- Delete uses `AdvancedIcons.Trash` and copy uses `Icons.Rounded.ContentCopy`. Add icons that Material Icons lacks to [AdvancedIcons.kt](app/src/main/kotlin/y1/advanced/app/ui/components/AdvancedIcons.kt), with the path from Material Symbols Rounded.

### Keeping it smooth

- A short row of pills inside a card or list item is a plain `Row` with `horizontalScroll` (`ScrollingRow`), not a `LazyRow`.
- Avoid `BoxWithConstraints` in list items. When only a drawing needs the width, read `size` inside the `Canvas`.
- A drawing that changes every frame gets its own `graphicsLayer()`.
- Record a `GraphicsLayer` inside `drawWithCache`, not in `onDrawBehind`.
- Judge smoothness on the release build. The debug build is much slower.

## Code style

- Let names and code explain what the code does. Add a comment only for what the code cannot show: a machine or Android quirk, a unit or sign convention, a limit set by saved data, or why a non-obvious choice was made. Keep it to one or two plain lines.
- Keep the metre-based court and flight geometry in [ShotGeometry.kt](app/src/main/kotlin/y1/advanced/app/geometry/ShotGeometry.kt). Send every shot setting or bag change through `ShotGeometry.follow` or `Drill.withBag`, so the target number follows the estimated bounce.
- Show the user a short, plain message when something fails. Technical detail, such as a GATT status, goes to logcat.

## Adding a sport

Tennis, padel and pickleball show what a sport needs. Search the code for `Sport.Pickleball` or `Sport.Padel` to find every place that branches on the sport; most of the work is in Sport.kt, Courts.kt, ShotGeometry.kt, MachineModel.kt, FlightCourt.kt, BagPlacement.kt and Color.kt.

1. Add an entry to `Sport` in Sport.kt with its own preference prefix and first built-in, and its `bagPositions`.
2. Add the sport's `BagPosition` entries. Each belongs to one sport, and its depth is measured to where the bag's back stands.
3. Add the court's measurements next to `PickleballCourt` in Courts.kt, following the sport's official rules, and its target rows (`CourtPosition.bounds` in ShotGeometry.kt).
4. Draw the court everywhere the app shows one: the 2D editor court (`TargetCourt` in Editor.kt), the 3D view (FlightCourt.kt), Home's court (HomeCourt.kt), the drill card's mini court (LandingCourt.kt), the bag side view (BagPlacement.kt) and the training cover (TrainingCover.kt). Add the sport's colours to Color.kt (`shotCourt`, `homeCourt`, `coverScene`).
5. Give the sport built-in drills in Preset.kt and its Advanced drills asset JSON.
6. Fit the flight model to the new ball. Tennis and padel use `Measured`, fitted to tennis-ball recordings; pickleball uses `EstimatedPickleball` until real Y1PB recordings are logged with the shot recorder and fitted with `y1-simulator/fit_shots.py --sport pickleball`.

## Adding a machine

The app is written for the Nisplay Y1. A machine that speaks a different protocol needs its own connection, packet and status code alongside [Y1Connection.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Connection.kt), [Y1Program.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Program.kt) and [Y1Control.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Control.kt), in the `machine` package. Before writing any of it:

1. Record what the machine's own app sends, with the relay in [y1-simulator/](y1-simulator/README.md). It refuses writes by default.
2. Write down what you find in the style of [PROTOCOL.md](PROTOCOL.md): what is known, and what is still unknown.
3. Extend the virtual machine in `y1-simulator/` so the app can be developed without the real one.
4. Only then send writes to the real machine, following the safety rules.

## Fitting the flight model

The 3D preview's flight model (`Measured` in ShotGeometry.kt) is fitted to shots recorded on court with the shot recorder (Settings › Developer › Shot recorder, in debug builds). The logs are in `captures/shot-recorder`. Refit with `y1-simulator/fit_shots.py` rather than tuning the constants by hand, and bump `ShotGeometry.modelVersion` when you change them. [y1-simulator/README.md](y1-simulator/README.md#fit-the-flight-model-to-recorded-shots) has the steps.

## Testing

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

- Run the unit tests after changing drills, steps, the store, the packet encoding or the session clock. Add a test for a bug you fix.
- `BuiltInDrillsTest` checks that the built-in drills' target numbers still match the flight model.
- To check a UI change, run it on an emulator or a phone and look at it in the light theme. The dark theme must still build and look reasonable.
- To try a connected machine without one, run the virtual Y1 (`uv run --python 3.12 y1-simulator/y1_idle.py --fixture 01`), tap Connect machine and choose NESP-5101.

## Pull requests

- Keep a pull request to a small amount of changes, and describe what changed and how you checked it. Add a screenshot for a visible change.
- Make sure the build and the unit tests pass.
- By contributing you agree that your contribution is licensed under the GPL-3.0, like the rest of the app.

## Where things are

| Change | File |
|---|---|
| Navigation graph and typed routes | [AdvancedApp.kt](app/src/main/kotlin/y1/advanced/app/navigation/AdvancedApp.kt) and [AdvancedNavigation.kt](app/src/main/kotlin/y1/advanced/app/navigation/AdvancedNavigation.kt) |
| Connection, calibration and training prompts | [AppDialogs.kt](app/src/main/kotlin/y1/advanced/app/navigation/AppDialogs.kt) |
| Colours, including each sport's court colours | [Color.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Color.kt) |
| Typography | [Type.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Type.kt) |
| Light and dark schemes, shapes and `AdvancedTheme` | [Theme.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Theme.kt) |
| Eased gradients | [Gradients.kt](app/src/main/kotlin/y1/advanced/app/ui/theme/Gradients.kt) |
| Shared buttons | [Buttons.kt](app/src/main/kotlin/y1/advanced/app/ui/components/Buttons.kt) |
| Page titles and captions | [PageTitle.kt](app/src/main/kotlin/y1/advanced/app/ui/components/PageTitle.kt) |
| Icons the Material set lacks, such as the striped bin for delete | [AdvancedIcons.kt](app/src/main/kotlin/y1/advanced/app/ui/components/AdvancedIcons.kt) |
| The small menu of actions on drill cards and trainings | [ActionMenu.kt](app/src/main/kotlin/y1/advanced/app/ui/components/ActionMenu.kt) |
| Tags: the tag sheet, chips, pills and the edit dialog | [Tags.kt](app/src/main/kotlin/y1/advanced/app/ui/components/Tags.kt) |
| Name and save dialogs for drills and trainings | [NameDialogs.kt](app/src/main/kotlin/y1/advanced/app/ui/components/NameDialogs.kt) |
| Drill notes field, reader dialog and scrollbar | [DrillNote.kt](app/src/main/kotlin/y1/advanced/app/ui/components/DrillNote.kt) |
| Feed level / seconds display preference | [FeedDisplay.kt](app/src/main/kotlin/y1/advanced/app/ui/components/FeedDisplay.kt) |
| Shared press motion, overlays and 3D scene perspective helpers | [Motion.kt](app/src/main/kotlin/y1/advanced/app/ui/components/Motion.kt), [Overlays.kt](app/src/main/kotlin/y1/advanced/app/ui/components/Overlays.kt) and [ScenePerspective.kt](app/src/main/kotlin/y1/advanced/app/ui/components/ScenePerspective.kt) |
| Machine popups and danger warning | [MachinePanels.kt](app/src/main/kotlin/y1/advanced/app/ui/machine/MachinePanels.kt) and [Dialogs.kt](app/src/main/kotlin/y1/advanced/app/ui/machine/Dialogs.kt) |
| First-use highlights | [FeatureTip.kt](app/src/main/kotlin/y1/advanced/app/ui/components/FeatureTip.kt) |
| Welcome flow and sport switcher dialog | [Welcome.kt](app/src/main/kotlin/y1/advanced/app/ui/home/Welcome.kt) |
| Home layout, machine and library tiles | [Home.kt](app/src/main/kotlin/y1/advanced/app/ui/home/Home.kt) |
| Home's court scene behind the machine and the frosted connection pill | [HomeCourt.kt](app/src/main/kotlin/y1/advanced/app/ui/home/HomeCourt.kt) |
| Court under the Training and My Drills tiles' drawings | [TileArt.kt](app/src/main/kotlin/y1/advanced/app/ui/home/TileArt.kt) |
| Summary of the selected drill or training | [SelectionSummary.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/SelectionSummary.kt) and [Selection.kt](app/src/main/kotlin/y1/advanced/app/data/Selection.kt) |
| Drill cards on My Drills and in trainings | [DrillCard.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/DrillCard.kt) |
| Mini landing court for drill cards and Home | [LandingCourt.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/LandingCourt.kt) |
| Drill preview button, shot order and repeats | [DrillPreview.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/DrillPreview.kt) |
| 3D shot preview and bag placement gestures | [FlightCourt.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/FlightCourt.kt) |
| Bag placement diagrams and custom positions | [BagPlacement.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/BagPlacement.kt) |
| Step popup, level sliders and control ranges | [StepControls.kt](app/src/main/kotlin/y1/advanced/app/ui/drill/StepControls.kt) and [ProgramLevels.kt](app/src/main/kotlin/y1/advanced/app/machine/ProgramLevels.kt) |
| Collection menu, drill picker and collection editor | [DrillCollections.kt](app/src/main/kotlin/y1/advanced/app/ui/library/DrillCollections.kt) |
| Built-in drill page and My Drills | [Library.kt](app/src/main/kotlin/y1/advanced/app/ui/library/Library.kt) |
| Numbered court and draggable rows | [Editor.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/Editor.kt) |
| Swipe a row to show Copy or Remove | [StepSwipe.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/StepSwipe.kt) |
| Editor working copies, drafts and saving | [EditorDestination.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/EditorDestination.kt) |
| Court and panel shared by the Sequence and Drill pattern editors | [SequencePane.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/SequencePane.kt) |
| Dynamic drill editor and connection percentages | [RandomDrillEditor.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/RandomDrillEditor.kt) and [RandomDrillDialogs.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/RandomDrillDialogs.kt) |
| The dynamic drill board and weighted sequence generation | [RandomGraphBoard.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/RandomGraphBoard.kt) and [RandomGraph.kt](app/src/main/kotlin/y1/advanced/app/data/RandomGraph.kt) |
| Quick Shot | [QuickCustom.kt](app/src/main/kotlin/y1/advanced/app/ui/editor/QuickCustom.kt) |
| Training screen: search and the training cards | [TrainingLibrary.kt](app/src/main/kotlin/y1/advanced/app/ui/training/TrainingLibrary.kt) |
| A training's drills: playing order, editing and Add drills | [TrainingPlaylist.kt](app/src/main/kotlin/y1/advanced/app/ui/training/TrainingPlaylist.kt) |
| Training pictures and the cover picker | [TrainingCover.kt](app/src/main/kotlin/y1/advanced/app/ui/training/TrainingCover.kt) and [Cover.kt](app/src/main/kotlin/y1/advanced/app/data/Cover.kt) |
| Session controls and ball timing | [TrainingSession.kt](app/src/main/kotlin/y1/advanced/app/ui/session/TrainingSession.kt) and [SessionClock.kt](app/src/main/kotlin/y1/advanced/app/ui/session/SessionClock.kt) |
| Quick Edit and saving a changed sequence on exit | [QuickEdit.kt](app/src/main/kotlin/y1/advanced/app/ui/session/QuickEdit.kt) |
| Session playback state, feed changes and progress reporting | [TrainingSessionViewModel.kt](app/src/main/kotlin/y1/advanced/app/ui/session/TrainingSessionViewModel.kt) |
| The drill and program a session starts with, and a dynamic drill's generated sequence | [TrainingPlan.kt](app/src/main/kotlin/y1/advanced/app/ui/session/TrainingPlan.kt) |
| Summary after a training, and of a session in the history | [TrainingSummary.kt](app/src/main/kotlin/y1/advanced/app/ui/history/TrainingSummary.kt) |
| History: calendar, totals, sessions and the all-time chart | [History.kt](app/src/main/kotlin/y1/advanced/app/ui/history/History.kt) |
| Settings | [Settings.kt](app/src/main/kotlin/y1/advanced/app/ui/settings/Settings.kt) |
| Settings › Appearance: drill card preview and layout | [Appearance.kt](app/src/main/kotlin/y1/advanced/app/ui/settings/Appearance.kt) |
| Settings › Tags: rename, merge and delete | [ManageTags.kt](app/src/main/kotlin/y1/advanced/app/ui/settings/ManageTags.kt) and [TagLibrary.kt](app/src/main/kotlin/y1/advanced/app/data/TagLibrary.kt) |
| About: disclaimer, privacy, safety, Ko-fi support and licences (`assets/licenses`) | [About.kt](app/src/main/kotlin/y1/advanced/app/ui/settings/About.kt) and [Support.kt](app/src/main/kotlin/y1/advanced/app/ui/settings/Support.kt) |
| Drill and training export and import | [LibraryBackup.kt](app/src/main/kotlin/y1/advanced/app/data/LibraryBackup.kt) and [BackupSelectionSheet.kt](app/src/main/kotlin/y1/advanced/app/ui/settings/BackupSelectionSheet.kt) |
| Trajectory calibration and its calibration shots | [Calibration.kt](app/src/main/kotlin/y1/advanced/app/ui/calibration/Calibration.kt) and [TrajectoryCalibration.kt](app/src/main/kotlin/y1/advanced/app/ui/calibration/TrajectoryCalibration.kt) |
| Saved drills, collections, trainings, history, drafts and settings | [AdvancedStore.kt](app/src/main/kotlin/y1/advanced/app/data/AdvancedStore.kt) |
| Drills, steps, shots, ball limits and preview visit timing | [Drill.kt](app/src/main/kotlin/y1/advanced/app/data/Drill.kt), [BallLimit.kt](app/src/main/kotlin/y1/advanced/app/data/BallLimit.kt) and [SessionVisit.kt](app/src/main/kotlin/y1/advanced/app/data/SessionVisit.kt) |
| Sports and bag positions | [Sport.kt](app/src/main/kotlin/y1/advanced/app/data/Sport.kt) |
| Built-in drills | [Preset.kt](app/src/main/kotlin/y1/advanced/app/data/Preset.kt) |
| Trainings and the built-in ones | [Training.kt](app/src/main/kotlin/y1/advanced/app/data/Training.kt) |
| The training being played, what each drill fed, and the history's records | [Progress.kt](app/src/main/kotlin/y1/advanced/app/data/Progress.kt) |
| My Drills' filter and sort | [DrillFilter.kt](app/src/main/kotlin/y1/advanced/app/data/DrillFilter.kt) |
| Invented sessions for trying the history (debug builds) | [SampleSessions.kt](app/src/main/kotlin/y1/advanced/app/data/SampleSessions.kt) |
| Court measurements for each sport | [Courts.kt](app/src/main/kotlin/y1/advanced/app/geometry/Courts.kt) |
| The flight model, aiming at a tapped target and target numbers that follow the bounce | [ShotGeometry.kt](app/src/main/kotlin/y1/advanced/app/geometry/ShotGeometry.kt) |
| Machine models (Y1 and Y1PB) and their wheel, pan and elevation tables | [MachineModel.kt](app/src/main/kotlin/y1/advanced/app/machine/MachineModel.kt) |
| Turning a drill into the packet the Y1 receives | [Y1Program.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Program.kt) |
| Bluetooth scan, connection, reads and writes | [Y1Connection.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Connection.kt) |
| Playback commands and when each command is allowed | [Y1Control.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Control.kt) |
| Status reports: active time and the Out of balls alert | [FeedReport.kt](app/src/main/kotlin/y1/advanced/app/machine/FeedReport.kt) |
| Design shortcuts in debug builds | [Design.kt](app/src/main/kotlin/y1/advanced/app/devtools/Design.kt) and [MachinePopupPreview.kt](app/src/main/kotlin/y1/advanced/app/devtools/MachinePopupPreview.kt) |
| Shot recorder (debug builds) | [ShotRecorder.kt](app/src/main/kotlin/y1/advanced/app/devtools/ShotRecorder.kt) and [ShotLog.kt](app/src/main/kotlin/y1/advanced/app/devtools/ShotLog.kt) |
| Feed timing test (debug builds) | [FeedTiming.kt](app/src/main/kotlin/y1/advanced/app/devtools/FeedTiming.kt) |

Every screen has a Compose `@Preview`. Open the Split or Design pane in Android Studio to see it.

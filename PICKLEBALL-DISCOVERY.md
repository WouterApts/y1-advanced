# Pickleball discovery

On 15 December 2026 we looked at how Nisplay's pickleball Y1 differs from the tennis Y1. No pickleball machine was available. The evidence comes from three sources:

- the Play release of Neo 2.3.2, cached in `~/.cache/nisplay-y1/neo-2.3.2`
- the firmware images that Neo ships for each model
- Neo's public presets endpoint, `https://nesp.nisplaysports.com/presets?allModels`, fetched without an account

Nothing here has been checked against a real pickleball machine.

## Models that Neo knows

Neo is a Flutter app. It ships firmware for `y1`, `y1pb`, `n4`, `n4pb` and `l2` (`assets/flutter_assets/assets/firmware/<model>/latest.bin`). The server also returns `l2pb`. The suffix `pb` means pickleball. The model names in Neo's code are `Y1`, `Y1PB`, `N4`, `N4PB` and `L2`, and its protobuf messages have a `Machine_Model` enum.

## How the pickleball Y1 identifies itself

The `y1` and `y1pb` firmware images come from the same codebase (`nesp-main-idf`, ESP-IDF 5.4.3). The `y1pb` image reports version `1.2.11-13-g29ac16c` and was built on 2 June 2026.

| | Y1 | Y1PB |
|---|---|---|
| Advertised name | `NESP-%02X%02X`, from the last two bytes of the address | the same |
| Services | 180A, 180F, FFF0 with FFF1 to FFF5 | the same |
| Model number (2A24) | `Y1` | `Y1PB` |
| Hardware revision (2A27) | `1.0.0` | `1.0.0` |
| Manufacturer | `Nisplay Inc.` | `Nisplay Inc.` |

The advertised name does not show the model. Only the model number read after connecting does. Neo logs `BLE: Model string:` at this point and selects its configuration, drills and pictures by model.

Advanced reads 2A24 and supports both `Y1` (tennis and padel) and `Y1PB` (pickleball), while refusing unknown models and refusing to send one model's program to the other.

## Commands

Neo has one set of protobuf definitions (`control.pb`, `drill.pb`, `machine.pb`) for all models. The per-model differences are in the configuration tables below. We expect the packet layout to be the same on the Y1PB. Only a capture of Neo with a real Y1PB can confirm this.

## Configuration tables

The `nesp_init.json` file bundled in Neo gives `y1pbConfig` the same values as `y1Config`. These are placeholders. The server returns different values, and Neo uses those once it is online.

| Server value | Y1 | Y1PB |
|---|---|---|
| `speedMapping` (wheel value for speed 1 to 9) | 147, 154, 168, 182, 196, 205, 224, 238, 250 | 158, 162, 168, 175, 186, 196, 210, 224, 238 |
| `horizontalMapping` (pan, left to right) | 2700, 2400, 2100, 1850, 1500 | 3000, 2600, 2100, 1850, 1300 |
| `verticalMapping` (elevation per angle level) | 1305, 1500, 1630, 1745, 1890, 2025, 2215, 2320, 2465, 2590, 2740, 2900 | 1305, 1450, 1595, 1740, 1885, 2030, 2175, 2320, 2465, 2610, 2755, 2900 |
| `programSpeedMapping` | 5, 7, 8 | 4, 5, 6 |
| `programAngleMapping` | 45, 15, 15 | 40, 30, 25 |
| `spinDifference` | 14 | 14 |

The Y1PB elevation table is the evenly spaced default. The Y1 table has been tuned on the server.

Neo uses the server's tables, not the bundled ones. The 15 Program target defaults captured from Neo 2.3.2 on 23 November match the server's Y1 values exactly: wheels 196, 224 and 238 for speeds 5, 7 and 8, and elevations 2465 and 1630 for angles 45 and 15. This also explains why Neo's speed 1 sent 147 while the bundled table starts at 140.

### The same tables in the firmware

The Y1PB firmware holds its own copy of these values at offset `0x25DB0`: the nine speed wheel values as single bytes, a padding byte, the twelve elevations and the five pans as 16-bit little-endian values, then the spin difference, 14. Every value matches the server's `y1pbConfig`. So the server values belong to the pickleball machine and are not placeholders.

```text
00025db0: 9ea2 a8af bac4 d2e0 ee00 1905 aa05 3b06   158 162 168 175 186 196 210 224 238 | 1305 1450 1595
00025dc0: cc06 5d07 ee07 7f08 1009 a109 320a c30a   1740 1885 2030 2175 2320 2465 2610 2755
00025dd0: 540b b80b 280a 3408 3a07 1405 0e00 0000   2900 | 3000 2600 2100 1850 1300 | 14
```

The L2 firmware has the same block at the same offset with the Y1 values bundled in Neo (speed 140 to 238, pans 2700 to 1500). The Y1 firmware that Neo bundles is an older build (`remoteconfig-67`, 23 January 2026) without this block; it has only a 32-bit pan table, 2900, 2550, 2200, 2050, 1500. Neo sends raw wheel, pan and elevation values in every program, so it is not known what the firmware uses this block for. It may serve the machine's own buttons.

The block has no feed table and no Program row tables.

### Speed

The Y1PB wheel values are not much lower than the Y1's. The range starts higher (158) and ends lower (238), with smaller steps at the slow end. Speed 3 is 168 on both machines. If the pickleball machine throws slower at the same level, the cause is in the hardware (motors, wheel size or gearing) or in how its firmware treats the value. These tables cannot tell which.

A perforated pickleball has much more drag than a tennis ball. The `Measured` flight model was fitted to tennis balls and does not apply. A pickleball model needs its own shot recordings.

### Aim

The pan range is wider: 3000 to 1300 against 2700 to 1500. The centre stays at 2100. This fits the shorter court. From the middle of the baseline, the far corners of a pickleball court (13.41 × 6.10 m) are about 13° off centre. The far corners of a tennis singles court are about 10° off centre.

## Spin

Spin uses the same rule on both machines. Neo lowers one wheel by `spinDifference` × |spin| and keeps the other at the speed's wheel value. The sign chooses which wheel. Neo's spin runs from −2 to +2. Both models have a difference of 14, so full spin takes 28 off one wheel.

| Spin | Wheels at Y1 speed 2 (154) | Wheels at Y1PB speed 2 (162), by the rule |
|---:|---|---|
| −2 | 126, 154 by the rule, not captured | 134, 162 |
| −1 | 140, 154 captured | 148, 162 |
| 0 | 154, 154 captured | 162, 162 |
| +1 | 154, 140 captured | 162, 148 |
| +2 | 154, 126 by the rule, not captured | 162, 134 |

Advanced keeps the lower wheel at 140 or above by raising both (`wheelPair` in `Y1Program.kt`), so at Y1 speed 2 it sends 168 and 140 for spin +2. We have not captured spin ±2 from Neo, so we do not know whether Neo has a least wheel value, or which one it would use for the Y1PB. The table's lowest Y1PB value is 158. How much spin a pickleball takes from the wheels, and how it curves, needs recordings.

## Feed

No source has a feed table for any model: not the bundled settings, not the server and not the firmware block. Neo sends feed as `10 − feed` in field 8 of each shot entry, so Feed 3 goes out as 7. The configuration has no per-model feed value, so Neo should send the same raw value to a Y1PB. The time between balls that each raw value gives is decided in the firmware. We have not measured it on the Y1 yet (Settings › Developer › Feed timing in Advanced), and nothing shows whether the Y1PB times it differently.

On the Y1, Neo offers Feed 1 to 9 in the Custom editor and Interval 1 to 10 in the Program editor. We found nothing in Neo that changes these ranges per model, but have not seen its editors with a Y1PB. The Y1PB Basic drills use feeds 3 to 6, as the tennis ones do.

## Patterns

Neo builds its patterns from the model's pan table. The Y1 values below were captured from Neo. The Y1PB values take the same entries from its table and have not been captured.

| Run mode | Y1 pans (captured) | Table entries | Y1PB pans (expected) |
|---|---|---|---|
| Normal | 2100 | 3rd | 2100 |
| Left | 2700 | 1st | 3000 |
| Right | 1500 | 5th | 1300 |
| Narrow | 1850, 2400 | 4th, 2nd | 1850, 2600 |
| Wide | 1500, 2700 | 5th, 1st | 1300, 3000 |
| Sweep | 2700, 2400, 2100, 1850, 1500 | all | 3000, 2600, 2100, 1850, 1300 |
| Oscillate | 10 random positions per selection | | 10 random positions |

Neo sends 1500 for the Y1's right, but on court 1400 mirrors 2700. The Y1PB table is not symmetric either: 900 to the left of centre and 800 to the right.

### Program targets

Neo's Program court has 15 targets in three rows of five. The columns use the five pans. Each row has a default speed and angle from `programSpeedMapping` and `programAngleMapping`.

| Row | Y1 default (captured) | Y1PB default (expected) |
|---|---|---|
| Targets 1–5 | speed 5, angle 45: wheels 196, elevation 2465 | speed 4, angle 40: wheels 175, elevation 2320 |
| Targets 6–10 | speed 7, angle 15: wheels 224, elevation 1630 | speed 5, angle 30: wheels 186, elevation 2030 |
| Targets 11–15 | speed 8, angle 15: wheels 238, elevation 1630 | speed 6, angle 25: wheels 196, elevation 1885 |

The Y1PB rows use lower speeds and steeper angles, as a short court needs. Neo draws them on `program_court_pb.png`: the non-volley zone shaded at the net and two service boxes behind it.

### NisPath

Neo has six NisPath patterns (`nispath_0` to `nispath_5`) and no pickleball versions of their pictures, so both models get the same six. Each is a path through a grid of three columns by three rows. The lit dots are the targets, and a line joins them. The table lists them along the line, starting from one end. The pictures do not show which end comes first. If the top row is nearest the net, as on Neo's court pictures:

| NisPath | Targets along the line |
|---|---|
| 0 | top left, bottom left, bottom right |
| 1 | top right, bottom left, bottom right |
| 2 | top middle, middle left, bottom middle |
| 3 | top middle, middle right, bottom middle, bottom left |
| 4 | top middle, middle right, bottom middle, middle left |

Some lines pass through unlit dots on the way (NisPath 0 passes middle left and bottom middle). These are not targets.
| 5 | top left, middle left, middle middle, bottom right |

The pictures show the shapes, not the order of feeding or the values sent. Neo has an `updateNispathFeed` handler, so NisPath has its own feed setting. A capture of each NisPath upload would show which pans, wheels and elevations the grid uses. We expect three of the five pans and the three Program rows, but this has not been checked.

### Combo

The built-in Combo plays drills 1, 5 and 6 once each. On the Y1PB that is Baseline Drive, Overhead and Drip Shot.

## Built-in drills

The server gives the Y1PB its own Basic drills. The Advanced ones (2-line, Sweep, NisPath, Program, Combo) are the same as the Y1's.

| Drill | Depth | Speed | Angle | Spin | Feed |
|---|---|---|---|---|---|
| Baseline Drive | TEE | 5 | 35 | 1 | 6 |
| Serve Return | BASELINE | 7 | 5 | 0 | 6 |
| Cross Dink | TEE | 1 | 50 | 0 | 5 |
| Drop Shot | BASELINE | 4 | 40 | 0 | 3 |
| Overhead | BASELINE | 5 | 60 | 0 | 6 |
| Drip Shot | BASELINE | 5 | 30 | 0 | 5 |

`TEE` is a bag depth that the tennis drills do not use. Neo has pickleball versions of the bag position pictures (`angled_close_pb.png`, `angled_far_pb.png`, `angled_tee_pb.png`), the Program court (`program_court_pb.png`) and the safety warning (`warning_pb.png`).

## Bag colours

Nisplay's site lists five colours for the Y1 Tennis: Classic Tan, Midnight Black, Forest Green, Flame Orange and Pure White. The site's product pages did not load (HTTP 429), so we could not see which colours the Y1 Pickleball comes in. A blog picture on the home page is captioned "Nisplay Y1 Pickleball in Midnight Black", so the colours are not tied to the sport.

Neo 2.3.2 (version code 46, the same build on the Pixel 8a) has one machine picture per model, in 1×, 2× and 3×:

| Picture | Shows |
|---|---|
| `y1_0_0.png` | the Y1 in tan |
| `y1pb_0_0.png` | the Y1 in green |
| `n4_0_0.png`, `n4pb_0_0.png` | the N4 cart; the pickleball one has "PB" printed on it |
| `l2_0_0.png` | the L2 in green |

The code holds each name whole (`assets/y1_0_0.png`). It does not build the name from numbers, and Neo downloads no pictures. In this version the picture follows the model only: a `Y1` shows tan and a `Y1PB` shows green, whatever the bag's real colour.

The firmware has no text for a colour, SKU or variant. The protobuf enums have machine status and error values but no colour. The only per-machine value we have not read from a real Y1 is the Serial Number (2A25). The firmware offers it, but its value is not in the image, so it is written at the factory or built at startup. Neo matches machines by serial ("machines with serial"). If the colour can be read from the machine at all, it is most likely in that serial. The simulator answers `SIM-5101`.

The older Nisplay app (`com.nisplay.app` v1.6.10) covers the L1, N0, N3 and N4 and has no Y1 or colour pictures.

## Open questions

- Does the Y1PB accept the same packets? Capture one Neo session with a real Y1PB.
- Does the Y1PB firmware scale the wheel values, or does the hardware alone make it slower?
- How does a pickleball fly at each speed, angle and spin? This needs shot recordings on a pickleball court.
- What does Neo send for spin ±2, and does it keep the lower wheel above a least value? Capture it on the virtual Y1.
- Which pans, wheels and elevations does each NisPath send? Capture the six uploads on the virtual Y1.
- How long is the gap between balls for each feed value, on the Y1 and on the Y1PB?
- What does 2A25 return on NESP-D682, which is tan? Compare it with a machine of another colour.
- Does a Neo release after 2.3.2 add colour pictures, and if so, what does it read to choose one?

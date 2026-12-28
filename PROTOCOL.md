# Y1 Bluetooth protocol

This is what the app knows about how the Nisplay Y1 talks over Bluetooth Low Energy. Everything was worked out by recording what Nisplay's own app, Neo 2.3.2, sends, and by watching the machine on court with firmware 1.2.11. Where this file says a detail is unknown, do not guess its values and send them to a machine.

The code that implements this is in [Y1Connection.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Connection.kt) (connection, reads, writes), 
[Y1Program.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Program.kt) (the drill packet), 
[Y1Control.kt](app/src/main/kotlin/y1/advanced/app/machine/Y1Control.kt) (playback commands),
[FeedReport.kt](app/src/main/kotlin/y1/advanced/app/machine/FeedReport.kt) (status reports). 
The unit tests in `app/src/test` compare the app's packets with Neo's byte for byte.

## Safety

A write to FFF5 or FFF1 can start the wheels and feed balls. Before you send a new kind of write to a real machine:

1. Try it on the virtual Y1 first (see [y1-simulator/README.md](y1-simulator/README.md)).
2. On the real machine, start with an empty hopper, a clear path in front of the machine, and someone standing at the power switch.
3. Only send values inside the ranges below. In particular, never send a wheel value above 250.

Do not send firmware updates, resets or other writes whose effect you have not seen.

## Finding and identifying the machine

The Y1 advertises with a name that starts with `NESP-` (for example `NESP-5101`) and service UUID `8018` in its advertisement. The app scans for that name prefix.

All UUIDs below are 16-bit UUIDs on the Bluetooth base UUID, `0000xxxx-0000-1000-8000-00805f9b34fb`.

| Service | Characteristic | Use |
|---|---|---|
| 180A Device Information | 2A24 Model number | `Y1` or `Y1PB` (ASCII). The app refuses unknown models and never sends one model's program to the other. See [PICKLEBALL-DISCOVERY.md](PICKLEBALL-DISCOVERY.md) for `Y1PB` tables. |
| | 2A26 Firmware revision | ASCII, such as `1.2.11` |
| | 2A27 Hardware revision | ASCII, such as `1.0.0` |
| 180F Battery | 2A19 Battery level | 4 bytes. The first is the charge, 0 to 100; the rest are zero. |
| FFF0 | FFF1 (write) | Playback commands |
| | FFF2 (read, notify) | Status reports |
| | FFF3 (read, write, notify) | Alerts, and acknowledging them |
| | FFF5 (write) | The drill packet |
| | FFF4 (write) | Unknown. Never written. |
| 8018 | 8020, 8022 | Unknown. Never written. |

## Connecting

The app does the following in order, which matches what Neo does:

1. Discover services and read 2A24. Stop if it is neither `Y1` nor `Y1PB`.
2. Read 2A26 (firmware).
3. Request an ATT MTU of 517. The Y1 accepts it. The MTU limits how many shots fit in one drill packet (see below).
4. Enable notifications on FFF2, then on FFF3 (write `01 00` to each one's 2902 descriptor).
5. Read FFF2 and FFF3 for the current state. An idle machine returns `18 03` on FFF2 and an empty value on FFF3.
6. Read the battery about every five seconds while connected.

## Message format

Every FFF1, FFF2, FFF3 and FFF5 value is a Protocol Buffers message without a schema: a sequence of tagged fields, where each tag byte is `(field number << 3) | wire type`, and numbers are unsigned varints (7 bits per byte, low bits first, high bit set on every byte but the last). For example, `18 01` is field 3 = 1, and `e0 01` is the varint 224.

## The drill packet (FFF5)

A drill is a list of shots, which the app calls visits. The machine plays them in order and then loops back to the first.

```
18 01                 field 3: 1 for a drill, 0 for a single test shot
22 <len> <shot>       field 4: one shot, repeated once per visit
...
28 00                 field 5: always 0
```

Each shot is a message of its own:

| Tag | Field | Meaning | Values the app sends |
|---|---|---|---|
| `18` | 3 | Wheel A | 140 to 250 |
| `20` | 4 | Wheel B | 140 to 250 |
| `28` | 5 | Pan (left and right aim) | 1400 to 2700, smaller is further right |
| `30` | 6 | Elevation | 1305 to 2900 |
| `38` | 7 | Count: balls at this visit before moving on | 1 to 20 (user chooses 1 to 19; see below) |
| `40` | 8 | Timing: the pause before each ball | 0 to 9, the app sends 10 − Feed (0 only for Feed 10, see below) |
| `48` | 9 | Recovery Check (waits for Nisplay's ReturnSense sensor) | 0 or 1 |

On firmware 1.2.11, every visit with count N ≥ 2 feeds N − 1 balls (count 1 feeds 1). Both Neo and Advanced show this when sending the same count byte; the machine's status reports honestly count 1..N − 1 and move on. To feed the intended number of balls, Advanced writes count + 1 in field 7 for counts of 2 or more, leaves count 1 as 1, and caps the user-chosen count at 19 so the field stays within 1 to 20.

One shot is 20 bytes with its header. At an MTU of 517 the packet carries at most 25 shots: `(min(512, MTU − 3) − 4) / 20`. The app's dynamic drills always fill all 25.

Example: one shot at Advanced's speed 9 (wheels 224), straight ahead (pan 2100), Neo's 15° (elevation 1630), one ball, Feed 3:

```
22 12 18 e0 01 20 e0 01 28 b4 10 30 de 0c 38 01 40 07 48 00
```

### Speed and spin

The two wheels together set speed and spin. With no spin both wheels get the same value. Spin slows one wheel by 14 per spin step, from −2 to +2: positive spin slows wheel B, negative spin slows wheel A. If that would take a wheel below 140, the faster wheel goes up instead.

| Level | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 | 12 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Advanced's speeds | 154 | 164 | 174 | 184 | 196 | 206 | 212 | 218 | 224 | 232 | 240 | 250 |
| Neo's speeds | 147 | 154 | 168 | 182 | 196 | 205 | 224 | 238 | 250 | | | |

Wheel values are not known to be RPM or any other unit. Neo never sends more than 250, and neither does the app.

### Elevation

Neo shows an angle from 5 to 60 in steps of 5. That is not the real launch angle (Neo's 25 launches at about 21°, and 60 at about 48°), but the app uses the same scale.

| Angle | 5 | 10 | 15 | 20 | 25 | 30 | 35 | 40 | 45 | 50 | 55 | 60 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Elevation | 1305 | 1500 | 1630 | 1745 | 1890 | 2025 | 2215 | 2320 | 2465 | 2590 | 2740 | 2900 |

The app can also send angles in 1° steps. An angle between two columns gets an elevation in proportion between theirs, so 27° is 1944. Neo never sends these, and they have not been checked on court.

### Pan

Aim runs from −10° (left, seen from the receiving end) to +10° in 2.5° steps:

| Aim | −10° | −7.5° | −5° | −2.5° | 0° | +2.5° | +5° | +7.5° | +10° |
|---|---|---|---|---|---|---|---|---|---|
| Pan | 2700 | 2550 | 2400 | 2250 | 2100 | 1975 | 1850 | 1625 | 1400 |

Neo sends 1500 for +10° and never sends the half steps. On court, 1400 is the mirror image of 2700 (−10°) and 1500 is not, so the app sends 1400. The machine follows the half steps, which are halfway between two whole steps.

The app can also send aims in 0.5° steps, again in proportion between the two whole steps around them: +0.5° is 2075 and −3.5° is 2310. These have not been checked on court.

### Timing and Feed

Field 8 is the pause before each ball. Neo's session Feed (1 to 9, higher is faster) and its editor Interval write the same field; the app sends `10 − Feed`.

Neo never sends 0. Advanced offers Feed 10 as an experiment, which sends 0 in the hope that the machine then feeds faster than at Feed 9. It has not been tried on a real machine; the virtual Y1 feeds it every 1.4 s. Measure it with the Feed timing test in Settings › Developer, which now runs Feed 1 to 10.

Measured time between balls on firmware 1.2.11:

| Interval (field 8) | 1 | 2 | 3 | 5 | 6 | 7 | 9 |
|---|---|---|---|---|---|---|---|
| Time between balls (s) | 3.0 | 4.0 | 5.0 | 6.9 | 8.0 | 9.0 | 11.0 |

A second ball at the same visit comes about 0.5 s sooner.

## Playback commands

| Command | Characteristic | Value | When the app sends it |
|---|---|---|---|
| Load one test shot | FFF5 | one test shot packet with count 1 | after Continue in the editor warning, while idle |
| Load the drill | FFF5 | the drill packet | while idle |
| Play | FFF1 | `18 01` | after loading a drill or test shot, or while paused |
| Pause | FFF1 | `18 03` | while feeding |
| Exit | FFF1 | `18 02` | while paused or idle, to leave the session or replace a drill |
| Acknowledge an alert | FFF3 | `18 00` | after the no-ball alert |

The app sends one write at a time and waits for the write response, and for Play, Pause and Exit also for the status report that confirms the new state. A test shot is a drill packet with `18 00` at its start and one shot. On 16 December 2026, two Neo Test taps on the virtual Y1 each wrote FFF5 followed by FFF1 `18 01` (519 and 521 ms later). Advanced waits 500 ms after the upload response and checks that the machine is still idle before sending Play once.

On firmware 1.2.11, a Pause sent within about 0.3 s after a ball report is lost: the machine acknowledges the write and sends a Paused report repeating that ball's fields, then keeps feeding and reports Active again at the next ball. Pauses sent 1.4 s or more after a ball hold. Advanced normally holds Pause until 1 s after the latest ball report (field 6 advancing). Repeated reports can delay the write by at most 2 s once Bluetooth is free. If Active returns after a confirmed Pause without the app having sent Play, it sends Pause once more automatically.

### Stopping after a reconnect or a lost drill

A connected Y1 or Y1PB reporting Active accepts a Pause request even when Advanced cannot identify the drill. The app starts the same 1 s hold when connecting to an active machine. It stops crediting balls and suspends the automatic ball limit while the drill is unknown. Acknowledging an out-of-balls alert leaves the automatic Pause retry in place.

From Paused, Play resumes a known, unchanged drill. If the drill changed or the app cannot identify it, one Play tap sends Exit, waits for a confirmed stop, uploads the drill shown on screen and starts it from the first shot. Leaving the session, losing the connection, a new alert or unexpected feeding cancels that start.

Back while feeding requests Pause, followed by Exit if the machine reports Paused. When Active or Paused changes to Idle, Advanced requires another Idle report at least 1 s later. It reads FFF2 for that check. The app waits for the write response and the stop confirmation before leaving or replacing the drill. If feeding resumes during the check, Back can retry Pause once.

If a stop write was acknowledged but its status never arrived, the app warns after 12 s and keeps the link available for a retry. If the write response itself is missing, the app disconnects to avoid confusing a late response with a later command.

On 28 December 2026, Neo 2.3.2 on the emulator sent Pause after a synthetic Idle followed by Active on a virtual Y1PB. Back during feeding sent Exit directly. We have no physical Y1PB capture of this sequence. The simulator scenarios are described in [the simulator guide](y1-simulator/README.md).

## Status reports (FFF2)

The Y1 sends a report on FFF2 when its state changes and after each ball.

| Report | Meaning |
|---|---|
| `18 03` | Idle: no drill loaded or running |
| `18 01 ...` | Feeding |
| `18 02 ...` | Paused |

While feeding or paused, more fields follow:

| Tag | Field | Meaning |
|---|---|---|
| `20` | 4 | Index of the visit of the ball just fed, from 0. Left out for visit 0. |
| `28` | 5 | Number of visits in the loaded drill |
| `30` | 6 | Balls fed since Play (the program counter) |
| `38` | 7 | Balls fed at the current visit |

For example, `18 01 20 01 28 03 30 02 38 01` reads: feeding, visit 1 of 3, 2 balls fed, 1 at this visit.

The Y1 and Y1PB firmware images that Neo 2.3.2 ships define this message the same way: five unsigned numbers, fields 3 to 7. They encode it with nanopb, which leaves out a field that is zero. So a report can be as short as `18 01`, although we only recorded longer ones. The app reads any valid Protocol Buffers message: the fields can come in any order, and it skips fields it does not know. We have no recording of a physical Y1PB.

If a report is damaged, or its state is not 1, 2 or 3, the app stays connected and keeps the last state it could read. Pause and Exit still work from that state, but Play, uploads and test shots wait until a report can be read again. The app reads FFF2 again within about five seconds, because the machine only reports changes. It also reads FFF2 when a Play, Pause or Exit write succeeds and the expected notification never arrives. If a command is still waiting for its status after 12 s, the usual timeout applies.

The machine sends nothing before a ball, so a report always describes the ball just fed. The app works out the next ball from it (`Y1Program.nextBall`). The first report after Play can still carry the counters from where the previous run stopped, so the app ignores the counters until they change.

## Alerts (FFF3)

| Value | Meaning |
|---|---|
| `18 01` | No ball detected: the hopper is empty or a ball is stuck. The machine stops and goes idle, and the drill has to be loaded again. |
| empty | No alert |

Writing `18 00` to FFF3 acknowledges the alert. Other values have not been seen.

## Still unknown

- What FFF4 and the 8018 service do.
- What the wheel values are in physical units, and which wheel is on top.
- What Recovery Check does with and without a ReturnSense sensor attached.
- Whether the machine keeps feeding if the Bluetooth link drops during a drill.

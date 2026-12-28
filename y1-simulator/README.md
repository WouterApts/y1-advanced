# Virtual Y1, relay and flight model fit

These tools let you work on the app without a machine, record what a machine and its own app say to each other, and fit the app's flight model to shots recorded on court. They run on Linux with the Android emulator. They need [uv](https://docs.astral.sh/uv/), which installs Python 3.12 and [Bumble](https://google.github.io/bumble/) for each script.

## Virtual Y1

`y1_idle.py` advertises a virtual Y1 named **NESP-5101** on the Android emulator's virtual Bluetooth radio (netsim), or with `--adapter` on the PC's own Bluetooth adapter. It has the same services, characteristics and handles as the real machine, and answers battery reads with values recorded from a real Y1. A real Y1 nearby is not involved.

Start an emulator, then run from the repository root:

```sh
uv run --python 3.12 y1-simulator/y1_idle.py --fixture 01
```

In the app, tap **Connect machine** and choose NESP-5101. Stop the script with Ctrl+C.

| Option | Effect |
|---|---|
| `--fixture 01` or `02` | Which recorded battery sequence to replay. 01 has 15 readings, 02 has 7. After the last one the value stays the same. |
| `--battery PERCENT` | Report this battery level instead. |
| `--model Y1PB` | Report the pickleball model number (Y1PB) instead of Y1, advertised as **NESP-5102** so both models can run together. Use it to test the pickleball machine and the warning the app shows when the machine and the chosen sport do not match. |
| `--replay MODE` | Accept drill packets and playback commands and answer them with recorded replies (see below). Without it, every write to the machine is refused. |
| `--autoplay SECONDS` | After the app subscribes to FFF3, wait this long and then send a recorded feeding sequence without being asked. |
| `--adapter INDEX` | Advertise on the PC's own Bluetooth adapter (`hci0` is 0) instead of netsim, so a real phone or a Mac nearby can connect, such as the iOS app running on a Mac. It asks for your sudo password and turns the PC's Bluetooth off while it runs, as the relay does. No emulator is needed. |

Replay modes:

| Mode | What the virtual Y1 does after Play |
|---|---|
| `feed-timing` | Accepts any drill and reports a ball every 1.4 s plus 0.2 s per timing step, with the visit index and counters a real Y1 sends. It reproduces two firmware 1.2.11 bugs: a visit with count N >= 2 feeds N − 1 balls (count 1 feeds 1), and a Pause within 0.3 s after a ball replies Paused while feeding continues and the next ball reports Active. Pause, Resume and Exit otherwise behave as on the machine. A test shot waits for Play, simulates one ball and returns to idle. The pace is invented (faster than the real machine, while still leaving room for the app's 1 s Pause hold). Use this one for most work on the session screen. |
| `idle-active` | Like `feed-timing`, with a synthetic Idle report 400 ms before ball 9. Check that the warning appears below the battery and Pause still works. |
| `odd-status` | Like `feed-timing`, but the status notifications come in layouts that no Y1 was recorded sending: other field order, unknown fields, fields left out, and a few that are empty or cut off. Reading FFF2 gives the plain status. Check that the app stays connected, keeps counting, and can pause, resume and end the drill. |
| `reconnect-active`, `reconnect-paused` | Each new connection finds a simulated drill already eight balls in, feeding or paused. Check that Pause and Back work without an upload. From Paused, tap Play once and check that the app loads and starts the selected drill. Both scenarios are synthetic. |
| `full` | Plays back a recorded session: feeding, then No ball detected, then idle. |
| `empty-hopper` | Feeding with three visits, then No ball detected and idle. |
| `fff2-only`, `fff3-only` | Like `full`, but only the status or only the alert notifications. |
| `acks-only` | Acknowledges writes but sends no notifications. |
| `two-target-loop` | Plays back a recorded run of a two-target drill, including the loop back to the first target, once that drill's exact packet is loaded. |

The other replay modes accept only the exact drill packets recorded from Neo, and refuse anything else. Use them with Neo on the emulator.

## Check the virtual Y1 with Android's own Bluetooth stack

`probe/run.sh` builds a small instrumentation APK, installs it on the emulator and checks the virtual Y1 end to end: discovery, the 517-byte MTU, firmware and vendor reads, both subscriptions, every battery reading at five-second intervals, and disconnection. Run it while `y1_idle.py` is running with the same fixture:

```sh
y1-simulator/probe/run.sh 01 emulator-5554
```

It needs JDK 17, `zip`, Android platform 35 and build tools 35.0.0, and uses `ANDROID_HOME` (default `~/Android/Sdk`). Fixture 01 takes about 70 seconds. A successful run prints `INSTRUMENTATION_CODE: -1`.

## Relay a real machine to the emulator

`y1_relay.py` connects to a real machine through the PC's Bluetooth adapter and shows it to the emulator under the same name. An app on the emulator, such as the machine maker's own app, then talks to the real machine through the relay, and every read, write and notification is logged. This is how the protocol in [PROTOCOL.md](../PROTOCOL.md) was worked out, and it is the way to start on a new machine.

Start the emulator, make sure no phone is connected to the machine, then run:

```sh
uv run --python 3.12 y1-simulator/y1_relay.py --name NESP-XXXX
```

Without `--name` it uses the first `NESP-` machine it finds. The relay asks for your sudo password: Bumble needs the adapter to itself, so the relay turns off the PC's Bluetooth while it runs and turns it on again when it exits. One run is one session. When either side disconnects, the relay disconnects the other and exits.

By default the relay refuses every write to the machine, so the app gets Write Not Permitted. Reads, battery polling and subscriptions go through. This is enough to record what the app sends for each setting without the machine moving.

`--live` also forwards writes to FFF1, FFF3 and FFF5, which can start the machine. Use it only with an empty hopper, a clear path in front of the machine and someone at the power switch. The relay asks you to type LIVE first. Writes to FFF4 and the 8018 service are never forwarded. `--level-one`, `--landing-check` and `--two-target-check` are narrower versions of `--live` that only forward the exact test programs they name.

Each run saves to `captures/relay-<date>-<time>/`, which git ignores:

| File | Contents |
|---|---|
| `exchange.tsv` | Every relayed operation with time, direction, UUID, bytes and result |
| `y1-side.btsnoop` | Bluetooth traffic between the PC and the machine, for Wireshark |
| `emulator-side.btsnoop` | Bluetooth traffic between the relay and the emulator |
| `relay.log` | The console log |

## Fit the flight model to recorded shots

The 3D preview's flight model is fitted to shots recorded on court. In a debug build, **Settings › Developer › Shot recorder** runs a test plan on the machine and logs where you tap each ball's bounce, one JSON Lines file per session. The phone also keeps a copy in `Download/Y1 Advanced`. Copy the logs to a dated folder under `captures/shot-recorder`, then fit:

```sh
uv run --python 3.12 --with numpy --with scipy y1-simulator/fit_shots.py \
    captures/shot-recorder/2026-11-23 captures/shot-recorder/2026-11-27
```

List the folders oldest first. The last one is the reference: the app uses its launch speeds, and each older log gets its own speed factor, because balls, battery and temperature change from day to day. Only straight balls (pan 2100) fit the flight; aimed balls set the direction of each pan. Bounces more than 1 m beside their pan's median line are dropped as taps meant for another shot.

The script prints the constants for `Measured` in [ShotGeometry.kt](../app/src/main/kotlin/y1/advanced/app/geometry/ShotGeometry.kt), the median direction for each pan, the error per speed and angle, and the net hits the model clears. Pass `--sport pickleball` to fit Y1PB shot-recorder logs against the pickleball court and tables. After copying new constants into `ShotGeometry.kt`, bump that sport's model version, so saved trajectory calibrations are fitted again against the new model. `--cv 5` holds out the reference log's straight shots in five folds and prints the held-out error, for comparing settings. Run the script with `--help` for the other options.

[RecordedShotsTest](../app/src/test/kotlin/y1/advanced/app/geometry/RecordedShotsTest.kt) checks the app's model against the logs.

## Tests

`test_relay.py` checks the relay's write modes: what each one forwards to the machine, and that a supervised mode allows Play only after the machine has accepted the expected drill. Run it from the repository root:

```sh
uv run y1-simulator/test_relay.py
```

## Files

| File | Contents |
|---|---|
| `y1_idle.py` | The virtual Y1 |
| `replay.py` | How the virtual Y1 answers writes in each replay mode, and the replies recorded from a real Y1 |
| `y1_relay.py` | The relay, and the write modes that decide what reaches a real machine |
| `y1_protocol.py` | The UUIDs, commands and recorded drill packets the scripts share |
| `test_relay.py` | Tests for the relay's write modes |
| `fit_shots.py` | The flight model fit |
| `probe/` | The check of the virtual Y1 through Android's Bluetooth stack |

"""How the virtual Y1 answers the app's writes.

feed-timing accepts any drill and makes up its reports. The other modes play back notifications
recorded from a real Y1, and accept only the drill packets Neo was recorded sending.
"""

import asyncio
import logging
import time
from dataclasses import dataclass
from typing import NamedTuple
from weakref import WeakKeyDictionary

from bumble import att
from bumble.core import UUID
from y1_protocol import (
    ACKNOWLEDGE, ALERT, COMMAND, DRILL, DRILL_START, EXIT, FEEDING, IDLE, LEVEL_ONE_PROGRAM, NO_ALERT, NO_BALL,
    PAUSE, PAUSED, PLAY, STATUS, TEST_SHOT_START, TWO_TARGET_PROGRAM, drill_visits, encode_varint,
)

log = logging.getLogger("y1")


class Reply(NamedTuple):
    delay: float  # Seconds after the previous reply
    channel: UUID
    data: bytes


def status_reports(*items: tuple[float, str]) -> list[Reply]:
    """Status reports, each given as its delay and its bytes in hex."""
    return [Reply(delay, STATUS, bytes.fromhex(data)) for delay, data in items]


# Each mode, and the notifications it sends.
FEED_MODES = ("feed-timing", "idle-active", "odd-status", "reconnect-active", "reconnect-paused")
MODES = {
    "full": {STATUS, ALERT},
    "fff2-only": {STATUS},
    "fff3-only": {ALERT},
    "acks-only": set(),
    "empty-hopper": {STATUS, ALERT},
    "two-target-loop": {STATUS, ALERT},
    **{mode: {STATUS, ALERT} for mode in FEED_MODES},
}

# Notifications after Neo's Play in the physical capture: feeding, no ball, idle.
RECORDED_PLAY = [Reply(0, STATUS, bytes.fromhex("18 01 28 02")), Reply(10.079, ALERT, NO_BALL), Reply(0, STATUS, IDLE)]

# Drill packets Neo sent in recorded sessions. Only these are accepted outside feed-timing.
RECORDED_DRILLS = {
    LEVEL_ONE_PROGRAM,
    bytes.fromhex("1801221218930120930128b41030d4163801400748002800"),
    bytes.fromhex(
        "1801221218c40120c401288c1530a113380140074800221218ee0120e00128b41030e20e3803400548002800"
    ),
    # Toss at speed 2.
    bytes.fromhex("18012212189a01209a0128b41030d4163801400748002800"),
    TWO_TARGET_PROGRAM,
}

LEVEL_ONE_PLAY = status_reports((0, "18 01 28 03"), (8.490, "18 01 28 03 30 01 38 01"))
LEVEL_ONE_PAUSE = status_reports((0.930, "18 01 20 01 28 03 30 02 38 01"), (0.510, "18 02 20 01 28 03 30 02 38 01"))
# The three-visit feeding report, then the recorded no-ball alert and idle.
LEVEL_ONE_EMPTY_HOPPER = [Reply(0, STATUS, bytes.fromhex("18 01 28 03")), *RECORDED_PLAY[1:]]
# Advanced physical capture, 20 November: Play, Pause, Resume, and the loop back to visit 0.
TWO_TARGET_PLAY = status_reports((0, "18 01 20 02 28 02 30 02"), (8.490, "18 01 28 02 30 01 38 01"))
TWO_TARGET_PAUSE = status_reports((0, "18 02 20 01 28 02 30 01"))
TWO_TARGET_RESUME = status_reports(
    (0, "18 01 20 01 28 02 30 01"), (4.501, "18 01 20 01 28 02 30 02 38 01"), (9.000, "18 01 28 02 30 03 38 01")
)
TWO_TARGET_PAUSE_AFTER_RESUME = status_reports((0, "18 02 28 02 30 03 38 01"))
TWO_TARGET_PAUSE_WITHOUT_LOOP = status_reports((0, "18 02 28 02"))


def refuse(channel: UUID, data: bytes):
    log.info("Unsupported write to %s: %s", channel.to_hex_str(), data.hex(" "))
    raise att.ATT_Error(att.ErrorCode.WRITE_NOT_PERMITTED)


class Replies:
    """Sends notifications to each connection, one sequence at a time.

    A new sequence for a connection cancels the one still running. Sequences run as tasks, so
    Bumble sends the write response before the first notification.
    """

    def __init__(self, device, mode: str):
        self.device = device
        self.mode = mode
        self.characteristics = {}  # UUID -> Characteristic, filled in by the caller
        self.running = {}  # Connection -> task

    def write(self, channel: UUID, connection, data: bytes):
        raise NotImplementedError

    def cancel(self, connection):
        task = self.running.pop(connection, None)
        if task is not None:
            task.cancel()

    def start(self, connection, sequence: list[Reply]):
        """Send these replies, replacing what is still being sent to this connection."""
        if sequence:
            self.run(connection, self.send(connection, sequence))
        else:
            self.cancel(connection)

    def run(self, connection, coroutine):
        """Run coroutine as this connection's sequence, replacing the one still running."""
        self.cancel(connection)
        task = asyncio.create_task(coroutine)
        self.running[connection] = task

        def finished(_):
            if self.running.get(connection) is task:
                del self.running[connection]

        task.add_done_callback(finished)

    async def notify(self, connection, channel: UUID, data: bytes):
        await self.device.notify_subscriber(connection, self.characteristics[channel], data)

    async def send(self, connection, sequence: list[Reply]):
        for delay, channel, data in sequence:
            if delay:
                await asyncio.sleep(delay)
            if channel in MODES[self.mode]:
                await self.notify(connection, channel, data)
                log.info("Replay %s -> %s", channel.to_hex_str(), data.hex(" ") or "(empty)")


@dataclass
class RecordedState:
    drill: bytes | None = None  # The last recorded drill loaded on this connection
    played: bool = False  # Two-target drill: Play was sent once
    resumed: bool = False  # Two-target drill: Play was sent again, after a pause


class RecordedReplies(Replies):
    """Answers with notifications recorded from a real Y1."""

    def __init__(self, device, mode: str):
        super().__init__(device, mode)
        self.states = WeakKeyDictionary()

    def write(self, channel: UUID, connection, data: bytes):
        state = self.states.setdefault(connection, RecordedState())
        if channel == DRILL and data in RECORDED_DRILLS:
            state.drill, state.played, state.resumed = data, False, False
            sequence = []
        elif channel == COMMAND and data == PLAY:
            sequence = self.play(state)
        elif channel == COMMAND and data == PAUSE and state.drill == LEVEL_ONE_PROGRAM:
            sequence = LEVEL_ONE_PAUSE
        elif channel == COMMAND and data == PAUSE and state.drill == TWO_TARGET_PROGRAM:
            sequence = self.pause_two_target(state)
        elif channel == COMMAND and data == EXIT:
            sequence = [Reply(0, STATUS, IDLE)]
        elif channel == ALERT and data == ACKNOWLEDGE:
            sequence = [Reply(0, STATUS, IDLE), Reply(0, ALERT, NO_ALERT)]
        else:
            refuse(channel, data)
        log.info("Accepted write to %s: %s", channel.to_hex_str(), data.hex(" "))
        self.start(connection, sequence)

    def play(self, state: RecordedState) -> list[Reply]:
        if state.drill == TWO_TARGET_PROGRAM and self.mode == "two-target-loop":
            if state.played:
                state.resumed = True
                return TWO_TARGET_RESUME
            state.played = True
            return TWO_TARGET_PLAY
        if state.drill == LEVEL_ONE_PROGRAM:
            return LEVEL_ONE_EMPTY_HOPPER if self.mode == "empty-hopper" else LEVEL_ONE_PLAY
        # Any other drill, or none: the session recorded with Neo.
        return RECORDED_PLAY

    def pause_two_target(self, state: RecordedState) -> list[Reply]:
        if self.mode != "two-target-loop":
            return TWO_TARGET_PAUSE_WITHOUT_LOOP
        return TWO_TARGET_PAUSE_AFTER_RESUME if state.resumed else TWO_TARGET_PAUSE


PAUSE_DROP_WINDOW = 0.3  # Firmware 1.2.11 drops Pause within ~0.3 s of a ball report.


def effective_count(count: int) -> int:
    """Firmware 1.2.11 feeds count - 1 balls for count >= 2, and 1 ball for count 1."""
    return count - 1 if count >= 2 else 1


def odd_status(report: bytes, ball: int) -> bytes:
    """The report as no Y1 was recorded sending it. Reading FFF2 still gives the plain one."""
    state, progress = report[:2], report[2:]
    if state == PAUSED:
        return state[:1]  # Cut off
    if state == IDLE:
        return state + b"\x28\x01"  # With progress left over
    if ball == 0:
        return state  # Without any progress
    return (
        report,
        progress + state,  # In another order
        report + bytes.fromhex("40 07 4a 02 6f 6b"),  # With a number and a text in unknown fields
        b"",
        b"",
    )[ball % 5]


class FeedTimingMachine:
    """One connection's machine in feed-timing mode.

    It feeds a ball every 1.4 s plus 0.2 s per timing step, faster than a real Y1 while still
    leaving room for the app's 1 s post-ball Pause guard. Its reports and firmware 1.2.11 quirks
    (N-1 balls for count >= 2, and lost Pause within 0.3 s of a ball) match the real machine.
    """

    def __init__(self):
        self.test_shot = False
        self.visits = []  # (count, timing) per visit of the loaded drill
        self.visit = self.ball = self.total = 0
        self.progress = None  # The progress fields of the last ball, which Pause and Resume repeat
        self.stale = None  # Progress to repeat in the first report after the next Play
        self.last_ball_at: float | None = None
        self.feeding = False

    def load(self, visits: list[tuple[int, int]]):
        self.test_shot = False
        self.visits = visits
        self.visit = self.ball = self.total = 0
        # A real Y1's first report after Play repeats where the previous run stopped (20 November capture).
        self.stale, self.progress = self.progress, None
        self.last_ball_at = None
        self.feeding = False

    def unload(self):
        self.test_shot = False
        self.visits = []
        self.last_ball_at = None
        self.feeding = False

    def report(self, state: bytes, progress: bytes | None = None) -> bytes:
        return state + (progress or self.progress or b"\x28" + encode_varint(len(self.visits)))

    def first_report(self) -> bytes:
        """The report sent as Play starts."""
        stale, self.stale = self.stale, None
        return self.report(FEEDING, stale)

    def feed_ball(self) -> bytes:
        """Feed a ball and report its visit, the balls fed since Play and those fed at this visit."""
        self.total += 1
        self.ball += 1
        visit = b"\x20" + encode_varint(self.visit) if self.visit else b""
        self.progress = (visit + b"\x28" + encode_varint(len(self.visits))
                         + b"\x30" + encode_varint(self.total) + b"\x38" + encode_varint(self.ball))
        if self.ball >= effective_count(self.visits[self.visit][0]):
            self.ball = 0
            self.visit = (self.visit + 1) % len(self.visits)
        return self.report(FEEDING)

    def time_to_next_ball(self) -> float:
        return 1.4 + 0.2 * self.visits[self.visit][1]


class FeedTimingReplies(Replies):
    """Accepts any drill and reports one ball at a time."""

    def __init__(self, device, clock=time.monotonic, mode="feed-timing"):
        super().__init__(device, mode)
        self.machines = WeakKeyDictionary()
        self.clock = clock
        self._side_tasks: set[asyncio.Task] = set()

    def read_status(self, connection):
        """The current status. Each simulated reconnect starts eight balls into an unknown drill."""
        if connection not in self.machines:
            if not self.mode.startswith("reconnect"):
                return IDLE
            machine = self.machines[connection] = FeedTimingMachine()
            machine.load([(6, 4)])
            for _ in range(8):
                machine.feed_ball()
            if self.mode == "reconnect-active":
                machine.feeding = True
                self.run(connection, self.feed(connection, machine))
        machine = self.machines[connection]
        if not machine.visits:
            return IDLE
        return machine.report(FEEDING if machine.feeding else PAUSED)

    async def notify(self, connection, channel: UUID, data: bytes):
        if self.mode == "odd-status" and channel == STATUS:
            machine = self.machines.get(connection)
            data = odd_status(data, machine.total if machine else 0)
            log.info("Odd status %s", data.hex(" ") or "(empty)")
        await super().notify(connection, channel, data)

    def send_one(self, connection, channel: UUID, data: bytes):
        """Send one notification without cancelling the running feed loop."""
        async def _notify():
            if channel in MODES[self.mode]:
                await self.notify(connection, channel, data)
                log.info("Replay %s -> %s", channel.to_hex_str(), data.hex(" ") or "(empty)")

        task = asyncio.create_task(_notify())
        self._side_tasks.add(task)
        task.add_done_callback(self._side_tasks.discard)

    def write(self, channel: UUID, connection, data: bytes):
        machine = self.machines.setdefault(connection, FeedTimingMachine())
        if channel == DRILL and data[:2] == DRILL_START:
            self.load(connection, machine, data)
            sequence = []
        elif channel == DRILL and data[:2] == TEST_SHOT_START:
            try:
                visits = drill_visits(data)
            except ValueError:
                refuse(channel, data)
            if machine.visits or connection in self.running or len(visits) != 1 or visits[0][0] != 1:
                refuse(channel, data)
            machine.load(visits)
            machine.test_shot = True
            sequence = []
        elif channel == COMMAND and data == PLAY and machine.test_shot:
            # Consume the single shot before replying so another Play cannot repeat it.
            test = self.machines.pop(connection)
            sequence = [
                Reply(0, STATUS, test.first_report()),
                Reply(test.time_to_next_ball(), STATUS, test.feed_ball()),
                Reply(0, STATUS, IDLE),
            ]
        elif channel == COMMAND and data == PLAY and machine.visits:
            machine.feeding = True
            self.run(connection, self.feed(connection, machine))
            log.info("Accepted feed timing Play")
            return
        elif channel == COMMAND and data == PAUSE:
            elapsed = None if machine.last_ball_at is None else self.clock() - machine.last_ball_at
            if machine.feeding and elapsed is not None and elapsed < PAUSE_DROP_WINDOW:
                # Firmware 1.2.11 acknowledges Pause with a Paused report repeating the just-fed ball,
                # but keeps feeding and reports Active again at the next ball.
                log.info(
                    "Accepted feed timing Pause %.3f s after ball (< %.1f s); reporting Paused but continuing to feed",
                    elapsed,
                    PAUSE_DROP_WINDOW,
                )
                self.send_one(connection, STATUS, machine.report(PAUSED))
                return
            machine.feeding = False
            sequence = [Reply(0, STATUS, machine.report(PAUSED))]
        elif channel == COMMAND and data == EXIT:
            machine.unload()
            sequence = [Reply(0, STATUS, IDLE)]
        else:
            refuse(channel, data)
        log.info("Accepted feed timing write to %s: %s", channel.to_hex_str(), data.hex(" "))
        self.start(connection, sequence)

    def load(self, connection, machine: FeedTimingMachine, data: bytes):
        try:
            visits = drill_visits(data)
        except ValueError:
            refuse(DRILL, data)
        machine.load(visits)
        if not visits:
            # A drill without visits unloads the previous one, which stops feeding.
            self.cancel(connection)
            refuse(DRILL, data)

    async def feed(self, connection, machine: FeedTimingMachine):
        try:
            await self.notify(connection, STATUS, machine.first_report())
            while True:
                await asyncio.sleep(machine.time_to_next_ball())
                if self.mode == "idle-active" and machine.total == 8:
                    log.info("Synthetic Idle before ball 9")
                    await self.notify(connection, STATUS, IDLE)
                    await asyncio.sleep(0.4)
                report = machine.feed_ball()
                machine.last_ball_at = self.clock()
                await self.notify(connection, STATUS, report)
                log.info("Ball %d -> %s", machine.total, report.hex(" "))
        finally:
            machine.feeding = False


def replies_for(device, mode: str) -> Replies:
    return FeedTimingReplies(device, mode=mode) if mode in FEED_MODES else RecordedReplies(device, mode)

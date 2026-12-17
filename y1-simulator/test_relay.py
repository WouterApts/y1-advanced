# /// script
# requires-python = ">=3.12"
# dependencies = ["bumble[android]==0.0.236"]
# ///
"""Tests for the relay's write modes, which decide what can start the real machine."""

import asyncio
import unittest
from types import SimpleNamespace
from unittest.mock import AsyncMock

from bumble import att
from y1_protocol import (
    ACKNOWLEDGE, ALERT, COMMAND, DRILL, EXIT, FEEDING, LEVEL_ONE_PROGRAM, PAUSE, PAUSED, PLAY, STATUS,
    TRAINING_SERVICE, TWO_TARGET_PROGRAM, UNKNOWN_WRITE,
)
from y1_relay import P, Relay, WriteGate

FASTER_TWO_TARGET = TWO_TARGET_PROGRAM.replace(bytes.fromhex("9a01"), bytes.fromhex("a801"))


class GateTest(unittest.TestCase):
    def assert_allowed(self, gate, uuid, value):
        self.assertTrue(gate.allows(uuid, value), f"{uuid} {value.hex()} should be forwarded")
        gate.forwarded(uuid, value)

    def assert_blocked(self, gate, uuid, value):
        self.assertFalse(gate.allows(uuid, value), f"{uuid} {value.hex()} should be blocked")

    def test_off_blocks_everything(self):
        gate = WriteGate("off")
        for uuid, value in [(DRILL, LEVEL_ONE_PROGRAM), (COMMAND, PLAY), (COMMAND, PAUSE), (ALERT, ACKNOWLEDGE)]:
            self.assert_blocked(gate, uuid, value)

    def test_live_forwards_training_writes_only(self):
        gate = WriteGate("live")
        for uuid, value in [(DRILL, b"\x18\x01"), (COMMAND, PLAY), (COMMAND, PLAY), (ALERT, b"\x18\x01")]:
            self.assert_allowed(gate, uuid, value)
        self.assert_blocked(gate, UNKNOWN_WRITE, PLAY)

    def test_level_one_plays_only_after_the_recorded_drill_was_accepted(self):
        gate = WriteGate("level-one")
        self.assert_blocked(gate, COMMAND, PLAY)
        self.assert_allowed(gate, DRILL, LEVEL_ONE_PROGRAM)
        self.assert_allowed(gate, COMMAND, PLAY)
        self.assert_allowed(gate, COMMAND, PAUSE)
        self.assert_allowed(gate, COMMAND, PLAY)
        self.assert_blocked(gate, DRILL, LEVEL_ONE_PROGRAM[:-1])
        self.assert_blocked(gate, COMMAND, PLAY)
        self.assert_allowed(gate, DRILL, LEVEL_ONE_PROGRAM)
        self.assert_allowed(gate, COMMAND, EXIT)
        self.assert_blocked(gate, COMMAND, PLAY)

    def test_level_one_acknowledges_alerts_only(self):
        gate = WriteGate("level-one")
        self.assert_allowed(gate, ALERT, ACKNOWLEDGE)
        self.assert_blocked(gate, ALERT, b"\x18\x01")

    def test_landing_check_allows_one_play_and_one_resume(self):
        gate = WriteGate("landing-check")
        self.assert_blocked(gate, DRILL, LEVEL_ONE_PROGRAM[:-1])
        self.assert_blocked(gate, COMMAND, PLAY)
        self.assert_allowed(gate, DRILL, LEVEL_ONE_PROGRAM)
        self.assert_allowed(gate, COMMAND, PLAY)
        self.assert_allowed(gate, COMMAND, PAUSE)
        self.assert_blocked(gate, COMMAND, PLAY)  # The machine has not reported Paused yet.
        gate.status(PAUSED + bytes.fromhex("28 03"))
        self.assert_allowed(gate, COMMAND, PLAY)
        gate.status(PAUSED + bytes.fromhex("28 03"))
        self.assert_blocked(gate, COMMAND, PLAY)
        self.assert_blocked(gate, DRILL, LEVEL_ONE_PROGRAM)
        self.assert_allowed(gate, COMMAND, PAUSE)
        self.assert_allowed(gate, COMMAND, EXIT)

    def test_landing_check_resume_needs_the_last_report_to_be_paused(self):
        gate = WriteGate("landing-check")
        self.assert_allowed(gate, DRILL, LEVEL_ONE_PROGRAM)
        self.assert_allowed(gate, COMMAND, PLAY)
        gate.status(PAUSED)
        gate.status(FEEDING)
        self.assert_blocked(gate, COMMAND, PLAY)

    def test_two_target_check_rejects_other_drills_and_changed_speeds(self):
        gate = WriteGate("two-target-check")
        self.assert_blocked(gate, DRILL, LEVEL_ONE_PROGRAM)
        self.assert_blocked(gate, DRILL, FASTER_TWO_TARGET)
        self.assert_blocked(gate, COMMAND, PLAY)
        self.assert_allowed(gate, DRILL, TWO_TARGET_PROGRAM)
        self.assert_allowed(gate, COMMAND, PLAY)
        self.assert_blocked(gate, COMMAND, PLAY)


class RelayTest(unittest.IsolatedAsyncioTestCase):
    """The gate's decisions, applied to writes through a mirrored characteristic."""

    def start(self, mode):
        self.machine = SimpleNamespace(write_value=AsyncMock())
        self.emulator = SimpleNamespace(notify_subscriber=AsyncMock())
        self.relay = Relay(self.emulator, self.machine, lambda *args, **kwargs: None, WriteGate(mode))

    async def write(self, uuid, value):
        remote = SimpleNamespace(uuid=uuid, properties=P.WRITE)
        await self.relay.mirror(TRAINING_SERVICE, remote).value.write(None, value)

    async def assert_blocked(self, uuid, value):
        before = self.machine.write_value.await_count
        with self.assertRaises(att.ATT_Error):
            await self.write(uuid, value)
        self.assertEqual(before, self.machine.write_value.await_count)

    async def test_failed_drill_write_disarms_play(self):
        self.start("level-one")
        await self.write(DRILL, LEVEL_ONE_PROGRAM)
        self.machine.write_value.side_effect = att.ATT_Error(att.ErrorCode.WRITE_NOT_PERMITTED)
        with self.assertRaises(att.ATT_Error):
            await self.write(DRILL, LEVEL_ONE_PROGRAM)
        self.machine.write_value.side_effect = None
        await self.assert_blocked(COMMAND, PLAY)

    async def test_paused_report_from_the_machine_allows_one_resume(self):
        self.start("landing-check")
        await self.write(DRILL, LEVEL_ONE_PROGRAM)
        await self.write(COMMAND, PLAY)
        await self.assert_blocked(COMMAND, PLAY)
        worker = asyncio.create_task(self.relay.forward_notifications())
        self.relay.notifications.put_nowait((None, STATUS, PAUSED))
        await asyncio.sleep(0)
        worker.cancel()
        await self.write(COMMAND, PLAY)
        await self.assert_blocked(COMMAND, PLAY)


if __name__ == "__main__":
    unittest.main()

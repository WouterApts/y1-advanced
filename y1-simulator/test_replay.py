# /// script
# requires-python = ">=3.12"
# dependencies = ["bumble[android]==0.0.236"]
# ///
"""Checks for the virtual Y1's feed-timing mode."""

import asyncio
import unittest
from unittest.mock import AsyncMock, Mock

from bumble import att
from replay import FeedTimingMachine, FeedTimingReplies, odd_status, replies_for
from y1_protocol import (
    COMMAND, DRILL, DRILL_START, EXIT, FEEDING, IDLE, PAUSE, PAUSED, PLAY, STATUS, TEST_SHOT_START, TWO_TARGET_PROGRAM,
    encode_varint,
)


def make_drill(*counts: int, timing: int = 3) -> bytes:
    """Build a minimal FFF5 drill packet with the given wire counts."""
    out = bytearray(DRILL_START)
    for count in counts:
        body = b"\x38" + encode_varint(count) + b"\x40" + encode_varint(timing)
        out += b"\x22" + encode_varint(len(body)) + body
    out += b"\x28\x00"
    return bytes(out)


class TestShotReplies(unittest.TestCase):
    def setUp(self):
        self.connection = Mock()
        self.replies = FeedTimingReplies(None)
        self.replies.start = Mock()

    def test_one_ball_returns_to_idle_without_loading_a_drill(self):
        packet = TEST_SHOT_START + bytes.fromhex("221218ce0120ce0128e01230e90f3801400148002800")
        self.replies.write(DRILL, self.connection, packet)
        self.replies.start.assert_called_once_with(self.connection, [])
        self.replies.start.reset_mock()
        self.replies.write(COMMAND, self.connection, PLAY)
        self.replies.start.assert_called_once()
        _, sequence = self.replies.start.call_args.args
        self.assertEqual([(r.channel, r.data) for r in sequence], [
            (STATUS, FEEDING + bytes.fromhex("2801")),
            (STATUS, FEEDING + bytes.fromhex("280130013801")),
            (STATUS, IDLE),
        ])
        with self.assertRaises(att.ATT_Error):
            self.replies.write(COMMAND, self.connection, PLAY)

    def test_rejects_empty_truncated_repeating_or_multiple_shots(self):
        for body in (b"", bytes.fromhex("220238"), bytes.fromhex("22023802"), TWO_TARGET_PROGRAM[2:]):
            with self.subTest(body=body), self.assertRaises(att.ATT_Error):
                self.replies.write(DRILL, self.connection, TEST_SHOT_START + body)
        self.replies.start.assert_not_called()


class FirmwareQuirkReplies(unittest.IsolatedAsyncioTestCase):
    async def test_reconnect_can_pause_and_exit_without_an_upload(self):
        for mode, state in [("reconnect-active", FEEDING), ("reconnect-paused", PAUSED)]:
            device = Mock()
            device.notify_subscriber = AsyncMock()
            replies = replies_for(device, mode)
            replies.characteristics[STATUS] = Mock()
            connection = Mock()
            self.assertEqual(replies.read_status(connection), state + bytes.fromhex("280130083803"))
            await asyncio.sleep(0)
            if state == FEEDING:
                replies.write(COMMAND, connection, PAUSE)
                await asyncio.sleep(0)
            self.assertTrue(replies.read_status(connection).startswith(PAUSED))
            replies.write(COMMAND, connection, EXIT)
            await asyncio.sleep(0)
            self.assertEqual(replies.read_status(connection), IDLE)

    async def test_idle_active_keeps_feeding_after_eight_balls(self):
        replies = replies_for(Mock(), "idle-active")
        machine = FeedTimingMachine()
        machine.load([(6, 4)])
        received = []

        async def record(_, channel, value):
            self.assertEqual(channel, STATUS)
            received.append(value)
            if machine.total == 9:
                raise asyncio.CancelledError

        replies.notify = record
        with unittest.mock.patch("replay.asyncio.sleep", new=AsyncMock()):
            with self.assertRaises(asyncio.CancelledError):
                await replies.feed(Mock(), machine)
        self.assertEqual(received[-3:], [FEEDING + bytes.fromhex("280130083803"), IDLE,
                                         FEEDING + bytes.fromhex("280130093804")])

    async def test_odd_status_changes_notifications_but_not_reads(self):
        device = Mock()
        device.notify_subscriber = AsyncMock()
        replies = replies_for(device, "odd-status")
        replies.characteristics[STATUS] = Mock()
        connection = Mock()
        self.assertEqual(replies.read_status(connection), IDLE)
        replies.write(DRILL, connection, make_drill(6))
        machine = replies.machines[connection]
        plain = [machine.feed_ball() for _ in range(5)]
        for ball, report in enumerate(plain, 1):
            machine.total = ball
            await replies.notify(connection, STATUS, report)
        sent = [call.args[2] for call in device.notify_subscriber.call_args_list]
        self.assertEqual(sent, [plain[0][2:] + FEEDING, plain[1] + bytes.fromhex("40074a026f6b"), b"", b"", plain[4]])
        self.assertEqual(replies.read_status(connection), PAUSED + plain[4][2:])
        self.assertEqual(odd_status(FEEDING + b"\x28\x01", 0), FEEDING)
        self.assertEqual(odd_status(PAUSED + b"\x28\x01", 3), b"\x18")
        self.assertEqual(odd_status(IDLE, 3), IDLE + b"\x28\x01")

    def test_visit_count_two_or_more_feeds_one_fewer_ball(self):
        raw = FeedTimingMachine()
        raw.load([(2, 3), (1, 3), (2, 3), (3, 5)])
        self.assertEqual([raw.feed_ball().hex(" ") for _ in range(6)], [
            "18 01 28 04 30 01 38 01",
            "18 01 20 01 28 04 30 02 38 01",
            "18 01 20 02 28 04 30 03 38 01",
            "18 01 20 03 28 04 30 04 38 01",
            "18 01 20 03 28 04 30 05 38 02",
            "18 01 28 04 30 06 38 01",
        ])

        compensated = FeedTimingMachine()
        compensated.load([(3, 3), (1, 3), (3, 3), (4, 5)])
        self.assertEqual([compensated.feed_ball().hex(" ") for _ in range(9)], [
            "18 01 28 04 30 01 38 01",
            "18 01 28 04 30 02 38 02",
            "18 01 20 01 28 04 30 03 38 01",
            "18 01 20 02 28 04 30 04 38 01",
            "18 01 20 02 28 04 30 05 38 02",
            "18 01 20 03 28 04 30 06 38 01",
            "18 01 20 03 28 04 30 07 38 02",
            "18 01 20 03 28 04 30 08 38 03",
            "18 01 28 04 30 09 38 01",
        ])

    async def test_pause_within_300ms_of_ball_reports_paused_then_keeps_feeding(self):
        now = [10.0]
        device = Mock()
        sent: list[bytes] = []

        async def notify(connection, char, data):
            sent.append(data)

        device.notify_subscriber = AsyncMock(side_effect=notify)
        replies = FeedTimingReplies(device, clock=lambda: now[0])
        replies.characteristics[STATUS] = Mock()
        connection = Mock()

        step_ball = asyncio.Event()
        real_sleep = asyncio.sleep

        async def wait_ball(_):
            await step_ball.wait()
            step_ball.clear()

        replies.write(DRILL, connection, make_drill(3, 1))
        with unittest.mock.patch("replay.asyncio.sleep", side_effect=wait_ball):
            replies.write(COMMAND, connection, PLAY)
            await real_sleep(0)
            self.assertEqual(sent[-1], FEEDING + bytes.fromhex("2802"))

            step_ball.set()
            await real_sleep(0)
            await real_sleep(0)
            self.assertEqual(sent[-1], FEEDING + bytes.fromhex("280230013801"))

            now[0] = 10.2
            replies.write(COMMAND, connection, PAUSE)
            await real_sleep(0)
            self.assertEqual(sent[-1], PAUSED + bytes.fromhex("280230013801"))
            self.assertIn(connection, replies.running)

            now[0] = 12.0
            step_ball.set()
            await real_sleep(0)
            await real_sleep(0)
            self.assertEqual(sent[-1], FEEDING + bytes.fromhex("280230023802"))

            now[0] = 13.0
            replies.write(COMMAND, connection, PAUSE)
            await real_sleep(0)
            await real_sleep(0)
            self.assertEqual(sent[-1], PAUSED + bytes.fromhex("280230023802"))
            self.assertNotIn(connection, replies.running)

            replies.write(COMMAND, connection, EXIT)
            await real_sleep(0)
            await real_sleep(0)
            self.assertEqual(sent[-1], IDLE)


if __name__ == "__main__":
    unittest.main()

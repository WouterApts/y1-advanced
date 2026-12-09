# /// script
# requires-python = ">=3.12"
# dependencies = ["bumble[android]==0.0.236"]
# ///
"""Advertise a virtual Y1 on the Android emulator's virtual Bluetooth radio (netsim).

It has the real machine's services and characteristics, in the same order, so they get the same
handles. Without --replay it refuses every write, as an idle machine that nobody may start.
"""

import argparse
import asyncio
import logging
from functools import partial
from weakref import WeakKeyDictionary

from bumble import att
from bumble.device import Device, DeviceConfiguration
from bumble.gatt import Characteristic, CharacteristicValue, Service
from bumble.hci import Address
from bumble.transport import open_transport
from replay import MODES, RECORDED_PLAY, replies_for
from y1_protocol import (
    ADVERTISED_SERVICE, ALERT, BATTERY_SERVICE, COMMAND, DEVICE_INFORMATION, DRILL, GENERIC_ATTRIBUTE, IDLE,
    NO_ALERT, STATUS, TRAINING_SERVICE, UNKNOWN_WRITE, advertising_data,
)

NAME = "NESP-5101"
ADDRESS = Address("C2:00:00:00:51:01")
P = Characteristic.Properties
# Battery levels a real Y1 reported in two recordings, read in order. The last one then repeats.
BATTERY_FIXTURES = {"01": [61] * 8 + [60] + [61] * 6, "02": [61] * 7}
log = logging.getLogger("y1")


def characteristic(uuid, properties, value=None, write=None):
    """A characteristic that answers reads with value (bytes, or a function of the connection).

    Without value, reads are refused. Without write, writes are refused.
    """
    label = uuid if isinstance(uuid, str) else uuid.to_hex_str()

    def read(connection):
        if value is None:
            raise att.ATT_Error(att.ErrorCode.READ_NOT_PERMITTED)
        result = value(connection) if callable(value) else value
        log.info("Read %s -> %s", label, result.hex(" ") or "(empty)")
        return result

    def refuse_write(connection, data):
        log.info("Unsupported write to %s (%d bytes)", label, len(data))
        raise att.ATT_Error(att.ErrorCode.WRITE_NOT_PERMITTED)

    permissions = Characteristic.READABLE if P.READ in properties else 0
    if write is not None:
        permissions |= Characteristic.WRITEABLE
    return Characteristic(uuid, properties, permissions, CharacteristicValue(read=read, write=write or refuse_write))


def configure_device(device, fixture, replay_mode=None, autoplay=None, battery=None):
    """Give device the Y1's services and the behaviour the options ask for."""
    replies = replies_for(device, replay_mode) if replay_mode else None
    # Autoplay only sends notifications. Writes are still refused unless there is a replay mode.
    notifier = replies or (replies_for(device, "full") if autoplay is not None else None)

    def training(uuid, properties, value=None):
        """A characteristic of the training service, wired to the replies."""
        write = partial(replies.write, uuid) if replies and P.WRITE in properties else None
        char = characteristic(uuid, properties, value, write)
        if notifier and P.NOTIFY in properties:
            notifier.characteristics[uuid] = char
        return char

    levels = [battery] if battery is not None else BATTERY_FIXTURES[fixture]
    next_level = WeakKeyDictionary()  # Connection -> index of the level it reads next

    def read_battery(connection):
        index = next_level.get(connection, 0)
        next_level[connection] = min(index + 1, len(levels) - 1)
        return levels[index].to_bytes(4, "little")

    # The services and attributes in the order of the captured Y1 firmware. Bumble adds Generic
    # Access in front, and a configuration descriptor to each characteristic that can notify or indicate.
    stream = P.WRITE | P.WRITE_WITHOUT_RESPONSE | P.NOTIFY | P.INDICATE
    device.add_services(
        [
            Service(
                GENERIC_ATTRIBUTE,
                [
                    characteristic("2A05", P.INDICATE),
                    characteristic("2B3A", P.READ, bytes(1)),
                    characteristic("2B29", P.READ | P.WRITE, bytes(1)),
                ],
            ),
            Service(BATTERY_SERVICE, [characteristic("2A19", P.READ, read_battery)]),
            Service(
                TRAINING_SERVICE,
                [
                    training(STATUS, P.READ | P.NOTIFY, IDLE),
                    training(ALERT, P.READ | P.WRITE | P.NOTIFY, NO_ALERT),
                    training(COMMAND, P.WRITE),
                    training(DRILL, P.WRITE),
                    characteristic(UNKNOWN_WRITE, P.WRITE),
                ],
            ),
            Service(ADVERTISED_SERVICE, [characteristic("8020", stream), characteristic("8022", stream)]),
            Service(
                DEVICE_INFORMATION,
                [
                    characteristic("2A24", P.READ, b"Y1"),  # Model number
                    characteristic("2A25", P.READ, b"SIM-5101"),  # Serial number, made up
                    characteristic("2A26", P.READ, b"1.2.11"),  # Firmware revision
                    characteristic("2A27", P.READ, b"1.0.0"),  # Hardware revision
                    characteristic("2A29", P.READ, b"Simulator"),  # Manufacturer, made up
                ],
            ),
        ]
    )
    device.gatt_server.max_mtu = 517

    def subscription_changed(bearer, char, notify, indicate):
        log.info("Subscription %s notify=%s indicate=%s", char.uuid, notify, indicate)
        if autoplay is not None and notify and char.uuid == ALERT:
            log.info("Autoplay in %.1f s", autoplay)
            notifier.start(bearer, [RECORDED_PLAY[0]._replace(delay=autoplay), *RECORDED_PLAY[1:]])

    def connected(connection):
        log.info("Connected")
        if notifier:
            connection.on("disconnection", lambda reason: notifier.cancel(connection))
        connection.on("disconnection", lambda reason: log.info("Disconnected (%s)", reason))

    device.gatt_server.on("characteristic_subscription", subscription_changed)
    device.on("connection", connected)


async def run(fixture, replay_mode=None, autoplay=None, battery=None):
    async with await open_transport("android-netsim") as radio:
        config = DeviceConfiguration(name=NAME, address=ADDRESS, gatt_service_enabled=False)
        device = Device.from_config_with_hci(config, radio.source, radio.sink)
        configure_device(device, fixture, replay_mode, autoplay, battery)
        await device.power_on()
        await device.start_advertising(advertising_data=advertising_data(NAME), auto_restart=True)
        log.info("Advertising %s on Android netsim, fixture %s", NAME, fixture)
        await radio.source.terminated


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--fixture", choices=BATTERY_FIXTURES, default="01", help="Recorded battery levels to report")
    parser.add_argument("--battery", type=int, metavar="PERCENT", help="Report this battery level instead")
    parser.add_argument("--replay", choices=MODES, help="Accept writes and answer them as this mode says")
    parser.add_argument(
        "--autoplay", type=float, metavar="SECONDS",
        help="After the app subscribes to FFF3, wait this long, then send a recorded feeding sequence",
    )
    args = parser.parse_args()
    logging.basicConfig(format="%(asctime)s %(message)s", level=logging.WARNING)
    log.setLevel(logging.INFO)
    try:
        asyncio.run(run(args.fixture, args.replay, args.autoplay, args.battery))
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()

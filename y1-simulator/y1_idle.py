# /// script
# requires-python = ">=3.12"
# dependencies = ["bumble[android]==0.0.236"]
# ///
"""Advertise a virtual Y1 on the Android emulator's virtual Bluetooth radio (netsim), or with --adapter on the
PC's own Bluetooth adapter, where a real phone or a Mac can find it.

It has the real machine's services and characteristics, in the same order, so they get the same
handles. Without --replay it refuses every write, as an idle machine that nobody may start.
"""

import argparse
import asyncio
import logging
import os
import subprocess
import sys
import time
from functools import partial
from weakref import WeakKeyDictionary

from bumble import att
from bumble.device import Device, DeviceConfiguration
from bumble.gatt import Characteristic, CharacteristicValue, Service
from bumble.hci import Address
from bumble.transport import open_transport
from replay import FEED_MODES, MODES, RECORDED_PLAY, replies_for
from y1_protocol import (
    ADVERTISED_SERVICE, ALERT, BATTERY_SERVICE, COMMAND, DEVICE_INFORMATION, DRILL, GENERIC_ATTRIBUTE, IDLE,
    NO_ALERT, STATUS, TRAINING_SERVICE, UNKNOWN_WRITE, advertising_data,
)

MODEL_DEFAULTS = {
    "Y1": ("NESP-5101", "C2:00:00:00:51:01", b"SIM-5101"),
    "Y1PB": ("NESP-5102", "C2:00:00:00:51:02", b"SIM-5102"),
}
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


def configure_device(device, fixture, replay_mode=None, autoplay=None, battery=None, model="Y1", serial=b"SIM-5101"):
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
                    training(STATUS, P.READ | P.NOTIFY,
                             replies.read_status if replay_mode in FEED_MODES else IDLE),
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
                    characteristic("2A24", P.READ, model.encode()),  # Model number (Y1 or Y1PB)
                    characteristic("2A25", P.READ, serial),  # Serial number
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


async def run(fixture, replay_mode=None, autoplay=None, battery=None, adapter=None, model="Y1", name=None, address=None):
    default_name, default_address, serial = MODEL_DEFAULTS[model]
    name = name or default_name
    address = Address(address or default_address)
    transport = f"android-netsim:name={name}" if adapter is None else f"hci-socket:{adapter}"
    async with await open_transport(transport) as radio:
        config = DeviceConfiguration(name=name, address=address, gatt_service_enabled=False)
        device = Device.from_config_with_hci(config, radio.source, radio.sink)
        configure_device(device, fixture, replay_mode, autoplay, battery, model, serial)
        await device.power_on()
        await device.start_advertising(advertising_data=advertising_data(name), auto_restart=True)
        where = "Android netsim" if adapter is None else f"adapter hci{adapter}"
        log.info("Advertising %s (%s, %s) on %s, fixture %s", name, model, address, where, fixture)
        await radio.source.terminated


def run_as_root() -> int:
    """Run this script again under sudo, with BlueZ off so that Bumble can have the adapter to itself."""
    # The HCI user channel needs root. Python -B keeps root-owned bytecode out of the user's cache.
    command = ["sudo", sys.executable, "-B", __file__, *sys.argv[1:]]
    was_on = adapter_powered()
    set_power(False)
    try:
        return subprocess.call(command)
    except KeyboardInterrupt:
        return 130
    finally:
        if was_on:
            time.sleep(1)
            set_power(True)


def adapter_powered() -> bool:
    out = subprocess.run(["bluetoothctl", "show"], capture_output=True, text=True, timeout=5).stdout
    return "Powered: yes" in out


def set_power(on: bool):
    subprocess.run(["bluetoothctl", "power", "on" if on else "off"], capture_output=True, timeout=10)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--fixture", choices=BATTERY_FIXTURES, default="01", help="Recorded battery levels to report")
    parser.add_argument("--battery", type=int, metavar="PERCENT", help="Report this battery level instead")
    parser.add_argument("--replay", choices=MODES, help="Accept writes and answer them as this mode says")
    parser.add_argument(
        "--autoplay", type=float, metavar="SECONDS",
        help="After the app subscribes to FFF3, wait this long, then send a recorded feeding sequence",
    )
    parser.add_argument(
        "--adapter", type=int, metavar="INDEX",
        help="Advertise on the PC's Bluetooth adapter hciINDEX instead of netsim. Asks for sudo and turns the "
             "PC's Bluetooth off while it runs",
    )
    parser.add_argument(
        "--model", choices=MODEL_DEFAULTS, default="Y1",
        help="The model number to report: Y1 for tennis and padel (NESP-5101), Y1PB for pickleball (NESP-5102)",
    )
    parser.add_argument("--name", help="Advertised BLE name (default: NESP-5101 for Y1, NESP-5102 for Y1PB)")
    parser.add_argument("--address", help="BLE address (default: C2:00:00:00:51:01 for Y1, C2:00:00:00:51:02 for Y1PB)")
    args = parser.parse_args()
    if args.adapter is not None and os.geteuid() != 0:
        sys.exit(run_as_root())
    logging.basicConfig(format="%(asctime)s %(message)s", level=logging.WARNING)
    log.setLevel(logging.INFO)
    try:
        asyncio.run(run(args.fixture, args.replay, args.autoplay, args.battery, args.adapter, args.model, args.name, args.address))
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()

# /// script
# requires-python = ">=3.12"
# dependencies = ["bumble[android]==0.0.236"]
# ///
"""Relay one Android emulator connection to a real Y1 through the PC's Bluetooth adapter.

The emulator sees a copy of the machine's services under the machine's name. Reads, battery
polling and subscriptions go through. Writes are refused unless a live mode allows them. Every
exchange is saved in captures/relay-<date>-<time>/.
"""

import argparse
import asyncio
import csv
import logging
import os
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

from bumble import att
from bumble.core import AdvertisingData
from bumble.device import Device, DeviceConfiguration, Peer
from bumble.gatt import Characteristic, CharacteristicValue, Service
from bumble.hci import Address
from bumble.snoop import BtSnooper
from bumble.transport import open_transport
from bumble.transport.android_netsim import find_grpc_port
from y1_protocol import (
    ACKNOWLEDGE, ALERT, BATTERY_SERVICE, COMMAND, DEVICE_INFORMATION, DRILL, EXIT, GENERIC_ACCESS,
    GENERIC_ATTRIBUTE, LEVEL_ONE_PROGRAM, NAME_PREFIX, PAUSE, PAUSED, PLAY, STATUS, TRAINING_SERVICE,
    TWO_TARGET_PROGRAM, advertising_data,
)

P = Characteristic.Properties
log = logging.getLogger("relay")
ROOT = Path(__file__).resolve().parent.parent

# Bumble supplies Generic Access itself, and the relay serves its own Generic Attribute.
LOCAL_SERVICES = {GENERIC_ACCESS, GENERIC_ATTRIBUTE}
# Reads and subscriptions here are passive and always relayed.
PASSIVE_SERVICES = {BATTERY_SERVICE, DEVICE_INFORMATION, TRAINING_SERVICE}
# The writes Neo has been seen to send. Only a live mode forwards them.
LIVE_WRITES = {COMMAND, ALERT, DRILL}

# Each write mode, and how the log describes it.
WRITE_MODES = {
    "off": "off",
    "live": "ON",
    "level-one": "level-one program only",
    "landing-check": "speed-1 landing check",
    "two-target-check": "two-target check (speeds 1 and 2)",
}


class WriteGate:
    """Decides which of the app's writes reach the machine.

    off: none. live: every write to FFF1, FFF3 and FFF5.
    level-one: only the recorded level-one drill, Play once the machine has accepted that drill,
    Pause, Exit and alert acknowledgements.
    landing-check and two-target-check: like level-one, with their own drill, and only one Play
    and one resume after the machine reports Paused. The drill cannot be loaded again after Play.
    """

    def __init__(self, mode: str = "off"):
        self.mode = mode
        self.live = mode != "off"
        self.drill = {
            "level-one": LEVEL_ONE_PROGRAM,
            "landing-check": LEVEL_ONE_PROGRAM,
            "two-target-check": TWO_TARGET_PROGRAM,
        }.get(mode)
        self.limit_plays = mode in ("landing-check", "two-target-check")
        self.drill_accepted = False
        self.plays = 0
        self.paused = False

    def allows(self, uuid, value: bytes) -> bool:
        """Whether to forward this write. Call it once per write: each Play it allows is counted."""
        if not self.live or uuid not in LIVE_WRITES:
            return False
        if self.drill is not None and not self.supervised_allows(uuid, value):
            return False
        if self.limit_plays and uuid == COMMAND and value == PLAY:
            if not (self.plays == 0 or (self.plays == 1 and self.paused)):
                return False
            self.plays += 1
            self.paused = False
        return True

    def supervised_allows(self, uuid, value: bytes) -> bool:
        if uuid == DRILL:
            # Any drill write disarms Play until the machine has accepted the expected drill.
            self.drill_accepted = False
            return value == self.drill and (not self.limit_plays or self.plays == 0)
        if uuid == COMMAND:
            return value in (EXIT, PAUSE) or (value == PLAY and self.drill_accepted)
        return value == ACKNOWLEDGE

    def forwarded(self, uuid, value: bytes):
        """Call after the machine has accepted a write."""
        if uuid == DRILL and self.drill is not None:
            self.drill_accepted = True
        if uuid == COMMAND and value == EXIT:
            self.drill_accepted = False

    def status(self, report: bytes):
        """Call with each status report the machine sends."""
        if self.limit_plays:
            self.paused = report.startswith(PAUSED)


class Relay:
    """Serves a copy of the machine's services to the emulator and passes operations through."""

    def __init__(self, emulator: Device, machine: Peer, record, gate: WriteGate):
        self.emulator = emulator
        self.machine = machine
        self.record = record
        self.gate = gate
        self.neo = None  # The app's connection to the copy
        self.remotes = {}  # Local characteristic -> (service UUID, the machine's characteristic)
        self.notifications = asyncio.Queue()
        self.write_lock = asyncio.Lock()
        self.finished = asyncio.Event()

    def mirror_services(self):
        services = [
            Service(GENERIC_ATTRIBUTE, [
                Characteristic("2A05", P.INDICATE, 0, b""),
                Characteristic("2B3A", P.READ, Characteristic.READABLE, bytes(1)),
                Characteristic("2B29", P.READ | P.WRITE, Characteristic.READABLE | Characteristic.WRITEABLE, bytes(1)),
            ])
        ]
        for service in self.machine.services:
            if service.uuid not in LOCAL_SERVICES:
                services.append(Service(service.uuid, [self.mirror(service.uuid, c) for c in service.characteristics]))
        self.emulator.add_services(services)
        self.emulator.gatt_server.max_mtu = 517

    def mirror(self, service_uuid, remote) -> Characteristic:
        """A local copy of one of the machine's characteristics."""

        async def read(connection):
            return await self.read(service_uuid, remote)

        async def write(connection, value):
            async with self.write_lock:
                await self.write(remote, value)

        permissions = 0
        if remote.properties & P.READ:
            permissions |= Characteristic.READABLE
        if remote.properties & (P.WRITE | P.WRITE_WITHOUT_RESPONSE):
            permissions |= Characteristic.WRITEABLE
        local = Characteristic(remote.uuid, remote.properties, permissions, CharacteristicValue(read=read, write=write))
        self.remotes[local] = (service_uuid, remote)
        return local

    async def read(self, service_uuid, remote) -> bytes:
        if service_uuid not in PASSIVE_SERVICES:
            self.record("neo->relay", "read", remote.uuid, result="blocked")
            raise att.ATT_Error(att.ErrorCode.READ_NOT_PERMITTED)
        try:
            value = await self.machine.read_value(remote)
        except att.ATT_Error as error:
            self.record("y1->neo", "read", remote.uuid, result=f"error 0x{error.error_code:02X}")
            raise att.ATT_Error(error.error_code) from error
        self.record("y1->neo", "read", remote.uuid, value)
        return value

    async def write(self, remote, value: bytes):
        if not self.gate.allows(remote.uuid, value):
            self.record("neo->relay", "write", remote.uuid, value, "blocked")
            raise att.ATT_Error(att.ErrorCode.WRITE_NOT_PERMITTED)
        self.record("neo->y1", "write", remote.uuid, value, "sent")
        try:
            await self.machine.write_value(remote, value, with_response=True)
        except att.ATT_Error as error:
            self.record("y1->neo", "write-resp", remote.uuid, result=f"error 0x{error.error_code:02X}")
            raise att.ATT_Error(error.error_code) from error
        self.record("y1->neo", "write-resp", remote.uuid)
        self.gate.forwarded(remote.uuid, value)

    def subscription_changed(self, bearer, local, notify, indicate):
        asyncio.create_task(self.subscribe(local, notify or indicate, notify))

    async def subscribe(self, local, enabled: bool, notify: bool):
        if local not in self.remotes:
            return  # One of the relay's own characteristics
        service_uuid, remote = self.remotes[local]
        if service_uuid not in PASSIVE_SERVICES:
            self.record("neo->relay", "subscribe", remote.uuid, result="blocked")
            return
        try:
            if enabled:
                await self.machine.subscribe(
                    remote,
                    lambda value: self.notifications.put_nowait((local, remote.uuid, value)),
                    prefer_notify=notify,
                )
            else:
                await self.machine.unsubscribe(remote)
            self.record("neo->y1", "subscribe" if enabled else "unsubscribe", remote.uuid)
        except att.ATT_Error as error:
            self.record("y1->neo", "subscribe", remote.uuid, result=f"error 0x{error.error_code:02X}")

    async def forward_notifications(self):
        # One worker keeps notifications in the order the machine sent them.
        while True:
            local, uuid, value = await self.notifications.get()
            if uuid == STATUS:
                self.gate.status(value)
            self.record("y1->neo", "notify", uuid, value)
            if self.neo is not None:
                await self.emulator.notify_subscriber(self.neo, local, value)

    async def serve(self, machine_connection, name: str):
        """Show the copy to the emulator and relay until either side disconnects."""
        self.mirror_services()
        self.emulator.gatt_server.on("characteristic_subscription", self.subscription_changed)
        gone = set()

        def ended(side, reason):
            gone.add(side)
            self.record(side, "disconnect", "-", result=str(reason))
            self.finished.set()

        def neo_connected(connection):
            self.neo = connection
            self.record("neo", "connect", "-")
            connection.on("disconnection", lambda reason: ended("neo", reason))

        self.emulator.on("connection", neo_connected)
        machine_connection.on("disconnection", lambda reason: ended("y1", reason))

        await self.emulator.power_on()
        await self.emulator.start_advertising(advertising_data=advertising_data(name))
        log.info("Advertising %s to the emulator as %s. Live writes: %s",
                 name, self.emulator.random_address, WRITE_MODES[self.gate.mode])
        worker = asyncio.create_task(self.forward_notifications())
        await self.finished.wait()
        worker.cancel()
        # Either side leaving ends the session, as a lost phone link would.
        if self.neo is not None and "neo" not in gone:
            await self.neo.disconnect()
        if "y1" not in gone:
            await machine_connection.disconnect()


class Capture:
    """The files of one relay run, in captures/relay-<date>-<time>/."""

    def __init__(self):
        self.folder = ROOT / "captures" / datetime.now().strftime("relay-%Y%m%d-%H%M%S")
        self.folder.mkdir(parents=True, exist_ok=True)
        owned(self.folder)
        handler = logging.FileHandler(self.folder / "relay.log")
        handler.setFormatter(logging.Formatter("%(asctime)s %(message)s"))
        log.addHandler(handler)
        self.exchange = open(self.folder / "exchange.tsv", "w", newline="")
        self.rows = csv.writer(self.exchange, delimiter="\t")
        self.rows.writerow(["epoch", "direction", "operation", "uuid", "value_hex", "result"])
        self.machine_snoop = open(self.folder / "y1-side.btsnoop", "wb")
        self.emulator_snoop = open(self.folder / "emulator-side.btsnoop", "wb")

    def __call__(self, direction, operation, uuid, value=b"", result="ok"):
        """Record one relayed operation."""
        self.rows.writerow([f"{time.time():.6f}", direction, operation, str(uuid), value.hex(), result])
        self.exchange.flush()
        log.info("%-14s %-11s %s %s %s", direction, operation, uuid, value.hex(" ") or "-", result)

    def close(self):
        for file in (self.machine_snoop, self.emulator_snoop, self.exchange):
            file.close()
        for path in self.folder.iterdir():
            owned(path)
        log.info("Session saved in %s", self.folder)


def owned(path: Path) -> Path:
    # Running under sudo: hand files back to the user who started the relay.
    uid, gid = os.environ.get("SUDO_UID"), os.environ.get("SUDO_GID")
    if uid and gid:
        os.chown(path, int(uid), int(gid))
    return path


async def find_machine(device: Device, name: str | None, timeout: float):
    """The address and name of the machine called name, or of the first Y1 seen."""
    found = asyncio.get_running_loop().create_future()

    def seen(advertisement):
        local_name = advertisement.data.get(AdvertisingData.COMPLETE_LOCAL_NAME)
        if isinstance(local_name, bytes):
            local_name = local_name.decode(errors="replace")
        if not local_name or found.done():
            return
        if local_name == name or (not name and local_name.startswith(NAME_PREFIX)):
            found.set_result((advertisement.address, local_name))

    device.on("advertisement", seen)
    await device.start_scanning(filter_duplicates=True)
    try:
        return await asyncio.wait_for(found, timeout)
    finally:
        await device.stop_scanning()


async def run(args):
    capture = Capture()
    try:
        async with await open_transport(f"hci-socket:{args.adapter}") as radio:
            central = Device.from_config_with_hci(DeviceConfiguration(name="Y1 relay"), radio.source, radio.sink)
            central.host.snooper = BtSnooper(capture.machine_snoop)
            await central.power_on()
            log.info("Scanning for %s", args.name or NAME_PREFIX + "*")
            address, name = await find_machine(central, args.name, 20)
            log.info("Found %s at %s", name, address)
            connection = await central.connect(address)
            machine = Peer(connection)
            await machine.request_mtu(517)
            await machine.discover_all()
            log.info("Connected to %s and read its GATT table", name)

            async with await open_transport(f"android-netsim:localhost:{args.netsim_port}") as netsim:
                # A fixed random static address per machine, so the app sees the same relay each run.
                virtual = Address("C2:00:00:" + str(address)[9:17])
                config = DeviceConfiguration(name=name, address=virtual, gatt_service_enabled=False)
                emulator = Device.from_config_with_hci(config, netsim.source, netsim.sink)
                emulator.host.snooper = BtSnooper(capture.emulator_snoop)
                await Relay(emulator, machine, capture, WriteGate(args.mode)).serve(connection, name)
    finally:
        capture.close()


def confirm_live(mode: str):
    """Warn about a live mode and exit unless the user types LIVE."""
    print("LIVE: Neo's training commands will reach the real Y1 and can start it.")
    if mode in ("landing-check", "two-target-check"):
        speeds = "speeds 1 and 2" if mode == "two-target-check" else "speed 1"
        print(f"Loaded court test: {speeds}, one Play and one resume. Each can feed until paused.")
        print("Keep the lane clear. Operator at the app, physical stop accessible.")
    else:
        print("Empty hopper, clear launch path, someone at the power switch.")
    if input("Type LIVE to continue: ").strip() != "LIVE":
        sys.exit("Cancelled.")


def adapter_powered() -> bool:
    out = subprocess.run(["bluetoothctl", "show"], capture_output=True, text=True, timeout=5).stdout
    return "Powered: yes" in out


def set_power(on: bool):
    subprocess.run(["bluetoothctl", "power", "on" if on else "off"], capture_output=True, timeout=10)


def run_as_root(mode: str) -> int:
    """Run this script again under sudo, with the PC's Bluetooth turned off while it runs."""
    port = find_grpc_port(0)
    if not port:
        sys.exit("Android emulator not found. Start an emulator first.")
    if mode != "off":
        confirm_live(mode)
    # The HCI user channel needs root. Python -B keeps root-owned bytecode out of the user's cache.
    command = ["sudo", sys.executable, "-B", __file__, *sys.argv[1:], "--netsim-port", str(port)]
    was_on = adapter_powered()
    set_power(False)  # BlueZ must release the adapter before Bumble can open it.
    try:
        return subprocess.call(command)
    except KeyboardInterrupt:
        return 130
    finally:
        if was_on:
            time.sleep(1)
            set_power(True)


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--name", help="Exact advertised name, such as NESP-5101. Default: the first NESP-* found")
    parser.add_argument("--adapter", type=int, default=0, help="Host adapter index (hci0 = 0)")
    writes = parser.add_mutually_exclusive_group()
    writes.add_argument("--live", dest="mode", action="store_const", const="live",
                        help="Relay writes to FFF1, FFF3 and FFF5. These can start the machine")
    writes.add_argument("--level-one", dest="mode", action="store_const", const="level-one",
                        help="Limit live control to the recorded speed-1 program (3, 4, 3)")
    writes.add_argument("--landing-check", dest="mode", action="store_const", const="landing-check",
                        help="Supervised on-court 3-4-3 test at speed 1, one Play and one resume")
    writes.add_argument("--two-target-check", dest="mode", action="store_const", const="two-target-check",
                        help="Supervised 3-4 test at speeds 1 and 2, one Play and one resume")
    parser.set_defaults(mode="off")
    parser.add_argument("--netsim-port", type=int, help=argparse.SUPPRESS)
    return parser.parse_args()


def main():
    args = parse_args()
    logging.basicConfig(format="%(asctime)s %(message)s", level=logging.WARNING)
    log.setLevel(logging.INFO)
    if os.geteuid() != 0:
        sys.exit(run_as_root(args.mode))
    try:
        asyncio.run(run(args))
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()

"""What the scripts in this folder know about the Y1's Bluetooth protocol.

PROTOCOL.md explains each value. All UUIDs are 16-bit UUIDs on the Bluetooth base UUID.
"""

from bumble.core import UUID, AdvertisingData

NAME_PREFIX = "NESP-"

GENERIC_ACCESS = UUID("1800")
GENERIC_ATTRIBUTE = UUID("1801")
DEVICE_INFORMATION = UUID("180A")
BATTERY_SERVICE = UUID("180F")
# The service the Y1 advertises. What its characteristics do is unknown.
ADVERTISED_SERVICE = UUID("8018")

# The training service and its characteristics.
TRAINING_SERVICE = UUID("FFF0")
COMMAND = UUID("FFF1")  # Playback commands
STATUS = UUID("FFF2")  # Status reports
ALERT = UUID("FFF3")  # Alerts, and acknowledging them
UNKNOWN_WRITE = UUID("FFF4")  # Never written
DRILL = UUID("FFF5")  # The drill packet

# Playback commands, written to COMMAND.
PLAY = bytes.fromhex("18 01")
EXIT = bytes.fromhex("18 02")
PAUSE = bytes.fromhex("18 03")

# Status reports start with the machine's state.
FEEDING = bytes.fromhex("18 01")
PAUSED = bytes.fromhex("18 02")
IDLE = bytes.fromhex("18 03")

# Alerts, and the value that acknowledges one.
NO_BALL = bytes.fromhex("18 01")
NO_ALERT = b""
ACKNOWLEDGE = bytes.fromhex("18 00")

# A drill packet starts with this. A single test shot starts with 18 00 instead.
DRILL_START = bytes.fromhex("18 01")
SHOT_TAG = 0x22
COUNT_TAG = 0x38
TIMING_TAG = 0x40

# Drill packets Neo 2.3.2 sent in recorded sessions. The relay's supervised modes forward only these.
# Points 3, 4, 3, all at speed 1, with counts 1, 1, 3.
LEVEL_ONE_PROGRAM = bytes.fromhex(
    "1801221218930120930128b41030a113380140074800"
    "221218930120930128ba0e30a113380140074800"
    "221218930120930128b41030a1133803400748002800"
)
# Points 3 and 4 at speeds 1 and 2, both with feed 3.
TWO_TARGET_PROGRAM = bytes.fromhex(
    "1801221218930120930128b41030a113380140074800"
    "2212189a01209a0128ba0e30a1133802400748002800"
)


def encode_varint(value: int) -> bytes:
    """A Protocol Buffers varint: 7 bits per byte, low bits first."""
    out = bytearray()
    while value >= 0x80:
        out.append(value & 0x7F | 0x80)
        value >>= 7
    out.append(value)
    return bytes(out)


def drill_visits(packet: bytes) -> list[tuple[int, int]]:
    """Each visit's ball count and timing step in a drill packet.

    The simulator treats a visit without a count as 1 ball, and one without a timing as step 5.
    Raises ValueError if the packet ends in the middle of a field.
    """
    position = 2  # After DRILL_START

    def next_byte():
        nonlocal position
        if position >= len(packet):
            raise ValueError("Drill packet ends in the middle of a field")
        position += 1
        return packet[position - 1]

    def varint():
        value = shift = 0
        while True:
            byte = next_byte()
            value |= (byte & 0x7F) << shift
            shift += 7
            if byte < 0x80:
                return value

    visits = []
    while position < len(packet) and packet[position] == SHOT_TAG:
        position += 1
        end = varint() + position
        fields = {}
        while position < end:
            tag = next_byte()
            fields[tag] = varint()
        visits.append((fields.get(COUNT_TAG, 1), fields.get(TIMING_TAG, 5)))
    return visits


def advertising_data(name: str) -> bytes:
    """An advertisement with the name and the service UUID a real Y1 advertises."""
    return bytes(
        AdvertisingData(
            [
                (AdvertisingData.FLAGS, b"\x06"),
                (AdvertisingData.COMPLETE_LIST_OF_16_BIT_SERVICE_CLASS_UUIDS, ADVERTISED_SERVICE.to_bytes()),
                (AdvertisingData.COMPLETE_LOCAL_NAME, name.encode()),
            ]
        )
    )

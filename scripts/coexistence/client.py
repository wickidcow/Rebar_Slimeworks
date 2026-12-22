"""Minimal Paper 26.3 protocol 777 player for the private loopback fixture."""
import io
import re
import socket
import struct
import sys
import time
import uuid

HOST, PORT = "127.0.0.1", 25887
PLAYER = "SWLabPlayer"
PLAYER_ID = uuid.UUID("1e47c8fa-bcf0-3ab7-be98-c7d99d00827b")


def varint(n):
    return bytes([n]) if n < 128 else bytes([128 | (n & 127)]) + varint(n >> 7)


def string(text):
    data = text.encode()
    return varint(len(data)) + data


def number(stream):
    value = 0
    for i in range(5):
        b = stream.read(1)
        if not b:
            raise EOFError
        value |= (b[0] & 127) << (7 * i)
        if b[0] < 128:
            return value
    raise ValueError("invalid VarInt")


PEER = "SWLabPeer"
PEER_ID = uuid.UUID("ac53b321-a9f5-30cf-9f68-c560fbbfc429")


def play(sock):
    def send(packet, data=b""):
        body = varint(packet) + data
        sock.sendall(varint(len(body)) + body)

    send(0, varint(777) + string(HOST) + struct.pack(">H", PORT) + varint(2))
    frames = sys.argv[-1] == "--frames"
    role = sys.argv[2:-1] if frames else sys.argv[2:]
    peer = role in (["peer"], ["cap"], ["slot8"])
    send(0, string(PEER if peer else PLAYER) + (PEER_ID if peer else PLAYER_ID).bytes)
    state = "login"
    opened = None
    with sock.makefile("rb") as stream:
        while True:
            size = number(stream)
            if not 0 < size < 8388608:
                raise ValueError("bad frame length")
            frame = io.BytesIO(stream.read(size))
            packet = number(frame)
            body = frame.read()
            if state == "login":
                if packet == 2:
                    send(3)
                    state = "configuration"
                elif packet == 5:
                    send(4, body + b"\0")
                else:
                    raise ValueError("unexpected login response", packet)
            elif state == "configuration":
                if packet == 15:
                    send(7, b"\0")  # No cached registries
                elif packet in (4, 5):
                    send(packet, body)
                elif packet == 3:
                    send(3)
                    state = "play"
                elif packet == 0:
                    send(1, body + b"\0")
                elif packet == 2:
                    raise ValueError(body)
            elif packet == 89 and frames:  # Action bar
                # Only the isolated stock fixture sends this literal NBT text.
                if body[:1] == b"\x08" and len(body) >= 3 and int.from_bytes(body[1:3], "big") == len(body) - 3:
                    cue = re.fullmatch(rb"sw-frame-([0-9]{1,9})", body[3:])
                    if cue:
                        frames = False  # One attempt per recovery connection.
                        send(54, struct.pack(">h", 7))  # Select the transfer hotbar slot
                        send(26, varint(int(cue[1])) + bytes(3))  # Main hand, centre, no sneak
            elif packet == 60:  # Open screen
                opened = number(io.BytesIO(body))
            elif packet == 18 and opened is not None:  # Initial container contents
                payload = io.BytesIO(body)
                menu, revision = number(payload), number(payload)
                if menu == opened and number(payload) == 45:
                    # Peer attempts to take output while the first player takes the capacitor.
                    slot = 1 if role == ["peer"] else 8
                    # Send no predicted slot changes. The fixture checks authoritative state.
                    send(18, varint(menu) + varint(revision) + struct.pack(">hB", slot, 7)
                         + varint(2) + varint(0) + bytes([0]))
                    opened = None  # Never repeat on resync.
            elif packet == 45:
                send(28, body)  # Keep alive
            elif packet == 62:
                send(45, body)  # Pong
            elif packet == 11:
                send(11, struct.pack(">f", 12))
            elif packet == 73:
                pos = io.BytesIO(body)
                teleport = number(pos)
                xyz = struct.unpack(">ddd", pos.read(24))
                send(0, varint(teleport) + struct.pack(">dddff", *xyz, 0, 0))
                send(44)
                if sys.argv[1:] == ["machine"] and xyz == (14.5, 110, 8.5):
                    time.sleep(0.5)
                    send(43, bytes([32]))  # Sneak
                    time.sleep(0.3)
                    block = struct.pack(">Q", 15 << 38 | 8 << 12 | 109)
                    hit = struct.pack(">fff??", 0.5, 1, 0.5, False, False)
                    send(66, varint(0) + block + varint(1) + hit + varint(1))
                    print("Generator click sent", flush=True)
            elif packet == 32:
                if b"Server closed" in body:
                    return
                raise ValueError(body)


if __name__ == "__main__":
    with socket.create_connection((HOST, PORT), 15) as connection:
        try:
            play(connection)
        except (EOFError, ConnectionResetError):
            pass  # Controller checks server-side assertions and termination.

"""Check the isolated frame challenge without opening any connections."""
import io
import struct
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from coexistence import client


def packet(code, payload=b""):
    return client.varint(len(payload) + 1) + bytes([code]) + payload


def cue(text):
    return packet(89, b"\x08" + struct.pack(">H", len(text)) + text)


class FrameClientTests(unittest.TestCase):
    def exchange(self, args, incoming):
        sock = Mock()
        sock.makefile.return_value = io.BytesIO(
            packet(2) + packet(3) + incoming + packet(32, b"Server closed"))
        with patch.object(sys, "argv", ["client.py", "verify", *args]):
            client.play(sock)
        return [call.args[0] for call in sock.sendall.call_args_list]

    def test_both_roles_select_slot_seven_and_interact_once(self):
        for args, user in (([], client.PLAYER), (["peer"], client.PEER)):
            sent = self.exchange([*args, "--frames"], cue(b"sw-frame-300") + cue(b"sw-frame-301"))
            self.assertIn(client.string(user), sent[1])
            self.assertEqual(sent[4:], [
                packet(54, b"\x00\x07"), packet(26, b"\xac\x02\x00\x00\x00")])

    def test_non_stock_clients_ignore_the_probe(self):
        for args in ([], ["peer"], ["cap"]):
            self.assertEqual(self.exchange(args, cue(b"sw-frame-7")), self.exchange(args, b""))

    def test_malformed_cues_do_not_spend_the_attempt(self):
        args = ["peer", "--frames"]
        invalid = (cue(b"hello sw-frame-7") + cue(b"sw-frame--1") + cue(b"sw-frame-7x")
                   + packet(89, b"\x08\x00\x01sw-frame-9") + packet(89, b""))
        self.assertEqual(self.exchange(args, invalid), self.exchange(args, b""))
        valid = cue(b"sw-frame-8")
        self.assertEqual(self.exchange(args, invalid + valid), self.exchange(args, valid))

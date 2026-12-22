"""Check the isolated protocol client and stopped-server evidence without a connection."""
import io
import struct
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from coexistence import client, run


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
        for args in ([], ["peer"], ["cap"], ["slot8"]):
            self.assertEqual(self.exchange(args, cue(b"sw-frame-7")), self.exchange(args, b""))

    def test_malformed_cues_do_not_spend_the_attempt(self):
        args = ["peer", "--frames"]
        invalid = (cue(b"hello sw-frame-7") + cue(b"sw-frame--1") + cue(b"sw-frame-7x")
                   + packet(89, b"\x08\x00\x01sw-frame-9") + packet(89, b""))
        self.assertEqual(self.exchange(args, invalid), self.exchange(args, b""))
        valid = cue(b"sw-frame-8")
        self.assertEqual(self.exchange(args, invalid + valid), self.exchange(args, valid))

    def test_stock_slot_eight_keeps_the_peer_identity_and_hotbar(self):
        incoming = packet(60, bytes([4])) + packet(18, bytes([4, 2, 45]))
        for role, slot in (("peer", 1), ("slot8", 8), ("cap", 8)):
            sent = self.exchange([role], incoming)
            self.assertIn(client.string(client.PEER), sent[1])
            self.assertEqual(sent[4:], [packet(18, bytes([4, 2, 0, slot, 7, 2, 0, 0]))])


class RecoveryEvidenceTests(unittest.TestCase):
    def test_zero_split_requires_correct_direction_slot_and_actual_settlement(self):
        lines = ["[WorkshopCheck] HANDOFF restored slot=8 deposit=true state=RETURN_ESCROW",
                 "[WorkshopCheck] HANDOFF settled held=false"]
        run.check_recovery(lines, "reconcile", "player", True, 8)
        for save, deposit, slot in (("player", False, 8), ("world", True, 8), ("player", True, 1)):
            with self.assertRaises(RuntimeError):
                run.check_recovery(lines, "reconcile", save, deposit, slot)
        for bad in (lines[:1], lines * 2, lines[::-1], [lines[0], lines[1].replace("false", "true")]):
            with self.assertRaises(RuntimeError):
                run.check_recovery(bad, "reconcile", "player", True, 8)

    def test_quarantine_requires_exact_unsettled_counts(self):
        lines = ["[WorkshopCheck] HANDOFF restored slot=1 deposit=false state=QUARANTINE",
                 "[WorkshopCheck] STOCK quarantine held=true tray=true"]
        run.check_recovery(lines, "verify", "player", False, 1, stopped_write=True)
        with self.assertRaises(RuntimeError):
            run.check_recovery(lines, "verify", "world", False, 1, stopped_write=True)
        with self.assertRaises(RuntimeError):
            run.check_recovery(lines, "verify", "player", False, 1)


class CheckpointEvidenceTests(unittest.TestCase):
    player = "[WorkshopCheck] HANDOFF saved=player tick=100"
    world = "[WorkshopCheck] HANDOFF saved=world tick=110"
    gap = "[WorkshopCheck] HANDOFF gap tick=110"

    def test_two_owner_orders_and_single_saves(self):
        for reverse in (False, True):
            first, second = ("world", "player") if reverse else ("player", "world")
            lines = [self.player.replace("player", first), self.gap, self.world.replace("world", second)]
            run.check_checkpoint(lines, "both", reverse)
            run.check_checkpoint(lines[:2], first, False)
            with self.assertRaises(RuntimeError):
                run.check_checkpoint(lines, "both", not reverse)
            with self.assertRaises(RuntimeError):
                run.check_checkpoint(lines, first, False)

    def test_missing_duplicate_early_and_malformed_markers_fail(self):
        for gap in ([], [self.gap] * 2, [self.gap.replace("110", "109")], [self.gap + " extra"]):
            with self.assertRaises(RuntimeError):
                run.check_checkpoint([self.player, *gap, self.world], "both", False)
        for last in ([], [self.world] * 2, [self.world.replace("110", "109")]):
            with self.assertRaises(RuntimeError):
                run.check_checkpoint([self.player, self.gap, *last], "both", False)

    def test_world_first_is_exclusive_to_two_owner_duo_runs(self):
        for duo, save in ((False, "both"), (True, "player"), (True, "world")):
            with self.assertRaisesRegex(ValueError, "--world-first"):
                run.run(None, None, None, duo=duo, save=save, world_first=True)

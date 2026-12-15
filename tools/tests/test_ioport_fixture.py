import gzip
import hashlib
import json
import os
from pathlib import Path
import runpy
import tempfile
import unittest
from unittest.mock import patch
import uuid

prepare_ioport = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'testlab' / 'profile.py'))['prepare_ioport']


class IOPortFixtureTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        parent = Path(temp.name).resolve()
        run_id = str(uuid.uuid4())
        self.world = parent / ('MiaoHost-' + run_id)
        self.world.mkdir()
        self.marker = self.world / '.miaotest-host-owner.json'
        self.owner = {'runId': run_id, 'parent': str(parent)}
        self.marker.write_text(json.dumps(self.owner), encoding='utf-8')
        env = patch.dict(os.environ)
        env.start()
        self.addCleanup(env.stop)
        self.overrides = ('GTIT_TESTLAB_INFINITY_RESTORED_BACKUP', 'GTIT_TESTLAB_INFINITY_BACKUP_DIRECTORY')
        for key in self.overrides:
            os.environ.pop(key, None)

    def test_seed_once_with_three_channels(self):
        digest = prepare_ioport(self.world)
        path = self.world / 'data' / 'GTIT_InfinityCellStorage.dat'
        payload = path.read_bytes()
        self.assertEqual(digest, hashlib.sha256(payload).hexdigest())
        nbt = gzip.decompress(payload)
        self.assertEqual(3, nbt.count(b'a23f1234-0000-0000-0000-000000000001'))
        for key in (b'diskdata', b'fluid_disklist', b'disklist_v2', b'water', b'essentia', b'aer'):
            self.assertIn(key, nbt)
        with self.assertRaises(ValueError):
            prepare_ioport(self.world)
        self.assertEqual(payload, path.read_bytes())

    def test_rejects_backup_overrides_and_existing_world(self):
        for key in self.overrides:
            with patch.dict(os.environ, {key: 'true'}), self.assertRaises(ValueError):
                prepare_ioport(self.world)
        (self.world / 'level.dat').touch()
        with self.assertRaises(ValueError):
            prepare_ioport(self.world)
        self.assertFalse((self.world / 'data').exists())

    def test_rejects_unowned_world(self):
        for invalid in ({'runId': str(uuid.uuid4())}, {'parent': str(self.world)}):
            self.marker.write_text(json.dumps({**self.owner, **invalid}), encoding='utf-8')
            with self.assertRaises(ValueError):
                prepare_ioport(self.world)
        self.marker.unlink()
        with self.assertRaises(ValueError):
            prepare_ioport(self.world)
        self.assertFalse((self.world / 'data').exists())

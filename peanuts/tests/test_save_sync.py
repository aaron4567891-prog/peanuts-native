"""Save sync (android/app/src/main/java/dev/peanuts/sync, peanuts-docs/development/SAVE-SYNC.md) on the JVM: javac compiles SaveMerge, SaveUnits and upstream's SaveStore
with android/app/src/jvmtest's SaveSyncJvmTest. Checks the decision table, the ports, the unit mapping (title ID <-> the game's save folder), push and pull in
Eden's layout with both backups, a conflict, the restore journal, a save held in this process, a save held by another process (a running game), and that
SaveMerge.hash is SaveMerge.kt's rule (computed here from that rule) so Duet Plus and Calamansi agree with Peanuts on a save's hash. Skipped without a JDK."""
import hashlib
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / 'android/app/src/main/java'
TEST = REPO / 'android/app/src/jvmtest/java/dev/peanuts/sync/SaveSyncJvmTest.java'
ZA = '0100F43008C44000'


def kt_hash(unit: Path):
    """SaveMerge.kt's hash: files (not under a Syncthing name) sorted by path; per file its '/'-separated relative path, 0, its bytes, 0; SHA-256 hex;
    None when every file is empty (or there is none)"""
    files = sorted((p for p in unit.rglob('*') if p.is_file() and not any(n.startswith(('.st', '~syncthing~', '.syncthing.')) or '.sync-conflict-' in n
                                                                           for n in p.relative_to(unit).parts)), key=lambda p: str(p))
    if all(p.stat().st_size == 0 for p in files):
        return None
    md = hashlib.sha256()
    for p in files:
        md.update(p.relative_to(unit).as_posix().encode() + b'\0' + p.read_bytes() + b'\0')
    return md.hexdigest()


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class SaveSyncTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.classes = Path(cls.tmp.name) / 'classes'
        subprocess.run(['javac', '-Xlint:all,-try', '-Werror', '-d', str(cls.classes), str(SRC / 'dev/nxnative/android/SaveStore.java'),
                        str(SRC / 'dev/peanuts/sync/SaveMerge.java'), str(SRC / 'dev/peanuts/sync/SaveUnits.java'), str(TEST)],
                       check=True, capture_output=True, text=True)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def java(self, *args, **kw):
        return subprocess.run(['java', '-cp', str(self.classes), 'dev.peanuts.sync.SaveSyncJvmTest', *map(str, args)], capture_output=True, text=True, **kw)

    def test_sync(self):
        with tempfile.TemporaryDirectory() as d:
            r = self.java('check', d)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            self.assertIn('ok', r.stdout)

    def test_hash_is_savemerge_kt(self):
        with tempfile.TemporaryDirectory() as d:
            u = Path(d) / ZA
            (u / 'sub').mkdir(parents=True)
            (u / 'main').write_bytes(bytes(range(256)) * 9)
            (u / 'sub/b.bin').write_bytes(b'x')
            (u / 'empty').write_bytes(b'')
            (u / '.stfolder').mkdir()
            (u / '.stfolder/x').write_bytes(b'not part of the save')
            (u / 'main.sync-conflict-20261117-1').write_bytes(b'not part of the save')
            r = self.java('hash', u)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(r.stdout.strip(), kt_hash(u))
            e = Path(d) / 'empty'
            e.mkdir()
            (e / 'main').write_bytes(b'')
            self.assertEqual(self.java('hash', e).stdout.strip(), 'null')   # an empty save is no save

    def test_save_held_by_a_running_game(self):
        with tempfile.TemporaryDirectory() as d:
            za, hub = Path(d) / 'app/saves' / ZA, Path(d) / 'hub/switch' / ZA
            za.mkdir(parents=True); hub.mkdir(parents=True)
            (za / 'main').write_text('game is writing'); (hub / 'main').write_text('hub newer')
            game = subprocess.Popen(['java', '-cp', str(self.classes), 'dev.peanuts.sync.SaveSyncJvmTest', 'hold', str(za)], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
            try:
                self.assertEqual(game.stdout.readline().strip(), 'held')
                r = self.java('locked', d)
                self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            finally:
                game.stdin.close()
                game.wait(30)


if __name__ == '__main__':
    unittest.main()

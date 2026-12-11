"""Every game's save in the system file picker (issue #1790): SavesProvider, a DocumentsProvider, shows the save folders (the game's, its device save, the other
users') so another app opens and saves them through the picker, granted once for every game. On the JVM (SaveDocsJvmTest with SaveStore, UserSaveDirs and
SaveDocs): what is listed (never .lock, .work or the journal beside a save), the ids (by title ID, checked to stay inside their save), and a write (a copy beside
the save, swapped in on a clean close, deleted on a failed one, refused while the game runs or another app writes that save; a stop before or after the swap's
marker). From the sources: the manifest entry, SaveDocs without Android classes, the provider's refusals reaching the other app.
The JVM half is skipped without a JDK, and on Windows, whose File.renameTo does not replace a file (SaveStore's swap renames over the save's files, as on
Android and the Mac)."""
import os
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / 'android/app/src/main/java/dev/nxnative/android'
TEST = REPO / 'android/app/src/jvmtest/java/dev/nxnative/android/SaveDocsJvmTest.java'
MANIFEST = REPO / 'android/app/src/main/AndroidManifest.xml'


def read(p):
    return Path(p).read_text(encoding='utf-8')


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
@unittest.skipIf(os.name == 'nt', "Windows' File.renameTo does not replace a file, which SaveStore's swap needs")
class SaveDocsJvm(unittest.TestCase):
    def test_jvm(self):
        with tempfile.TemporaryDirectory() as d:
            srcs = [SRC / 'SaveStore.java', SRC / 'UserSaveDirs.java', SRC / 'SaveDocs.java', TEST]
            r = subprocess.run(['javac', '-Xlint:all,-try', '-Werror', '-encoding', 'UTF-8', '-d', d, *map(str, srcs)], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            r = subprocess.run(['java', '-cp', d, 'dev.nxnative.android.SaveDocsJvmTest'], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout[-3000:] + r.stderr[-3000:])
            self.assertIn('PASS', r.stdout)


class Manifest(unittest.TestCase):
    def test_provider(self):
        """exported to the system picker alone (MANAGE_DOCUMENTS), grants passed on to other apps, at <application ID>.saves, in the launcher's process"""
        m = re.search(r'<provider android:name="dev\.nxnative\.android\.SavesProvider".*?</provider>', read(MANIFEST), re.S)
        self.assertIsNotNone(m)
        p = m.group(0)
        for want in ('android:authorities="${applicationId}.saves"', 'android:exported="true"', 'android:grantUriPermissions="true"',
                     'android:permission="android.permission.MANAGE_DOCUMENTS"', '<action android:name="android.content.action.DOCUMENTS_PROVIDER" />'):
            self.assertIn(want, p)
        self.assertNotIn('android:process', p, "the launcher's process: SaveStore's lock is per process, the game's is :game")


class Sources(unittest.TestCase):
    def test_savedocs_has_no_android_classes(self):
        """SaveDocs compiles with SaveStore and UserSaveDirs alone (the JVM test)"""
        imports = re.findall(r'^import ([\w.]+);', read(SRC / 'SaveDocs.java'), re.M)
        self.assertTrue(imports)
        self.assertEqual([i for i in imports if not i.startswith('java.')], [])

    def test_provider(self):
        s = read(SRC / 'SavesProvider.java')
        self.assertIn('Folders.save(c, g)', s, "each game's save is the one its next start uses (a picked save folder too)")
        self.assertIn('DefaultSaves.folderName(id, g.name)', s, 'the same names as the save folder (Settings › Library)')
        self.assertIn('Root.FLAG_SUPPORTS_IS_CHILD', s, 'the root can be granted as a tree')
        self.assertIn('public boolean isChildDocument', s)
        self.assertIn('throw new FileNotFoundException(e.getMessage())', s, "a refused write's sentence reaches the other app")
        self.assertIn('w.abort()', s)
        self.assertIn('w.commit()', s)
        self.assertNotRegex(s, r'public \w+ (createDocument|deleteDocument|renameDocument|moveDocument|copyDocument)\(', 'no creating, renaming or deleting')

    def test_write_never_opens_the_save(self):
        """a write's descriptor is on the copy (SaveDocs.Write.file), never the document's own file"""
        s = read(SRC / 'SavesProvider.java')
        self.assertIn('ParcelFileDescriptor.open(w.file, ParcelFileDescriptor.parseMode(mode)', s)
        self.assertEqual(len(re.findall(r'ParcelFileDescriptor\.open\(d\.file', s)), 1)
        self.assertIn('ParcelFileDescriptor.open(d.file, ParcelFileDescriptor.MODE_READ_ONLY)', s)


class SaveFolderShowsOnlyTheSaves(unittest.TestCase):
    """the lock files in one hidden folder (.peanuts/locks), and the working copies a game leaves (.work) removed once it no longer runs, so a save folder
    (Settings › Library) shows only the saves; on the JVM in UserSavesJvmTest (test_user_saves.py)"""

    def test_lock_file_is_hidden(self):
        s = read(SRC / 'SaveStore.java')
        self.assertIn('static final String HIDDEN = ".peanuts";', s)
        self.assertRegex(s, r'static File lockFile\(File save\) \{\s*File a = save.getAbsoluteFile\(\);\s*return new File\(new File\(new File\(a.getParentFile\(\), HIDDEN\), "locks"\)')

    def test_tidy_runs_when_the_launcher_shows(self):
        self.assertIn('UserSaves.tidyAll(this);', read(SRC / 'MainActivity.java'))
        u = read(SRC / 'UserSaves.java')
        tidy = u[u.index('static void tidyAll'):u.index('// ---- The tab')]
        self.assertIn('SaveStore.tryLock(base)', tidy, 'only a game that does not run')
        self.assertIn('if (l == null) continue;', tidy)
        self.assertLess(tidy.index('UserSaveDirs.tidy(base)'), tidy.index('UserSaveDirs.emptyTrash(base)'), 'moved under the lock, deleted after it')
        self.assertIn('new Thread(', tidy)


if __name__ == '__main__':
    unittest.main()

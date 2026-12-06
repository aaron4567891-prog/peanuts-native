"""Settings › Library › Saves folder (DefaultSaves, AppStorage): the reviews of #1770, against the spec in #1270. Each game's folder is named after its title ID
alone, so its device and user saves sit beside it under the same name on every device. A game whose new place holds a save already has the two compared file by
file (SaveCompare, on the JVM: SaveCompareJvmTest with SaveStore): the same one is just said, two that differ are always asked about, whatever their file times
(#571), the newer one's button first, the save a copy goes over backed up first. A saves folder that is out of reach (no All files access, the folder gone, or a
game's folder in it gone once the game played from there) stops a game's start, Turn off and Pick another, and the launcher's card says it before Play, instead
of the app's older save playing. Any part of a save counts (the device save, another user's). Copies are checked by SHA-256 and keep each file's time.
The JVM half is skipped without a JDK."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / 'android/app/src/main/java/dev/nxnative/android'
PEANUTS = REPO / 'android/app/src/main/java/dev/peanuts'
TEST = REPO / 'android/app/src/jvmtest/java/dev/nxnative/android/SaveCompareJvmTest.java'


def read(name):
    return (SRC / name).read_text(encoding='utf-8')


def between(text, start, end):
    i = text.index(start)
    return text[i:text.index(end, i)]


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class SaveCompareJvm(unittest.TestCase):
    def test_jvm(self):
        with tempfile.TemporaryDirectory() as d:
            srcs = [SRC / 'SaveStore.java', SRC / 'SaveCompare.java', TEST]
            r = subprocess.run(['javac', '-Xlint:all,-try', '-Werror', '-encoding', 'UTF-8', '-d', d, *map(str, srcs)], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            r = subprocess.run(['java', '-cp', d, 'dev.nxnative.android.SaveCompareJvmTest'], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout[-3000:] + r.stderr[-3000:])
            self.assertIn('PASS', r.stdout)


class FolderNames(unittest.TestCase):
    def test_title_id_alone(self):
        s = read('DefaultSaves.java')
        self.assertIn('static File folderIn(File root, String id) { return new File(root, id.toUpperCase(Locale.ROOT)); }', s)
        self.assertNotIn('NAMED', s, 'no "Name [ID]" folders: a rename would lose the device and user saves beside them, and two devices could name one game twice')
        self.assertNotIn('folderName(', s)
        self.assertIn('return DefaultSaves.folderIn(new File(root), titleId);', read('AppStorage.java'))


class DifferentSavesAreAsked(unittest.TestCase):
    def setUp(self):
        self.s = read('DefaultSaves.java')

    def test_compare_never_chooses_by_time(self):
        cmp = between(self.s, 'private static void compare(', 'private static void copyPart(')
        self.assertIn('SaveCompare.same(src, dst)', cmp)
        self.assertIn('SaveCompare.sameUser(', cmp)
        self.assertIn('r.differ.add(d)', cmp)
        self.assertNotIn('kept', cmp, 'a save there is never kept without a question')
        self.assertNotIn('Which', read('SaveCompare.java'), 'no newer or older call from file times (#571)')

    def test_question(self):
        ask = between(self.s, 'private static void ask(', 'private static void copyChosen(')
        self.assertIn('setPositiveButton("Keep the newer one", (x, w) -> (fromNewer ? keepFrom : keepThere).run())', ask, 'the newer one first')
        self.assertIn('" stays as it is."', ask, 'the other one stays as it is')
        self.assertIn('when(d.from)', ask)
        self.assertIn('when(d.there)', ask)
        self.assertIn('if (ok && !r.differ.isEmpty()) ask(', self.s)

    def test_backup_before_a_copy_over(self):
        chosen = between(self.s, 'private static void copyChosen(', 'private static File backupsFor')
        self.assertIn('SaveStore.restore(p[0], p[1], bk, st)', chosen, 'SaveStore.restore: the save there backed up first, the copy checked, then swapped')
        self.assertIn('SaveStore.lock(o.base)', chosen, "another user's save under the game's lock too")


class OutOfReach(unittest.TestCase):
    def test_problem(self):
        s = read('DefaultSaves.java')
        u = between(s, 'static String unreachable(', 'static String gameGone(')
        self.assertIn('isExternalStorageManager()', u)
        self.assertIn('!r.isDirectory()', u)
        self.assertNotRegex(u, r'turn the save', 'no advice to turn it off without the access: Turn off needs it too')
        g = between(s, 'static String gameGone(', 'public static String outOfReach(')
        self.assertIn('!lives(c, id, root)', g, 'only a game that played from the folder (or was copied into it)')
        self.assertIn('if (d.isDirectory()) return null;', g)

    def test_game_start_refuses(self):
        g = read('GameActivity.java')
        d = between(g, 'private File saveDir(', 'holdLock(dir);')
        self.assertIn('String why = AppStorage.saveFolderProblem(this, id); if (why != null) throw new IOException(why + " " + DefaultSaves.NOT_STARTED);', d)
        self.assertIn('if (chosen == null) DefaultSaves.played(this, id, dir);', g, 'a game that played from the saves folder is remembered')

    def test_turn_off_and_pick_another_refuse(self):
        s = read('DefaultSaves.java')
        copy = between(s, 'private static Result copyAll(', 'private static void compare(')
        self.assertIn('if (from != null) { String why = outOfReach(a, from); if (why != null) { r.stop = why + " " + NOT_CHANGED; return r; } }', copy)
        kinds = (PEANUTS / 'folders/FolderKinds.java').read_text(encoding='utf-8')
        removing = between(kinds, 'public void removing(', 'public CharSequence state(')
        self.assertLess(removing.index('DefaultSaves.outOfReach(a, path)'), removing.index('DefaultSaves.changed(a, path, null'))

    def test_folders_save_is_never_the_older_copy(self):
        a = read('AppStorage.java')
        save = between(a, 'static File save(Context c, String titleId) {', '\n    }\n')
        self.assertIn('if (DefaultSaves.unreachable(c, root) != null) return def;', save)
        self.assertIn('DefaultSaves.pick(app, def, DefaultSaves.lives(c, titleId, root))', save)

    def test_launcher_card(self):
        m = read('MainActivity.java')
        problem = between(m, 'private Problem problem(Game g) {', 'String gone = gone(g);')
        self.assertIn('Folders.savesFolderProblem(this, g)', problem)
        self.assertIn('play.setText("Fix the saves folder");', m)
        self.assertIn('if (savesFolder != null) { Folders.savesFolderDialog(this, g, savesFolder); return; }', m)


class AnyPartCounts(unittest.TestCase):
    def test_pick(self):
        s = read('DefaultSaves.java')
        holds = between(s, 'static boolean holds(File save) {', '\n    }\n')
        self.assertIn('SaveMigrate.hasSave(save)', holds, 'the device save')
        self.assertIn('UserSaveDirs.others(save)', holds, "another user's save")
        pick = between(s, 'static File pick(', '\n    }\n')
        self.assertIn('if (lives || holds(def)) return def;', pick)


class Copies(unittest.TestCase):
    def test_sha256_and_time(self):
        s = read('DefaultSaves.java')
        part = between(s, 'private static void copyPart', 'private static void copyTree')
        self.assertIn('SaveStore.scan(from).diff(SaveStore.scan(stage))', part)
        self.assertIn('to.setLastModified(from.lastModified())', s)


class Words(unittest.TestCase):
    def test_saves_folder(self):
        kinds = (PEANUTS / 'folders/FolderKinds.java').read_text(encoding='utf-8')
        self.assertIn('new FolderKind("saves", "Saves folder", "Saves", "saves",', kinds, '"Saves folder", apart from a game\'s own "Save folder"')
        self.assertIn('put(m, "Saves folder", ', (PEANUTS / 'ui/SettingsHelp.java').read_text(encoding='utf-8'))
        self.assertIn('" (default: in the saves folder set in Settings › Library)"', read('Folders.java'))


if __name__ == '__main__':
    unittest.main()

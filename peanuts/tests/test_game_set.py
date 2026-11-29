"""-PnxGameSet (android/app/build.gradle gameSetOf), run by Gradle's Groovy: an unknown value fails the build, and all lists only the dm/games folders named by a
title ID that hold a game.tsv, sorted. The release list (peanuts/release-titles.txt) stays the only list of the games an APK carries"""
import glob
import os
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
GRADLE = REPO / 'android/app/build.gradle'


def groovy_jar():
    """Gradle's Groovy: from a Gradle the wrapper downloaded, else from the gradle on PATH (GitHub's Ubuntu runners have one)"""
    dirs = [os.path.expanduser(os.path.join('~', '.gradle', 'wrapper', 'dists', 'gradle-*', '*', 'gradle-*', 'lib'))]
    if shutil.which('gradle'): dirs.append(os.path.join(os.path.dirname(os.path.dirname(os.path.realpath(shutil.which('gradle')))), 'lib'))
    found = [f for d in dirs for f in glob.glob(os.path.join(d, 'groovy-*.jar')) if re.fullmatch(r'groovy-[34][0-9.]*\.jar', os.path.basename(f))]
    return sorted(found)[-1] if found and shutil.which('java') else None


def game_set_of():
    """build.gradle's gameSetOf closure, as written there"""
    src = GRADLE.read_text(encoding='utf-8').splitlines()
    i = next(k for k, l in enumerate(src) if l.startswith('def gameSetOf '))
    j = next(k for k in range(i + 1, len(src)) if src[k] == '}')
    return src[i:j + 1]


@unittest.skipUnless(groovy_jar(), "needs Java and Gradle's Groovy (~/.gradle/wrapper/dists or a gradle on PATH)")
class GameSet(unittest.TestCase):
    def run_set(self, games, value):
        with tempfile.TemporaryDirectory() as d:
            script = ['class GradleException extends RuntimeException { GradleException(String m) { super(m) } }'] + game_set_of()
            script.append("try { println('OK ' + gameSetOf(args[0], new File(args[1])).join(',')) } catch (GradleException e) { println('FAIL ' + e.message) }")
            (Path(d) / 'set.groovy').write_text('\n'.join(script), encoding='utf-8')
            r = subprocess.run(['java', '-cp', groovy_jar(), 'groovy.ui.GroovyMain', str(Path(d) / 'set.groovy'), value, str(games)], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr[-2000:])
            return r.stdout.strip()

    def test_unknown_value_fails(self):
        with tempfile.TemporaryDirectory() as g:
            for v in ('custom', 'release', 'ALL'):
                with self.subTest(value=v):
                    self.assertEqual(self.run_set(g, v), f'FAIL nxGameSet must be all, not {v}')

    def test_all_lists_only_folders_with_a_game_tsv(self):
        with tempfile.TemporaryDirectory() as g:
            for name, tsv in (('0100B00000000000', True), ('0100A00000000000', True), ('0100C00000000000', False), ('0100d00000000000', True), ('notes', True)):
                (Path(g) / name).mkdir()
                if tsv: (Path(g) / name / 'game.tsv').write_text('name\tx\n', encoding='utf-8')
            (Path(g) / '0100E00000000000').write_text('a file, not a folder', encoding='utf-8')
            self.assertEqual(self.run_set(g, 'all'), 'OK 0100A00000000000,0100B00000000000')

    def test_all_on_the_repo_is_every_profile(self):
        want = sorted(p.parent.name for p in (REPO / 'dm/games').glob('*/game.tsv') if re.fullmatch(r'[0-9A-F]{16}', p.parent.name))
        self.assertEqual(self.run_set(REPO / 'dm/games', 'all'), 'OK ' + ','.join(want))


class SaysSo(unittest.TestCase):
    def test_an_apk_built_with_it_says_so(self):
        """As an APK built with -PnxLsfg=false says "Built without LSFG.", one built with -PnxGameSet says so in "Games in this app" (BuildConfig.NX_GAME_SET)"""
        self.assertIn("buildConfigField 'String', 'NX_GAME_SET', \"\\\"$nxGameSet\\\"\"", GRADLE.read_text(encoding='utf-8'))
        main = (REPO / 'android/app/src/main/java/dev/nxnative/android/MainActivity.java').read_text(encoding='utf-8')
        self.assertIn('(BuildConfig.NX_GAME_SET.isEmpty() ? "" : " Built with every profile (-PnxGameSet=" + BuildConfig.NX_GAME_SET + ").")', main)


if __name__ == '__main__':
    unittest.main()

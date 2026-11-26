"""An embedded (Duet) launch after an app update (Pack.launchLibrary, EmbeddedGame.prepare): javac compiles Pack and what it needs with a stub BuildConfig and
android/app/src/jvmtest's LaunchLibraryJvmTest. This version's library plays; an older one of the same or a compatible ABI plays with an optional-update notice; one
made before the ABI field plays with the legacy warning; an incompatible ABI, other shader tables, another game's library or none still need Prepare; a restamp makes
the older library this version's. The launch no longer compares the index's app record (its version_code changes with every build). Skipped without a JDK."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
SRC = REPO / 'android/app/src/main/java/dev/nxnative/android'
TEST = REPO / 'android/app/src/jvmtest/java/dev/nxnative/android/LaunchLibraryJvmTest.java'
STUB = '''package dev.nxnative.android;
public final class BuildConfig {
    public static final String NX_PROFILES = "040074A01BF12000\\tDonkey Kong Bananza\\t22852\\tabcdef012345\\t458752 main=aa\\t\\t\\t\\t\\t";
    public static final String NX_DMSH_VK_CHAIN = "c0ffee000001", NX_DMSH_VK_ABI = "abc123abc123", NX_DMSH_VK_ABI_COMPAT = "def456def456";
}
'''


class LaunchGate(unittest.TestCase):
    def test_no_app_version_gate(self):
        src = (SRC / 'EmbeddedGame.java').read_text(encoding='utf-8')
        prepare = re.search(r'public static Intent prepare\(.*?\n    }\n', src, re.S).group(0)
        self.assertNotIn('getJSONObject("apk")', prepare)
        self.assertNotIn('Job.apk()', prepare)
        self.assertIn('Pack.restamp(directory, titleId)', prepare)
        self.assertIn('Pack.launchLibrary(directory, titleId)', prepare)
        self.assertLess(prepare.index('Pack.restamp('), prepare.index('checkedPack('))
        self.assertIn('modules, false)', prepare)


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class LaunchLibraryJvm(unittest.TestCase):
    def test_launch_library(self):
        with tempfile.TemporaryDirectory() as d:
            d = Path(d)
            (d / 'stub').mkdir()
            (d / 'stub/BuildConfig.java').write_text(STUB)
            srcs = [SRC / f'{n}.java' for n in ('Pack', 'DumpLayout', 'BuildCheck', 'RomfsCheck', 'Nup', 'Nacp', 'Nsp', 'Zstd', 'Profile', 'ShaderLibs')]
            srcs.append(SRC.parents[2] / 'dev/peanuts/build/RuntimeShaderMap.java')
            r = subprocess.run(['javac', '-Xlint:all,-try', '-Werror', '-d', str(d / 'classes'), *map(str, srcs), str(TEST), str(d / 'stub/BuildConfig.java')],
                               capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            (d / 'run').mkdir()
            r = subprocess.run(['java', '-cp', str(d / 'classes'), 'dev.nxnative.android.LaunchLibraryJvmTest', str(d / 'run')], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            self.assertTrue(r.stdout.startswith('ok '), r.stdout)


if __name__ == '__main__':
    unittest.main()

"""PEANUTS: the embedded prepare lock on the JVM (PrepareControl.locked with a wait, EmbeddedGame.queryLocked) and CompiledFiles' walk: javac compiles them with
PackZip and what it needs, a stub BuildConfig and android/app/src/jvmtest's PrepareLockJvmTest. An inspection (the Native play page's compiledData, the storage
list) behind another holder, in this process or another, says busy after its wait instead of waiting without end (an Odin 2 after a force-stop, 2026-11-25); a
killed holder never blocks it. Skipped without a JDK."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
SRC = REPO / 'android/app/src/main/java/dev/nxnative/android'
TEST = REPO / 'android/app/src/jvmtest/java/dev/nxnative/android/PrepareLockJvmTest.java'
STUB = '''package dev.nxnative.android;
public final class BuildConfig {
    public static final String NX_PROFILES = "040074A01BF12000\\tDonkey Kong Bananza\\t22852\\tabcdef012345\\t458752 main=aa";
    public static final String NX_DMSH_VK_CHAIN = "c0ffee", NX_DMSH_VK_ABI = "abi1", NX_DMSH_VK_ABI_COMPAT = "";
}
'''


class Source(unittest.TestCase):
    def test_inspections_use_the_bounded_lock(self):
        g = (SRC / 'EmbeddedGame.java').read_text(encoding='utf-8')
        data = g[g.index('    public static String compiledData('):]
        data = data[:data.index('\n    }\n')]
        self.assertIn('return queryLocked(c, () -> {', data)
        self.assertIn('PrepareControl.QUERY_WAIT_MS, action)', g)
        # writers keep waiting: Prepare, publication, deletion and the job's own saves
        for head in ('    static Job newJob(Context c, String original, String path, String title, long version, String key, boolean force)',
                     '    static void promote(Context c, Job j)', '    public static void deleteCompiledData('):
            body = g[g.index(head):]
            self.assertNotIn('queryLocked(', body[:body.index('\n    }\n')], head)
        p = (SRC / 'PrepareControl.java').read_text(encoding='utf-8')
        self.assertIn('static <T> T locked(File file, Callable<T> action) throws IOException { return locked(file, -1, action); }', p)
        self.assertRegex(p, r'QUERY_WAIT_MS = \d+_000;')


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class PrepareLockJvm(unittest.TestCase):
    def test_bounded_lock(self):
        with tempfile.TemporaryDirectory() as d:
            d = Path(d)
            (d / 'stub').mkdir()
            (d / 'stub/BuildConfig.java').write_text(STUB)
            srcs = [SRC / f'{n}.java' for n in ('PackZip', 'PrepareControl', 'CompiledFiles', 'Pack', 'DumpLayout', 'BuildCheck', 'RomfsCheck', 'Nup', 'Nacp', 'Nsp', 'Zstd', 'Profile', 'ShaderLibs', 'SaveStore', 'Streams')]   # PEANUTS: Streams.java (Android 12: the stream helpers)
            srcs.append(REPO / 'android/app/src/main/java/dev/peanuts/build/RuntimeShaderMap.java')
            r = subprocess.run(['javac', '-Xlint:all,-try', '-Werror', '-d', str(d / 'classes'), *map(str, srcs), str(TEST), str(d / 'stub/BuildConfig.java')],
                               capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            r = subprocess.run(['java', '-cp', str(d / 'classes'), 'dev.nxnative.android.PrepareLockJvmTest', str(d / 'run')], capture_output=True, text=True, timeout=120)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            self.assertTrue(r.stdout.startswith('ok '), r.stdout)


if __name__ == '__main__':
    unittest.main()

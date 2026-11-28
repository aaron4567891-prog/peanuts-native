"""PEANUTS: the Android app's build worker counts for the phone's memory (BuildMemory.java, android/app/src/main/java/dev/peanuts/build): the plan's split / shader
workers and translator calls, and the shaders step's extra workers, one per fast core up to 6 on a phone of 14 GB and more with room now (each counted at 500 MB of
what is free, 4 GB kept free), never after an earlier kill. Skipped without a JDK."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
SRC = REPO / 'android/app/src/main/java/dev/peanuts/build/BuildMemory.java'
TEST = REPO / 'android/app/src/jvmtest/java/dev/peanuts/build/BuildMemoryJvmTest.java'
SERVICE = REPO / 'android/app/src/ondevice/java/dev/nxnative/android/PackService.java'


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class Plan(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = Path(tempfile.mkdtemp(prefix='buildmemory_'))
        subprocess.run(['javac', '-d', str(cls.tmp / 'classes'), str(SRC), str(TEST)], check=True)

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.tmp, ignore_errors=True)

    def plan(self, total, avail, kills=0, cpu=4, fast=5):
        r = subprocess.run(['java', '-cp', str(self.tmp / 'classes'), 'dev.peanuts.build.BuildMemoryJvmTest', *map(str, (total, avail, kills, cpu, fast))],
                           capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stderr)
        return {k: int(v) for k, v in (l.split(' ', 1) for l in r.stdout.splitlines())}

    def test_thor_16gb_gets_its_fifth_core(self):
        self.assertEqual(self.plan(15255, 10896), {'workers': 4, 'xlate': 4, 'shader': 5})   # Spyro's shaders step on the AYN Thor

    def test_extra_workers_need_free_memory(self):
        self.assertEqual(self.plan(15255, 4400)['shader'], 4)   # 400 MB over the floor: none extra
        self.assertEqual(self.plan(15255, 4500)['shader'], 5)
        self.assertEqual(self.plan(15255, 4999, fast=8)['shader'], 5)
        self.assertEqual(self.plan(15255, 5000, fast=8)['shader'], 6)
        self.assertEqual(self.plan(15255, 12000, fast=8)['shader'], 6)   # at most 6
        self.assertEqual(self.plan(15255, 2400)['shader'], 2)   # the plan's own cut for little free memory stays

    def test_smaller_phones_and_kills_keep_the_plan(self):
        self.assertEqual(self.plan(11500, 8000), {'workers': 4, 'xlate': 3, 'shader': 4})   # 12 GB
        self.assertEqual(self.plan(7400, 5000), {'workers': 2, 'xlate': 2, 'shader': 2})   # 8 GB (the Thor Base)
        self.assertEqual(self.plan(15255, 10896, kills=1), {'workers': 2, 'xlate': 2, 'shader': 2})
        self.assertEqual(self.plan(15255, 0)['shader'], 4)   # free memory not known

    def test_never_below_the_plan(self):
        self.assertEqual(self.plan(15255, 10896, fast=2)['shader'], 4)

    def test_service_uses_it_for_the_shaders_step_only(self):
        text = SERVICE.read_text(encoding='utf-8')
        self.assertIn('s.equals("shaders") && !engine.simulated() ? BuildMemory.shaderWorkers(mem, CpuCores.fastCores(), ramMb, availMb, j.memLevel()) : mem.workers', text)
        self.assertIn('return BuildMemory.cap(value, shaderWorkers)', text)


if __name__ == '__main__': unittest.main()

"""The frame generation pacer (dm/gfx/vk_android/lsfg/lsfg_pacer.c) on simulated frame streams: a fixed multiplier with the display's refresh known
is a ceiling, generation that slows the game is taken back, and without a refresh the multiplier works as before. Needs a C compiler (skipped without)."""
import os, shutil, subprocess, tempfile, unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LSFG = ROOT / 'dm' / 'gfx' / 'vk_android' / 'lsfg'

# Each case: a multiplier, the panel's refresh (0 = unknown), the game's rate without generation, its rate while generating, and the frames to run.
# Prints the generated frames per game frame at the end and the most seen over the run.
DRIVER = r'''
#include "lsfg.h"
#include <stdio.h>
#include <stdlib.h>
int main(int argc, char **argv) {
    int mult = atoi(argv[1]); float hz = (float)atof(argv[2]), base = (float)atof(argv[3]), slowed = (float)atof(argv[4]); int frames = atoi(argv[5]);
    float heavier = argc > 6 ? (float)atof(argv[6]) : slowed; int from = argc > 7 ? atoi(argv[7]) : frames;
    lsfg_pacer p; lsfg_pacer_reset(&p); p.panel_hz = hz;
    double now = 1.0; size_t last = 0, most = 0;
    for (int i = 0; i < frames; i++) {
        lsfg_plan pl = lsfg_pacer_plan(&p, 3, mult, 0, now);
        last = pl.generations; if (last > most) most = last;
        float rate = last ? (i >= from ? heavier : slowed) : base;
        now += 1.0 / rate;
    }
    printf("%zu %zu\n", last, most);
    return 0;
}
'''


def cc():
    return os.environ.get('CC') or next((c for c in ('cc', 'clang', 'gcc') if shutil.which(c)), None)


class Pacer(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if not cc(): raise unittest.SkipTest('no C compiler')
        cls.tmp = tempfile.mkdtemp()
        src = Path(cls.tmp) / 'driver.c'; src.write_text(DRIVER)
        cls.exe = str(Path(cls.tmp) / ('driver.exe' if os.name == 'nt' else 'driver'))
        r = subprocess.run([cc(), '-O1', '-I', str(LSFG), str(src), str(LSFG / 'lsfg_pacer.c'), '-lm', '-o', cls.exe], capture_output=True, text=True)
        if r.returncode: raise AssertionError(r.stderr)

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.tmp, ignore_errors=True)

    def run_case(self, *a):
        out = subprocess.run([self.exe] + [str(x) for x in a], capture_output=True, text=True, check=True).stdout.split()
        return int(out[0]), int(out[1])

    def test_no_refresh_keeps_the_multiplier(self):
        self.assertEqual(self.run_case(3, 0, 60, 50, 600), (2, 2))   # as before: multiplier - 1 once steady, even if the game slows

    def test_refresh_is_the_ceiling(self):
        self.assertEqual(self.run_case(3, 120, 60, 60, 1200)[1], 1)   # 60 fps on 120 Hz: at most 2x
        self.assertEqual(self.run_case(3, 120, 30, 30, 1200)[0], 2)   # 30 fps on 120 Hz: 3x still

    def test_generation_that_slows_the_game_is_dropped(self):
        self.assertEqual(self.run_case(2, 120, 60, 54, 1200)[0], 0)   # 54 < 0.95 x 60: the probe fails
        self.assertEqual(self.run_case(2, 120, 60, 58, 1200)[0], 1)   # 58: within 5 %, kept

    def test_a_heavier_scene_gives_the_frame_back(self):
        last, most = self.run_case(2, 120, 60, 59, 2400, 52, 1200)   # kept in the light scene, then 52 while generating from frame 1200
        self.assertEqual((last, most), (0, 1))


if __name__ == '__main__':
    unittest.main()

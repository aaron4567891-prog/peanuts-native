"""Drive the Android host's lifecycle and serial queue on Linux. Hold the last present
until after the UI has posted its return, as when replay hasn't filled its ticket yet."""
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

DM = Path(__file__).resolve().parents[2]


def section(path, start, end):
    s = (DM / path).read_text(encoding='utf-8')
    return s[s.index(start):s.index(end, s.index(start))]


@unittest.skipUnless(sys.platform.startswith('linux') and shutil.which('cc'), 'needs Linux and cc')
class Lifecycle(unittest.TestCase):
    def test_return_during_present_drain(self):
        queue = section('host/plat/plat_android.c', 'typedef struct qjob', 'typedef struct { uint64_t ns;')
        lifecycle = section('host/android/input_android.c', '// ---- Lifecycle ----', '// Which decoders')
        # Hardware boundaries: no input devices, audio device or GPU in the host test.
        lifecycle = re.sub(r'static void input_release\(void\) \{.*?^}\n', '', lifecycle, flags=re.S | re.M)
        drain = section('gfx/vk_android/vka_exec.c', 'void mtl_drain(void) {', '// ---------- Buffers')
        with tempfile.TemporaryDirectory() as tmp:
            exe = Path(tmp) / 'lifecycle'
            subprocess.run(['cc', '-std=gnu11', '-pthread', '-x', 'c', '-', '-o', exe], check=True,
                           input=PRELUDE + queue + drain + lifecycle + MAIN, text=True)
            subprocess.run([exe], check=True, timeout=8)


PRELUDE = r'''
#include <assert.h>
#include <dirent.h>
#include <errno.h>
#include <pthread.h>
#include <semaphore.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#define LOG(...) ((void)0)
#define die(...) abort()
#define plat_thread_set_name(name) ((void)(name))
typedef struct plat_queue plat_queue_t;
static sem_t flushing, release_present, resumed, focused;
static int compilers_paused, audio_off, guest_off, stops, starts, releases;
static uint64_t now_ns(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (uint64_t)t.tv_sec * 1000000000 + t.tv_nsec; }
void vka_pso_pause(int on) { compilers_paused = on; }
void vka_pso_save(int force) { (void)force; }
void mtl_present_flush(void) {
    // The replay filling the reserved ticket can still need a compiler thread.
    assert(!compilers_paused); sem_post(&flushing); sem_wait(&release_present);
}
void mtl_finish(void) { assert(!compilers_paused); }
int vka_ok(void) { return 1; }
void vka_queue_idle(void) {}
void mtl_drain(void);
void dm_gfx_suspend(int on) { if (on) { ++stops; mtl_drain(); } else ++starts; }
void dm_guest_suspend(int on) { guest_off = on; }
void dm_audio_suspend(int on) { audio_off = on; }
void dm_audio_reset(void) {}
void dm_focus_set(int f) { if (f == 1) sem_post(&focused); }
void guest_clock_freeze_for(int reason, int on) {}
void crash_watch_hold(int on) {}
enum { DM_HAPTICS_INACTIVE, DM_HAPTICS_INTERRUPTED };
void dm_haptics_suspend(int why, int on) { if (why == DM_HAPTICS_INACTIVE && !on) sem_post(&resumed); }
static void input_release(void) { ++releases; }
'''

MAIN = r'''
int main(void) {
    sem_init(&flushing, 0, 0); sem_init(&release_present, 0, 0);
    sem_init(&resumed, 0, 0); sem_init(&focused, 0, 0);
    nxhost_lifecycle(0); nxhost_lifecycle(1); sem_wait(&flushing);
    nxhost_audio_interrupt(true); nxhost_lifecycle(4); nxhost_lifecycle(2); nxhost_lifecycle(3);
    assert(nxhost_paused() && releases == 2);   // even a recreated activity can query without waiting
    sem_post(&release_present); sem_wait(&resumed);
    assert(stops == 1 && starts == 0 && guest_off && audio_off && compilers_paused);
    nxhost_lifecycle(5); assert(!nxhost_paused()); sem_wait(&focused);
    assert(starts == 1 && !guest_off && !compilers_paused && audio_off);   // still lacks audio focus
    nxhost_audio_interrupt(false); nxhost_lifecycle(0); nxhost_lifecycle(3); sem_wait(&focused);
    assert(!audio_off);
}
'''

if __name__ == '__main__':
    unittest.main()

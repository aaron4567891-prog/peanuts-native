"""Linux semantic checks for the real nxpack_worker and inherited preparation leases.

Builds only temporary test binaries. The payload stays inside a native decoder call:
Python cancellation cannot stop it. Run: python3 -m unittest discover -s dm/tools/tests
-p test_pack_lifetime.py (Linux with a C compiler and Python development headers).
"""
import errno
import os
from pathlib import Path
import shlex
import shutil
import select
import signal
import subprocess
import sys
import sysconfig
import tempfile
import time
import unittest

if sys.platform == 'linux':
    import fcntl

REPO = Path(__file__).resolve().parents[3]
WORKER = REPO / 'dm/peanuts/pack_worker'
TOOLS = REPO / 'dm/gfx/tools'

ROOT = r'''
#define _GNU_SOURCE
#include "pack_lifetime.h"
int begin(const char *path, int *fds) { return nxpack_lifetime_start(fds, path); }
void stop(int *fds) { nxpack_lifetime_stop(fds); }
void finish(int *fds) { nxpack_lifetime_end(fds); }
'''
DECODER = r'''
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
int nxhost_main(int argc, char **argv) {
    (void)argc; (void)argv;
    char path[4096];
    snprintf(path, sizeof path, "%s/decoder.pid", getenv("CASE"));
    FILE *p = fopen(path, "w"); fprintf(p, "%ld", (long)getpid()); fclose(p);
    snprintf(path, sizeof path, "%s/card/writes", getenv("CASE"));
    int fd = open(path, O_CREAT | O_WRONLY | O_APPEND, 0600);
    for (;;) { if (write(fd, "x", 1) != 1) return 1; usleep(1000); }
}
'''
PAYLOAD = '''
def decode(worker, library, kind):
    import os
    from pathlib import Path
    Path(os.environ['CASE'], 'pool.pid').write_text(str(os.getpid()))
    if kind == 'shader':
        import shader_split
        return shader_split.oodle_ask(b'x', 1)
    from ue_ondevice import DeviceOodle
    return DeviceOodle(worker, library, '-')(b'x', 1)
'''
OWNER = r'''
import ctypes, fcntl, os, shlex, signal, subprocess, sys, time
from pathlib import Path
case, tools, worker, library, control, kind = sys.argv[1:]
sys.path[:0] = [tools, case]
from split_pool import PipePool, lifetime_fds
import payload
lib = ctypes.CDLL(control, use_errno=True)
lib.begin.argtypes = [ctypes.c_char_p, ctypes.POINTER(ctypes.c_int)]
fds = (ctypes.c_int * 3)(-1, -1, -1)
lease = open(Path(case, 'worker.lock'), 'a+b')
fcntl.lockf(lease, fcntl.LOCK_EX, 1, 0)
if lib.begin(os.fsencode(lease.name), fds): raise OSError(ctypes.get_errno(), 'lifetime begin')
os.environ.update(NXPACK_LIFETIME=f'{fds[0]}:{fds[2]}', NXPACK_LIFETIME_REQUIRED='1', NXPACK_PYHOME=sys.prefix, CASE=case,
                  DM_UE_HOST=shlex.quote(worker), DM_UE_HOST_LIB=library, DM_UE_MODULES='-', DM_GAME='010015100B514000')   # PEANUTS: a Switch 1 profile (the Switch 2 ones are dropped)
if kind == 'race':
    gate = 'import os, signal, sys; os.kill(os.getpid(), signal.SIGSTOP); os.execv(sys.argv[1], sys.argv[1:])'
    p = subprocess.Popen([sys.executable, '-c', gate, worker, '-c',
                          'from pathlib import Path; import os; Path(os.environ["CASE"], "ran").touch()'],
                         pass_fds=lifetime_fds([worker]))
    Path(case, 'pool.pid').write_text(str(p.pid))
    os.waitpid(p.pid, os.WUNTRACED)
else:
    pool = PipePool([worker], 1, str(Path(case, 'payload.py')))
    pool.submit(payload.decode, shlex.quote(worker), library, kind)
    end = time.monotonic() + 10
    while not Path(case, 'card/writes').exists() or not Path(case, 'card/writes').stat().st_size:
        if time.monotonic() > end: raise RuntimeError('decoder did not start')
        time.sleep(.01)
print('ready', flush=True)
if sys.stdin.readline().strip() == 'stop':
    lib.stop(fds)
    lib.finish(fds)
    lease.close()  # the Java worker's byte-zero lease is now gone, too
    print('stopped', flush=True)
    sys.stdin.readline()
'''


def active(pid):
    try:
        return Path(f'/proc/{pid}/stat').read_text().rsplit(')', 1)[1].split()[0] not in ('Z', 'X')
    except FileNotFoundError:
        return False


@unittest.skipUnless(sys.platform == 'linux' and shutil.which('cc'), 'requires Linux and a C compiler')
class CompilerLifetime(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.tmp.cleanup)
        cls.build = Path(cls.tmp.name)
        for name, text in (('root.c', ROOT), ('decoder.c', DECODER), ('owner.py', OWNER)):
            (cls.build / name).write_text(text)
        include = sysconfig.get_path('include')
        if not Path(include, 'Python.h').is_file():
            raise unittest.SkipTest('requires Python development headers')
        lib = sysconfig.get_config_var('LDLIBRARY')
        link = ['-L' + sysconfig.get_config_var('LIBDIR'), '-l' + lib.removeprefix('lib').split('.so')[0]]
        link += shlex.split(sysconfig.get_config_var('LIBS') or '')
        link += shlex.split(sysconfig.get_config_var('SYSLIBS') or '')
        commands = [
            ['cc', '-shared', '-fPIC', '-pthread', '-Wall', '-Werror', '-I' + str(WORKER), str(cls.build / 'root.c'), '-o', str(cls.build / 'control.so')],
            ['cc', '-shared', '-fPIC', '-Wall', '-Werror', str(cls.build / 'decoder.c'), '-o', str(cls.build / 'decoder.so')],
            ['cc', '-pthread', '-Wall', '-Werror', '-I' + include, str(WORKER / 'pack_worker.c'), '-o', str(cls.build / 'nxpack_worker'), *link],
        ]
        for command in commands:
            r = subprocess.run(command, capture_output=True, text=True)
            if r.returncode:
                raise AssertionError(r.stdout + r.stderr)

    def setUp(self):
        self.case_tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.case_tmp.cleanup)
        self.case = Path(self.case_tmp.name)
        (self.case / 'card').mkdir()
        self.owner_log = (self.case / 'owner.log').open('wb')
        self.addCleanup(self.owner_log.close)
        (self.case / 'payload.py').write_text(PAYLOAD)
        self.owner = None
        self.pids = []
        self.addCleanup(self.cleanup_processes)

    def cleanup_processes(self):
        for file in ('pool.pid', 'decoder.pid'):
            path = self.case / file
            if path.exists() and path.read_text().strip():
                pid = int(path.read_text())
                if pid not in self.pids: self.pids.append(pid)
        for pid in self.pids:
            if active(pid): os.kill(pid, signal.SIGKILL)
        if self.owner is not None:
            if self.owner.poll() is None: self.owner.kill()
            self.owner.communicate(timeout=10)

    def start(self, kind):
        self.owner = subprocess.Popen([sys.executable, str(self.build / 'owner.py'), str(self.case), str(TOOLS),
                                       str(self.build / 'nxpack_worker'), str(self.build / 'decoder.so'),
                                       str(self.build / 'control.so'), kind], stdin=subprocess.PIPE,
                                      stdout=subprocess.PIPE, stderr=self.owner_log, text=True)
        self.assertTrue(select.select([self.owner.stdout], [], [], 15)[0], (self.case / 'owner.log').read_text())
        line = self.owner.stdout.readline()
        self.assertEqual(line.strip(), 'ready', (self.case / 'owner.log').read_text())
        for file in ('pool.pid', 'decoder.pid'):
            if (self.case / file).exists(): self.pids.append(int((self.case / file).read_text()))

    def acknowledged(self):
        with (self.case / 'worker.lock').open('r+b') as f:
            try: fcntl.lockf(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except OSError as e:
                if e.errno in (errno.EAGAIN, errno.EACCES): return False
                raise
            return True

    def await_acknowledgement(self):
        end = time.monotonic() + 10
        while not self.acknowledged():
            self.assertLess(time.monotonic(), end, 'compiler descendant retained the generation lease')
            time.sleep(.01)
        self.assertTrue(all(not active(pid) for pid in self.pids), 'acknowledged while a compiler still runs')

    def test_parent_death_stops_inflight_unreal_descendant(self):
        self.start('unreal')
        self.assertGreater((self.case / 'card/writes').stat().st_size, 0)
        self.owner.kill()
        self.owner.wait(timeout=10)
        self.await_acknowledgement()
        size = (self.case / 'card/writes').stat().st_size
        time.sleep(.03)
        self.assertEqual((self.case / 'card/writes').stat().st_size, size)

    def test_cancel_stops_pool_and_shader_decoder_without_killing_unrelated_process(self):
        unrelated = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(60)'])
        self.addCleanup(lambda: (unrelated.kill(), unrelated.wait()) if unrelated.poll() is None else None)
        self.start('shader')
        # The bulk data volume can disappear; private descriptors are sufficient.
        shutil.rmtree(self.case / 'card')
        self.owner.stdin.write('stop\n'); self.owner.stdin.flush()
        self.assertEqual(self.owner.stdout.readline().strip(), 'stopped')
        self.await_acknowledgement()
        self.assertIsNone(unrelated.poll())

    def test_exec_startup_reservation_prevents_early_acknowledgement_and_late_work(self):
        self.start('race')
        self.owner.stdin.write('stop\n'); self.owner.stdin.flush()
        self.assertEqual(self.owner.stdout.readline().strip(), 'stopped')
        self.assertFalse(self.acknowledged(), 'a stopped pre-exec child must retain its inherited lease')
        # A replacement owner must also fail closed while that startup reservation exists.
        import ctypes
        lib = ctypes.CDLL(str(self.build / 'control.so'), use_errno=True)
        lib.begin.argtypes = [ctypes.c_char_p, ctypes.POINTER(ctypes.c_int)]
        fds = (ctypes.c_int * 3)(-1, -1, -1)
        self.assertNotEqual(lib.begin(os.fsencode(self.case / 'worker.lock'), fds), 0)
        self.assertIn(ctypes.get_errno(), (errno.EAGAIN, errno.EACCES))
        os.kill(self.pids[0], signal.SIGCONT)
        self.await_acknowledgement()
        self.assertFalse((self.case / 'ran').exists(), 'revoked startup must not reach Python payload')

    def test_missing_control_descriptor_refuses_work(self):
        ran = self.case / 'ran'
        r = subprocess.run([str(self.build / 'nxpack_worker'), '-c', f'from pathlib import Path; Path({str(ran)!r}).touch()'],
                           env=dict(os.environ, NXPACK_PYHOME=sys.prefix, NXPACK_LIFETIME='1000000:1000001'),
                           capture_output=True, text=True, timeout=10)
        self.assertNotEqual(r.returncode, 0)
        self.assertFalse(ran.exists())

    def test_required_control_cannot_fall_back_to_standalone(self):
        env = dict(os.environ, NXPACK_PYHOME=sys.prefix, NXPACK_LIFETIME_REQUIRED='1')
        env.pop('NXPACK_LIFETIME', None)
        r = subprocess.run([str(self.build / 'nxpack_worker'), '-c', 'raise AssertionError("ran")'],
                           env=env, capture_output=True, text=True, timeout=10)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn('preparation lifetime unavailable', r.stderr)

    def test_missing_required_control_cannot_take_pool_fallback(self):
        script = (
            'import sys\n'
            'sys.path.insert(0, sys.argv[1])\n'
            'from split_pool import PipePool\n'
            'try: PipePool([sys.argv[2]], 1, sys.argv[3])\n'
            'except Exception: open(sys.argv[4], "w").close()\n'
        )
        env = dict(os.environ, NXPACK_LIFETIME_REQUIRED='1')
        env.pop('NXPACK_LIFETIME', None)
        ran = self.case / 'fallback'
        r = subprocess.run([sys.executable, '-c', script, str(TOOLS), str(self.build / 'nxpack_worker'),
                            str(self.case / 'payload.py'), str(ran)], env=env, capture_output=True, text=True, timeout=10)
        self.assertNotEqual(r.returncode, 0)
        self.assertFalse(ran.exists(), 'required lifetime failure was caught as a recoverable pool failure')

    def test_old_worker_cannot_run_required_pool_payload(self):
        sys.path.insert(0, str(TOOLS))
        self.addCleanup(sys.path.remove, str(TOOLS))
        from split_pool import LIFETIME_CHECK
        env = dict(os.environ, NXPACK_LIFETIME_REQUIRED='1', NXPACK_LIFETIME='3:4',
                   NXPACK_LIFETIME_ARMED=str(os.getpid()))
        r = subprocess.run([sys.executable, '-c', LIFETIME_CHECK + '\nraise AssertionError("ran")'],
                           env=env, capture_output=True, text=True, timeout=10)
        self.assertNotEqual(r.returncode, 0)
        self.assertIn('lifetime was not armed', r.stderr)

    def test_standalone_worker_requires_no_preparation_control(self):
        env = dict(os.environ, NXPACK_PYHOME=sys.prefix)
        env.pop('NXPACK_LIFETIME', None)
        env.pop('NXPACK_LIFETIME_REQUIRED', None)
        env.pop('NXPACK_LIFETIME_ARMED', None)
        r = subprocess.run([str(self.build / 'nxpack_worker'), '-c', 'print("standalone")'], env=env,
                           capture_output=True, text=True, timeout=10)
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertEqual(r.stdout.strip(), 'standalone')


if __name__ == '__main__':
    unittest.main()

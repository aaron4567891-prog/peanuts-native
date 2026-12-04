"""A texture handle read from a table in a storage buffer and ORed with a c[2] sampler word is read through the texture and sampler pools (BindlessElimination
GenerateBindlessAccess: a pooled read takes its handle from any source), using synthetic shaders only.
PEANUTS: a test of this fork.

Unreal Engine 4's compute shaders in Hogwarts Legacy read the fog light volumes' light-probe volumes and shadow maps so: the table of handles is a uniform block that
compute reads through its address in c[0], a storage buffer to the translator. The read was removed and answered 0 (the note "Failed to find handle source for
bindless access") by the translator before the update to Banana Native v0.3.26, whose rule for pooled reads keeps it. Needs the translator:
  DMSH_TEST_XLATE=$PWD/dm/gfx/tools/dmsh_xlate_bin/dmsh_xlate python3 -m unittest discover -s dm/tools/tests -p test_table_pool_handle.py -v
No game inputs are used.
"""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

from test_txq_type import DIM_2D, DIM_3D, SAMPLER_1, SLOT_128, base, keep, ldc, sample, shader

SSBO_0 = 0x310          # c[0]: the compute stage's first storage buffer (address, then size)
POOL = 0x40000000       # the handle of the translator's pool arrays (<stage>_t*_cb0_40000000)
REMOVED = 'Failed to find handle source for bindless access'


def ldc0(rd, offset):                                           # LDC.32 Rd, c[0][offset], RZ
    return base('Ldc') | (4 << 48) | (0 << 36) | (offset << 20) | (7 << 16) | (255 << 8) | rd


def table_word(rd, word):                                       # Rd = the 32-bit word at byte `word` of storage buffer 0: LDG.E.32 Rd, [R12:R13 + word]
    return [ldc0(12, SSBO_0), ldc0(13, SSBO_0 + 4), base('Ldg') | (4 << 48) | (1 << 45) | (word << 20) | (7 << 16) | (12 << 8) | rd]


def table_sample(rd, dim, word=8, sampler=SAMPLER_1):           # TEX.B.LZ Rd with the handle (table word | c[2][sampler]) in R6
    return table_word(10, word) + [ldc(11, sampler), base('Lop') | (1 << 41) | (11 << 20) | (7 << 16) | (10 << 8) | 6,
                                   base('TexB') | (1 << 37) | (1 << 31) | (dim << 28) | (6 << 20) | (7 << 16) | (0 << 8) | rd]


@unittest.skipUnless(os.environ.get('DMSH_TEST_XLATE'), 'set DMSH_TEST_XLATE to the offline translator')
class TablePoolHandle(unittest.TestCase):
    def translate(self, code):
        with tempfile.TemporaryDirectory(prefix='table_pool_') as d:
            work = Path(d); (work / 'k.bin').write_bytes(code)
            job = dict(key='k', stage='cs', code=str(work / 'k.bin'), tex={}, img={'0': dict(type='2d', fmt='R32Uint')}, local=[1, 1, 1], debug=True)
            (work / 'jobs.json').write_text(json.dumps([job]))
            r = subprocess.run([os.environ['DMSH_TEST_XLATE'], str(work / 'jobs.json'), d], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
            return json.loads((work / 'k.res.json').read_text())

    def pools(self, res):
        return sorted(t['type'] & 0xff for t in res['textures'] if t['handle'] == POOL and t.get('array', t.get('count', 0)) > 32)

    def test_a_table_word_with_its_sampler_word_reads_the_pools(self):
        for dim in (DIM_2D, DIM_3D):
            with self.subTest(dim=dim):
                res = self.translate(shader(table_sample(9, dim), keep(9)))
                self.assertFalse(any(REMOVED in n for n in res['notes']), res['notes'])
                self.assertEqual(len(self.pools(res)), 2, res['textures'])   # the texture pool and the sampler pool

    def test_a_c2_texture_word_keeps_its_slot(self):
        res = self.translate(shader(sample(9, SLOT_128, DIM_3D), keep(9)))
        self.assertEqual(self.pools(res), [])
        self.assertEqual([(t['handle'] & 0x3fff) * 4 for t in res['textures']], [SLOT_128])


if __name__ == '__main__':
    unittest.main()

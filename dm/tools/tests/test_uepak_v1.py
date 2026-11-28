"""PEANUTS: Unreal Engine 4.20's version 7 pak footer and version 1 shader code archives (Spyro Reignited Trilogy), read without the game's decoder."""
import hashlib
import io
from pathlib import Path
import struct
import sys
import unittest
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'gfx/tools'))
import uepak


def archive_v1(records):
    """A version 1 archive: u32 1, i32 count, per shader {hash 20, u64 offset, u32 size, u32 raw size, u8 frequency}, then the code"""
    head, code = bytearray(struct.pack('<Ii', 1, len(records))), bytearray()
    for raw, fr, packed in records:
        stored = zlib.compress(raw) if packed else raw
        head += hashlib.sha1(raw).digest() + struct.pack('<QIIB', len(code), len(stored), len(raw), fr)
        code += stored
    return bytes(head + code)


def pak_v7(index_off=0, index_size=0):
    """The last bytes of a version 7 pak: key GUID (16), encrypted index flag, magic, version, index offset, index size, index SHA-1"""
    return bytes(16) + b'\0' + struct.pack('<IIQQ', uepak.PAK_MAGIC, 7, index_off, index_size) + bytes(20)


class V1Archive(unittest.TestCase):
    def test_decodes_to_a_version_2_archive(self):
        recs = [(b'LSLG' + b'p' * 300, 3, True), (b'LSLG' + b'v' * 40, 0, False), (b'LSLG' + b'c' * 900, 5, True)]
        b = uepak.archive_v1_decoded(archive_v1(recs))
        a = uepak.archive(b)
        self.assertEqual([fr for *_, fr in a['shaders']], [3, 0, 5])
        self.assertEqual(a['maps'], [])
        for (off, size, raw, _), (data, _, _) in zip(a['shaders'], recs):
            self.assertEqual(size, raw)
            self.assertEqual(b[a['code'] + off:a['code'] + off + size], data)

    def test_a_short_stream_is_refused(self):
        bad = bytearray(archive_v1([(b'LSLG' + b'x' * 200, 3, True)]))
        struct.pack_into('<I', bad, 8 + 20 + 8 + 4, 999)   # the raw size: more than the stream inflates to
        with self.assertRaises(ValueError): uepak.archive_v1_decoded(bytes(bad))

    def test_a_version_2_archive_is_not_taken(self):
        with self.assertRaises(ValueError): uepak.archive_v1_decoded(struct.pack('<5I', 2, 0, 0, 0, 0))


class V7Footer(unittest.TestCase):
    def test_reads_as_a_legacy_pak(self):
        data = b'\0' * 64 + pak_v7(index_off=0, index_size=16)
        enc, ioff, isz, methods, ver = uepak.footer(io.BytesIO(data))
        self.assertEqual((enc, ioff, isz, ver), (0, 0, 16, 7))
        self.assertEqual(methods[0], 'Zlib')
        self.assertIn(7, uepak.LEGACY)


if __name__ == '__main__':
    unittest.main()

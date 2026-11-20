"""Check the v1.1.0 rewritten main's fence retirement with Unicorn (no game files included).
Usage: python check_fence.py <android-pack/main.patched.bin>
"""
import struct
import sys
from pathlib import Path
from threading import Event, Thread

from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_CODE
from unicorn.arm64_const import UC_ARM64_REG_PC, UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X21, UC_ARM64_REG_X22, UC_ARM64_REG_X23, UC_ARM64_REG_X24, UC_ARM64_REG_X25, UC_ARM64_REG_X26


def check(code, ids, completed=(), delayed=(), failed=(), inactive=()):
    start, stop, wait = 0xbb894, 0xbb8f8, 0x16000
    cpu = Uc(UC_ARCH_ARM64, UC_MODE_ARM)
    cpu.mem_map(0xbb000, 0x1000); cpu.mem_write(start, code)
    cpu.mem_map(0x10000, 0x8000)
    def put(addr, fmt, *args): cpu.mem_write(addr, struct.pack('<' + fmt, *args))
    for addr, fmt, v in [(0x10000, 'I' * len(ids), ids), (0x11008, 'QI', (0x12000, 64)), (0x15000, 'Q', (wait,))]: put(addr, fmt, *v)
    for bank in (0, 1):
        put(0x12000 + bank * 80 + 8, 'Q', 0x13000 + bank * 4096)
        put(0x12000 + bank * 80 + 72, 'Q', 0x17000 + bank * 8)
        bits = sum(1 << (k % 64) for k in ids if k // 64 == bank and k not in inactive)
        put(0x17000 + bank * 8, 'Q', bits)
    for reg, val in [(UC_ARM64_REG_X21, len(ids)), (UC_ARM64_REG_X22, 0), (UC_ARM64_REG_X23, 80), (UC_ARM64_REG_X24, 0x10000), (UC_ARM64_REG_X25, 0x11000), (UC_ARM64_REG_X26, 0x15000)]: cpu.reg_write(reg, val)
    fences = {k: Event() for k in ids}; waiting = Event(); calls = []
    for k in completed: fences[k].set()
    def signal():
        if waiting.wait(1):
            for k in delayed: fences[k].set()
    thread = Thread(target=signal) if delayed else None
    if thread: thread.start()
    def sync(u, pc, size, data):
        k = (u.reg_read(UC_ARM64_REG_X0) - 0x13000) // 64
        timeout = u.reg_read(UC_ARM64_REG_X1); assert k in ids and timeout in (0, (1 << 64)-1)
        calls.append((k, bool(timeout)))
        if k in failed: result = 3
        elif fences[k].is_set(): result = 0
        elif timeout:
            waiting.set(); result = 1 if fences[k].wait(1) else 2
        else: result = 2
        u.reg_write(UC_ARM64_REG_X0, result); u.reg_write(UC_ARM64_REG_PC, 0xbb8e0)
    cpu.hook_add(UC_HOOK_CODE, sync, begin=wait, end=wait)
    cpu.emu_start(start, stop, count=1000)
    if thread: thread.join()
    assert cpu.reg_read(UC_ARM64_REG_PC) == stop
    return cpu.reg_read(UC_ARM64_REG_X22), calls


if __name__ == '__main__':
    with Path(sys.argv[1]).open('rb') as f:
        f.seek(0xbb894); code = f.read(0xbb8f8 - 0xbb894)
    assert check(code, [37]) == (0, [(37, False)])
    assert check(code, [37, 96], delayed=[37]) == (1, [(37, True), (96, False)]), 'an older pending fence must wait for its real signal'
    assert check(code, [37, 96], completed=[37, 96]) == (2, [(37, True), (96, False)])
    assert check(code, [37, 96], failed=[37]) == (0, [(37, True)])
    assert check(code, [37, 96], inactive=[37]) == (0, [])
    print('Fence retirement: delayed, already complete, pending newest, failed, inactive all passed')

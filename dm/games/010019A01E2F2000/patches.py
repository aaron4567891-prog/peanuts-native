# Original Switch 1.1.0. Three timestamp queries rotate through current, pending and free.
# The render context increments its completed serial only for successful nvnSyncWait results.
# Leave the newest fence polled; wait for older submissions instead of borrowing a fourth query.
# A bank holds 64-byte sync objects. Fold the bitmap word index into the load and reuse the
# bank address, leaving room for the timeout selection without moving the call or its result check.
CUTS = {
    '8275fbe1ec5191c279f3a943ad8524f4': [
        (0xbb8ac, '2cfd43d3', '2c7d45d3', 'bitmap word index: ubfx x12,x9,#5,#27'),
        (0xbb8b0, '8c697e92', 'a102164b', 'remaining submissions: sub w1,w21,w22'),
        (0xbb8b4, '0b29b79b', '0829b79b', 'retain bank address: umaddl x8,w8,w23,x10'),
        (0xbb8b8, '6b2540f9', '0b2540f9', 'load bitmap from retained bank: ldr x11,[x8,#72]'),
        (0xbb8bc, '6b696cb8', '6b796cb8', 'load indexed bitmap word: ldr w11,[x11,x12,lsl #2]'),
        (0xbb8c8, '0829b79b', '3f080071', 'older fence remains: cmp w1,#2'),
        (0xbb8cc, 'e1031faa', 'e1339fda', 'nvnSyncWait timeout: UINT64_MAX for older fences, zero for newest'),
    ],
}
BINDING = [{'what': 'GPU timing query pool: retire older real fences before reusing a query', 'now': 'build', 'goal': 'game', 'purpose': 'race',
            'why': 'Three query slots and the command manager retirement loop are game invariants, not a reason to make all NVN polls block.',
            'checked': 'Switch v131072 main; Flip 2 pre-fix fault at main+0x115a2c'}]

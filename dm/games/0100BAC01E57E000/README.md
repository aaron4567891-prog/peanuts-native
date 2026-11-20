# Ys X: Nordics (`0100BAC01E57E000`)

This profile is for the **original Switch release**, not Proud Nordics. The retail application CNMT identifies base version `v0`; its control NACP reports `1.0.0`. The 64-bit executable uses NVN and Nintendo SDK 17.5.8. Only the three module build IDs in [game.tsv](game.tsv) are registered. The base RomFS contains 52,749 files, including 9,039 loose `.nvn` files with GLSLC headers.

The full RomFS and `main` scan found 3,136 distinct shader keys: 1,228 vertex, 1,867 pixel and 41 compute. Of these, 3,118 come from RomFS and 18 from `main`. The 2,456 vertex/pixel pairs are the splitter's input cover, not draws observed in-game. Build an isolated APK with `-PnxGames=0100BAC01E57E000`; this is not a default Android title.

## Guest memory

`nninitStartup` rounds free memory down to 2 MiB and subtracts `0x42800000` before calling `SetMemoryHeapSize` at `main+0x8c1a84`. With a `0xCD500000` application pool the upper bound is `0x8ac00000`. Separately, `main+0x8c45f0` loads `0x42800000`; this is stored at object offset `0x74b8`, reloaded as the allocator's size argument at `main+0x8c4744`, multiplied by ten and passed to `AllocateAddressRegion` at `main+0x8c59e4`. The profile leaves 2.25 GiB for the heap and 16 GiB for alias mappings, including that `0x299000000`-byte reservation. These are virtual limits, not physical RAM measurements.

## Status

On a Retroid Pocket Flip 2, a fresh game reached player control aboard the Adamas. Holding forward for two seconds moved Adol and triggered NPC proximity text. The baseline is **not visually clean**: the difficulty menu intermittently displays grey rectangles instead of letters.

The baseline log reports two additional 1,048,576-entry guest texture pools, at host bases `0x100000` and `0x200000`. The generated library uses direct sampled textures and storage images; it has no shader binding that indexes the GPU's bindless texture pool. Those additional pools exceed the baseline CPU registry's 20-bit range. The Android host backports the descriptor fix from `c08a005e58`: it stores registrations in sparse pages and resolves guest handles against the executing queue's pools. The evidence establishes that this code path is relevant, not that the menu has been fixed; that requires a same-menu handheld comparison.

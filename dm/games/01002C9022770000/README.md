# Trails in the Sky 1st Chapter (`01002C9022770000`)

**Android: 1.0.4 player-tested through Elize Highway on Flip 2.** [game.tsv](game.tsv) registers Switch updates 1.0.4 (`v196608`, SDK 19.3.13) and 1.0.8 (`v458752`, SDK 21.4.4). The base game contains 16,268 loose `.nvn` files under `asset/nx/shader`; this is an input-file count, not a count of translated shaders or a rendering result.

The merged 1.0.4 split yielded 6,600 distinct shader keys. All 6,600 translated and were read back from the Android Vulkan library (`f20f62a0ebfb`) with no missing or extra keys. The pair tables are static matches, not a record of draws made on a handheld.

The 1.0.8 split contributed 6,602 shader keys. The two captures share 6,591 keys; the map tags the nine keys exclusive to 1.0.4 and the eleven exclusive to 1.0.8 by version. Prepare still requires every key for the selected version. This table contains identities and source locations, not shader programs or a gameplay result for 1.0.8.

The update's `nninitStartup` (`main+0x467710`) subtracts `0x48200000` from available memory rounded down to 2 MiB, then calls `SetMemoryHeapSize`. With a `0xCD500000` application pool the upper bound is `0x85200000`. Separately, `main+0x46a240` supplies `0x48200000` to the allocator, which multiplies it by ten and requests `0x2d1400000` bytes of virtual address space at `main+0x46b5c8`. The profile leaves 2.25 GiB for the heap and 16 GiB for alias mappings. These are virtual reservations, not measured physical RAM usage.

On a Flip 2 (Adreno 650, Turnip v27.0.0-R1), a fresh save reached “Head to the City of Rolent”. The original build showed one-frame ground flicker. The first chapter’s `e356305a9fe7e4de` and the second chapter’s `eb824d256484ca7f` translate to the same 3,008-byte shadow-depth shader, so the Turnip D16 pass split recognizes both. The player reported clean graphics on the patched build. The recorded route did not reproduce the original camera view; this is not an all-scenes or all-devices claim.

For the opening route, launch with an empty isolated save and `DM_KEYS=@<path-to-new-game.keys>`. [new-game.keys](new-game.keys) contains 232 physical input changes plus the title-menu confirm at frame 3100 (observed window 3000–3194). All 233 steps loaded on the patched run, but the controller also supplied physical input, so it was not an unattended replay.

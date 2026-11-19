# Trails in the Sky 1st Chapter (`01002C9022770000`)

**Android: bring-up, not yet verified playable.** Only Switch update 1.0.4 (`v196608`) is registered. It uses NVN and SDK 19.3.13; the module IDs are in [game.tsv](game.tsv). The base game contains 16,268 loose `.nvn` files under `asset/nx/shader`; this is an input-file count, not a count of translated shaders or a rendering result.

The merged 1.0.4 split yielded 6,600 distinct shader keys. All 6,600 translated and were read back from the Android Vulkan library (`f20f62a0ebfb`) with no missing or extra keys. The pair tables are static matches, not a record of draws made on a handheld.

The update's `nninitStartup` (`main+0x467710`) subtracts `0x48200000` from available memory rounded down to 2 MiB, then calls `SetMemoryHeapSize`. With a `0xCD500000` application pool the upper bound is `0x85200000`. Separately, `main+0x46a240` supplies `0x48200000` to the allocator, which multiplies it by ten and requests `0x2d1400000` bytes of virtual address space at `main+0x46b5c8`. The profile leaves 2.25 GiB for the heap and 16 GiB for alias mappings. These are virtual reservations, not measured physical RAM usage.

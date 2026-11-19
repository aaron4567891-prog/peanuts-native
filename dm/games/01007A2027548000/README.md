# Trails in the Sky 2nd Chapter (`01007A2027548000`)

<!-- PEANUTS: local Android bring-up profile. -->

Switch update 1.0.3 (`v327680`), Nintendo SDK 21.4.4, ARM64, NVN. `main` imports Nintendo's movie module (`subsdk0`); the host supplies `rtld`. The NPDM declares 16 MiB of system resources. Before `nnMain`, the game requests a `0x81200000`-byte heap and an `0x2d1400000`-byte address region after roughly 1 GiB of SDK allocations. The profile reserves 2.25 GiB for the heap and 16 GiB of virtual address space for alias mappings; the provisional 128 MiB heap and 4.375 GiB alias caps stopped startup.

**Android status: bring-up.** Native boot, controllable gameplay in Rolent, audio, saving and manual reload were exercised on a Retroid Pocket Flip 2 (Adreno 650, Turnip T30). At unchanged graphics settings, the stationary Rolent gate measured 48.4 displayed FPS with the pacing change below, up from about 35. Locked 60 FPS and texture stability throughout the city are not verified. Use a dump with update 1.0.3. The default Android profile roster includes Trails; pass `-PnxGames=01007A2027548000` for a Trails-only build. The base release is not registered.

## Rewrite and shaders

- The full 1.0.3 scan covers 134,631 RomFS files and finds 11,340 unique shaders: 2,116 vertex, 9,181 pixel and 43 compute. `shader_files.tsv` keeps every shader-bearing file for the Android targeted split, including copies not named in the map.
- `main+0x34ae60` branches to its own store-exclusive. The Android rewriter relocates that branch within the exclusive window; the occupied path executes `clrex` before branching out.
- RomFS `.nvn` files and `main` contain GLSLC outputs. [One compute output's code starts past its nominal control length](../../../docs/reference/shaders.md#glslc-outputs-in-main-and-in-loose-files). The splitter reads the section offset to recover its code header instead of passing constant data to the translator.
- The game reads the texture builder's depth/stencil mode during startup. The host returns the builder's stored aspect rather than the unimplemented dispatch's zero return.
- `vk_prewarm.bin` contains 494 pipeline keys (460 graphics, 34 compute) from the Flip 2 opening and Rolent runs, not shader binaries. With a fresh Vulkan pipeline cache, loading the same Rolent save added 11,780 skipped draws without the seed and zero after prewarm completed with it. The seed does not cover every scene or change steady-state frame rate.
- Turnip needs a render-pass boundary after the D16 shadow-cache stitch (`eb824d256484ca7f`), before the subsequent casters test against its depth. On the Flip 2, the combined pass produced intermittent checkerboard shadows on Elize Highway; the split produced zero flashes in 2,833 captured frames. Both draws and the original graphics settings are retained.
- On the tested Turnip T30 build for Adreno 650 with host-signalled timelines, skip only the present thread's CPU wait before taking the queue lock. The Vulkan submission still waits for the frame's timeline value. In Rolent, this removed the Android producer wait under the queue lock; `DM_VK_PRESENT_PREWAIT=1` restores the prior behavior.

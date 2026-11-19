# Trails in the Sky 2nd Chapter (`01007A2027548000`)

<!-- PEANUTS: local Android bring-up profile. -->

Switch update 1.0.3 (`v327680`), Nintendo SDK 21.4.4, ARM64, NVN. `main` imports Nintendo's movie module (`subsdk0`); the host supplies `rtld`. The NPDM declares 16 MiB of system resources, and `main` sets a heap. The memory layout is the profile survey's estimate until the heap request is measured on Android.

**Android status: bring-up; gameplay is not verified.** Use a dump with update 1.0.3. The default Android profile roster includes Trails; pass `-PnxGames=01007A2027548000` for a Trails-only build. The base release is not registered.

## Rewrite and shaders

- The full 1.0.3 scan covers 134,631 RomFS files and finds 11,340 unique shaders: 2,116 vertex, 9,181 pixel and 43 compute. `shader_files.tsv` keeps every shader-bearing file for the Android targeted split, including copies not named in the map.
- `main+0x34ae60` branches to its own store-exclusive. The Android rewriter relocates that branch within the exclusive window; the occupied path executes `clrex` before branching out.
- RomFS `.nvn` files and `main` contain GLSLC outputs. [One compute output's code starts past its nominal control length](../../../docs/reference/shaders.md#glslc-outputs-in-main-and-in-loose-files). The splitter reads the section offset to recover its code header instead of passing constant data to the translator.

Device verification should cover a cold boot, the first controllable 3D scene, audio and input, and save/reload using a separate test save.

# The Legend of Heroes: Trails through Daybreak II (`0100F6701FED4000`)

**Status: early field control verified on AYN Thor; still bring-up.** The base NACP reports 1.0.0 (`v0`); no updates are registered. The 64-bit executable uses NVN and Nintendo SDK 17.5.6. `main` imports the movie module `subsdk0`; the host supplies `rtld`.

## Thor hardware checkpoint

On Adreno 740 / Turnip v27.0.0-R1, five of eight baseline before-present readbacks contained colored rectangles. In the stationary recap recording the red corner appeared in **72/452** baseline frames versus **0/602** on `c08a005e58`; materially mismatching dialog frames fell from **148 to 0**.

The game uses three 1,048,576-entry texture pools. The old Vulkan backend discarded registrations outside the first range and let texture-base bits enter the sampler field. In the baseline trace the final composite's ID 386 changed from 1920×1080 to 640×360, and UI draw 3's ID 393 from a 4096² font atlas to a 64² image. After resolving raw handles against the executing queue's pool, the composite and font sources were the expected dimensions in **8/8** traced frames each.

See [Rotating texture pools select the wrong image](../../../docs/reference/rendering.md#rotating-texture-pools-select-the-wrong-image) for the shared Vulkan fix.

Fresh New Game → Normal → decline import → skip recap → office event skip reached the field and save tutorials. After both were dismissed, 1.5 seconds of forward stick input moved Van from the middle of Montmart Bistro to the opened door with NPCs and HUD visible (20-second, 602-frame recording). A second 3-second input moved him onto the cobbled street outside, with building surfaces, shadows and the “Gather info in Riverside” HUD visible. This verifies early field control, not save/load, combat, water, or sustained playability.

**Repeat the input route to the Bistro door:** from this profile directory, run `python bistro_route.py /path/to/peanuts-six-native-20261120 /path/to/new-output`. The checkpoint kit must supply `step.py` and inspected English Thor reference PNGs in `thor/` (names and normalized crops in [the route](bistro_route.py)); neither game images nor saves are distributed.

Use an authorized, charged Thor with the isolated `dev.nxnative.android.sixnativedaybreak` build, matching display/layout, fresh English base game, and **New Game already highlighted**, without another operator sending inputs. The route waits for the first office line rather than sending buttons through the movie. `step.py` checks the device/session, foreground title and reference crop before input. On failure inspect the last capture; do not bypass the guard. A completed route only records inputs: inspect `bistro-end.png` and record movement separately to judge player control. The constituent inputs were observed on hardware; an unattended end-to-end run of this script has not been verified.

## Shaders

The base RomFS contains 116,349 files. All 13,263 loose `asset/nx/shader/*.nvn` files start with GLSLC output magic. `pac/nx/shaders.pac` is an `FPAC` archive; every named entry was compared byte for byte with its loose counterpart. Its entire 937,548,248-byte payload duplicates the loose shaders. The similarly named `.glsl` files are not the compiled shader library.

The full split of `main` and the base RomFS produced **4,471 distinct programs**: 885 vertex, 3,539 pixel, 37 compute, five hull and five domain. Of those, 4,453 came from the asset files and 18 from `main`. Each package record was rehashed against `shader_map.tsv`. The 1,750 vertex/pixel rows cover the inputs of two pixel shaders for 875 single-stage vertex programs; they are **not** observed draw pairs.

The Android library (`f20f62a0ebfb`, input fingerprint `51ae1c34292a`) contains exactly those 4,471 keys, with no missing, extra or failed translations. All 11,355 stored module variants were read back, decompressed and passed `spirv-val --target-env vulkan1.3`. `vk_delta.tsv` records the resulting per-key hashes, not game code.

The water materials contain 52 hull and 52 domain shader occurrences (five distinct keys per stage). The guest hull programs declare three **output** vertices, not an input patch size. All domain sources declare `layout(triangles) in;` with default equal spacing and CCW winding. The matched GLSLC binaries and the ten Android modules were checked: all passed `spirv-val --target-env vulkan1.3`; the domain modules use Vulkan's inverted vertex order. No static hull/domain pair or on-device water draw has been confirmed.

## Memory

`main.npdm` declares 16 MiB of system resources. In `nninitStartup`, `main+0x4e2e64` calls `SetMemoryHeapSize` with available pool memory rounded down to 2 MiB minus `0x4be00000` bytes, at most `0x81600000` for this profile. At `main+0x4e6cc4`, the allocator separately requests `10 × 0x4be00000` (`0x2f6c00000`) bytes of **virtual address space**, not physical RAM. The 16 GiB alias region and 2.25 GiB heap accommodate those static requests; actual runtime usage has not been measured.

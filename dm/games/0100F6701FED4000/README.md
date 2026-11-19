# The Legend of Heroes: Trails through Daybreak II (`0100F6701FED4000`)

<!-- PEANUTS: host-side bring-up for the Switch base release. -->

**Status: host bring-up only.** The base NACP reports 1.0.0; the content version is `v0`. No updates are registered. The 64-bit executable uses NVN and Nintendo SDK 17.5.6. `main` imports the movie module `subsdk0`; the host supplies `rtld`. Native Android boot, graphics, audio, input, saves and gameplay have not been verified.

## Shaders

The base RomFS contains 116,349 files. All 13,263 loose `asset/nx/shader/*.nvn` files start with GLSLC output magic. `pac/nx/shaders.pac` is an `FPAC` archive; every named entry was compared byte for byte with its loose counterpart. Its entire 937,548,248-byte payload duplicates the loose shaders. The similarly named `.glsl` files are not the compiled shader library.

The full split of `main` and the base RomFS produced **4,471 distinct programs**: 885 vertex, 3,539 pixel, 37 compute, five hull and five domain. Of those, 4,453 came from the asset files and 18 from `main`. Each package record was rehashed against `shader_map.tsv`. The 1,750 vertex/pixel rows cover the inputs of two pixel shaders for 875 single-stage vertex programs; they are **not** observed draw pairs.

The Android library (`f20f62a0ebfb`, input fingerprint `51ae1c34292a`) contains exactly those 4,471 keys, with no missing, extra or failed translations. All 11,355 stored module variants were read back, decompressed and passed `spirv-val --target-env vulkan1.3`. `vk_delta.tsv` records the resulting per-key hashes, not game code.

The water materials contain 52 hull and 52 domain shader occurrences (five distinct keys per stage). The guest hull programs declare three **output** vertices, not an input patch size. All domain sources declare `layout(triangles) in;` with default equal spacing and CCW winding. The matched GLSLC binaries and the ten Android modules were checked: all passed `spirv-val --target-env vulkan1.3`; the domain modules use Vulkan's inverted vertex order. No static hull/domain pair or on-device water draw has been confirmed.

## Memory

`main.npdm` declares 16 MiB of system resources. In `nninitStartup`, `main+0x4e2e64` calls `SetMemoryHeapSize` with available pool memory rounded down to 2 MiB minus `0x4be00000` bytes, at most `0x81600000` for this profile. At `main+0x4e6cc4`, the allocator separately requests `10 × 0x4be00000` (`0x2f6c00000`) bytes of **virtual address space**, not physical RAM. The 16 GiB alias region and 2.25 GiB heap accommodate those static requests; actual runtime usage has not been measured.

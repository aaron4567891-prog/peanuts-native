<!-- PEANUTS: Peanuts-only profile, provisional -->
# Spyro Reignited Trilogy (`010077B00E046000`)

Switch update 1.01 (`v65536`) over the base game 1.0 (`v0`), SDK 6.4.0. Toys for Bob's game on Unreal Engine 4.20 with NVN and Wwise. The registered modules are `main`, `subsdk0` (NintendoSDK_movie) and `sdk`. The base game alone is not registered.

## Status

Provisional profile for Android bring-up. On an AYN Thor (Turnip) it builds on the phone, boots, plays its logo movies and reaches the title screen's movie (the host's end-of-stream time fix, `dm/host/hle_movie.c` `md_out_pts`, Spyro only). The first start drew glitches while pipelines were made; the seed list `vk_prewarm.bin` (local, not committed), made with `dm/tools/vk_prewarm.py seed 010077B00E046000` from that device's `vk_pipelines.keys` (283 keys: 273 graphics, 10 compute), makes those pipelines ahead on a start without a cache.

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v65536` | 1.01 | `d2775fafcf4835cbd8f3742fed923e8b` |

The update NSP (9.4 GB) cannot be used alone: its RomFS is a patch (BKTR) over the base game's. Import both NSPs into one `.nup` ([NEW-GAME.md](../../../peanuts-docs/development/NEW-GAME.md) step 1); the result holds the update's whole RomFS, 15.1 GB.

## Shaders

The RomFS has three version 7 paks (`Falcon/Content/Paks/pakchunk0-2-Switch.pak`, 12.6 GB, index not encrypted, Zlib blocks) and 77 `.mp4` movies. The shader code is in two version 1 shader code archives in `pakchunk0-Switch.pak`, not inline in the cooked packages:

- `ShaderArchive-Global-GLSL_SWITCH.ushaderbytecode`: 5.6 MB, 1,303 shaders.
- `ShaderArchive-Falcon-GLSL_SWITCH.ushaderbytecode`: 287 MB, 56,353 shaders.

Each shader is one zlib stream holding an LSLG record. The split decodes them itself (`dm/gfx/tools/uepak.py` `v1_archives`), so no game decoder or Mac host is needed, on the PC or on the phone. The split gave 56,983 shaders (52,605 pixel, 3,874 vertex, 463 compute, 41 geometry; 55,698 game, 1,285 global) and 3,874 variation pairs, in 3 minutes 39 seconds on a Windows PC from the `.nup`.

Before this game the pak reader took versions 4, 8 and 11 only, and turned a version 7 pak away without a line, so the first split gave 0 shaders.

## Memory

The survey's Unreal preset (64 GB alias region). `main` imports `AllocateAddressRegion`, `IsVirtualAddressMemoryEnabled` and `SetMemoryHeapSize`; the NPDM declares 16 MB of system resource. Not checked on a device.

## Open

- Boot, rendering, frame rate and memory on a device (system driver and Turnip).
- The base game alone (`v0`).

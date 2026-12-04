<!-- PEANUTS: new profile, verified on AYN Thor -->
# Metroid Prime 4: Beyond (`010019A01E2F2000`)

Retro Studios' engine (little-endian RFRM forms, same engine family as Metroid Prime Remastered: `MaterialArchive.arc` and `.pak`/`.patch` archives), Switch 1 update 1.1.0 (`v131072`) over base 1.0.0 (`v0`), Nintendo SDK 19.3.15, NVN. Modules `main`, `subsdk0` (SDK movie library), and `sdk`. The NPDM declares 0 MiB of system resources (`sys_resource 0x0`).

## Status

Playable at 60 fps on Android (AYN Thor, Snapdragon 8 Gen 2, Turnip 27.0.0-R2) with Direct NSP Prepare and launch. Verified through opening cinematic, canyon combat, Arm Cannon / Missiles, Scan Visor depth-stencil readback, Morph Ball, and checkpoint reload over a 19-minute session (> 12 minutes active controllable gameplay) with zero crashes and zero observed visual glitches.

## Tested on

- **AYN Thor (Snapdragon 8 Gen 2, Adreno 740, 12 GB RAM, Android 13, 120 Hz panel / 117.95 Hz measured), Turnip 27.0.0-R2 (Mesa 27.0.0-devel git-2648b2059f, Vulkan 1.4.6.1, driver version `0x6863063`):**
  - On-device Direct NSP Prepare (base `v0` + update `v131072`, zero `.nup` copy): targeted split matched all `146` shader-bearing files byte-for-byte; all `259,989` shaders translated and packed with zero errors (`libnxpack.so` + `nxpack_worker` mimalloc pre-init).
  - First-boot cold session (`19 min`, `66,000+` frames, `> 12 min` active controllable gameplay): locked **58.97 fps** measured via SurfaceFlinger `--latency` over 32.95 s (`1,944` frames, `p50=16.96 ms`, `p95=16.96 ms`, `p99=25.44 ms`, `max=25.44 ms`, `96.5%` 2x panel grid, `0` stalls > 100 ms); host timing `59.0 fps`, GPU `p50=2.98-4.10 ms` / `p95=5.92-8.20 ms` at `224-533` draws/frame; `757` graphics + `6` compute pipelines (`0` failed); `124,000` audio callbacks with `0` underruns (`0.0 ms` zero-padded); peak footprint `2,864 MiB`.
  - Visual checks across 16+ inspected captures: crisp lighting, volumetric fire/smoke/sparks, wet rock specular/normal maps, Arm Cannon, Morph Ball dynamic cyan light, and clean Scan Visor green target outlines with zero dark squares or material flicker.
  - Warm second launch reused the saved pipeline cache (`476` graphics + `6` compute pipelines loaded in `54 ms`, `0` misses).
- **AYN Thor, Qualcomm system driver (Adreno Vulkan Driver `69e13475cb`, 512.676.53):**
  - Forced via `DM_VK_DRIVER=` (bypassing the profile's Turnip recommendation): booted cleanly to the animated 3D main menu at `59.2 fps` (`12` graphics pipelines, `0` failed, `1,488 MiB`). Turnip remains recommended via the profile's `recommend` rule for pre-512.800 Qualcomm drivers.

## Builds

| Version | Module | Build ID |
|---|---|---|
| 1.1.0 (`v131072`) | `main` | `8275fbe1ec5191c279f3a943ad8524f4` |
| 1.1.0 (`v131072`) | `subsdk0` | `9c8b2c03854ffda4e33614d6f42d4a64` |
| 1.1.0 (`v131072`) | `sdk` | `0cc95d4d30133833d7df439a890414de` |

## Shaders

`MaterialArchive.arc` and the `.pak`/`.patch` archives contain zstd-compressed Retro SNVN records with 60-byte ADIR entries. The split over merged 1.1.0 RomFS (445 files) and `main` finds 259,989 distinct shaders: 129,992 vertex, 129,972 pixel, 19 geometry, and 6 compute (129,972 vertex/pixel pairs, 6 compute answers). `shader_files.tsv` lists the 146 shader-bearing files for Fast Prepare.

## Memory

4 GB layout (`mem_reserve 0x100000000`, `mem_alias 0x10000000`, `mem_stack 0x10000000`, `app_pool 0xCD500000`, `sys_resource 0x0`), matching Metroid Prime Remastered. Peak observed footprint in live combat was `2,864 MiB`.

## Open

- Qualcomm system driver (512.676.53) was only checked through the animated main menu; extended 3D gameplay on Qualcomm system drivers is unverified and Turnip is recommended by the profile on pre-512.800 Qualcomm builds.
- Extended progression beyond the opening Galactic Federation research base courtyard (later biomes and bosses) has not been played yet.
- First launch without a bundled `vk_pipelines.keys` triggers full pair prewarm (`129,972` pairs) unless skipped via "Play anyway"; subsequent launches reuse the cached pipelines (`54 ms`).

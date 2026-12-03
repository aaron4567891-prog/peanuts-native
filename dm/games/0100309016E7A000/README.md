<!-- PEANUTS: Android profile and verification for Demon Slayer -Kimetsu no Yaiba- The Hinokami Chronicles. -->
# Demon Slayer -Kimetsu no Yaiba- The Hinokami Chronicles

The base title ID is `0100309016E7A000`. The Android profile targets update 1.53 (`v589824`), main build `14c878ecca9d7cb5b57e9b492b1bdb92`. The game uses Unreal Engine 4 (PAK v9 + IoStore TOC v2) with NVN and Nintendo SDK 10.4.0. It loads `main`, `subsdk0` (NintendoSDK movie), and `sdk`.

## Status

Verified playable on Android at both default 30 fps and selectable 60 fps (`1.00x` real-time pace), with on-device Direct NSP Prepare, save creation, live `60 -> 30 -> 60` switching, and active 3D combat tested with zero graphical glitches.

## Tested on

- **AYN Thor (Snapdragon 8 Gen 2, Adreno 740, Android 13) - Turnip 27.0.0-R2 (`0x6863063`):**
  - On-device Direct NSP Prepare (base `v0` + update `v589824`, zero `.nup` copy): targeted split matched byte-for-byte in `14 s` (`57,982` shaders), full Prepare completed cleanly.
  - First-boot shader prewarm: `12,863` shader parts compiled in `104.3 s` (`0` failed, cached on disk).
  - 54-minute session (`45,600+` logged frames, `> 10 min` active controllable combat against Sabito on Mt. Sagiri including Light Attack combos, Chase Dash, Quick Step, Guard, Water Breathing Eighth Form: Waterfall Basin, Second Form: Water Wheel, pause menu, and live `60 -> 30 -> 60` switching) with zero crashes and zero visual glitches.
  - SurfaceFlinger `--latency` at 30 fps (default): `29.77 fps` (`33.26 s`, `991` frames, `p50=33.58 ms`, `p99=33.59 ms`, `99.9%` 2x on `60.00 Hz` panel, `0` stalls > 100 ms).
  - SurfaceFlinger `--latency` at 60 fps (`fps_cap=60`, live switch): `59.56 fps` (`33.28 s`, `1,983` frames, `p50=16.79 ms`, `p99=16.79 ms`, `100.0%` 1x, `0` stalls > 100 ms); host pace log confirmed `1.00x` real-time game speed (`0.998` of real time).
  - Pipelines / audio / memory: `861` graphics + `8` compute pipelines (`0` failed), `134,000` audio device callbacks (`0` steady-state underruns), peak footprint `2,985 MiB`, GPU recording-to-end `p90=10.9 ms` at 60 fps.
- **AYN Odin 2 (Snapdragon 8 Gen 2, Adreno 740, Android 13) - Qualcomm system driver (`1a285a84ae`):**
  - On-device Direct NSP Prepare completed in `6 min 15 s`.
  - Booted cleanly through autosave and loading into the animated `Ver. 1.53` title screen at `29.9 fps` (`106` graphics + `8` compute pipelines, `0` failed, `1,815 MiB` footprint, `0` audio underruns).

## Builds

- Update `1.53` (`v589824`): `main=14c878ecca9d7cb5b57e9b492b1bdb92`, `subsdk0=2c35246689bc9c3d21b19cebedd74646`, `sdk=204eaef83fe5e5617d0787c8ef01a080`.
- Full shader split: `57,982` shaders (`635` compute, `142` geometry, `44,342` pixel, `12,863` vertex; `12,863` variation pairs; `55,780` game, `1,519` global, `683` engine).
- Targeted Fast Prepare (`DM_SPLIT_TARGETED=1`): matches full split byte-for-byte (`33.6 s` targeted vs `57.5 s` full on PC).
- `dm/gfx/tools/uepak.py` (`inline_shaders` for PAK v9): updated to recognize unencrypted v9 paks carrying `GlobalShaderCache-` alongside IoStore export bundles (`.utoc`/`.ucas`).
- Memory budget: `mem_reserve 0xF0000000`, `mem_alias 0xC8000000`, `mem_stack 0x10000000`, `app_pool 0xCD500000`, `sys_resource 0x1000000` (16 MiB matching `main.npdm`).
- Frame rate modes: default 30 fps with 60 fps selectable (`fps_modes 30,60`, `present_interval display`) via reviewed FPSLocker Warehouse 1.53 timing rows (`bUseFixedFrameRate` clear, `CustomTimeStep` disable, `t.MaxFPS`, `r.VSync` clear).

## Open

- Qualcomm system driver was verified through boot and the animated title screen (`0` failed pipelines); extended 3D combat soak and 60 fps testing were completed on Turnip 27.0.0-R2.
- Only update `1.53` (`v589824`) is profiled; earlier game versions are untested.

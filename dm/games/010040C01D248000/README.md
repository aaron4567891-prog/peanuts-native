<!-- PEANUTS: new profile, not on the release list -->
# The Legend of Heroes: Trails through Daybreak (`010040C01D248000`)

Nihon Falcom ED9 engine (same engine family as Trails through Daybreak II and Trails beyond the Horizon), rendering with NVN. Update 1.0.1 (`v65536`) over base 1.0.0 (`v0`), Nintendo SDK 15.3.2. `main` (`DT_NEEDED`) imports `nnSdk.nss` (`sdk`) and `multimedia.nss` (`subsdk1`, `NintendoSDK_movie-15_3_2-Release`); `subsdk0` is a duplicate `nnSdkJp` module not imported by `main` and is omitted from `modules`. The NPDM declares 16 MiB of system resources (`sys_resource 0x1000000`).

## Status

**Plays on a test app, on Turnip, from New Game through Edith Old Town and Edith Riverside at 30 and 60 fps. Not on the release list.**

On an AYN Thor (QCS8550 / Adreno 740, 12 GB RAM, Android 13) with Turnip 27.0.0-R2 ([Tested on](#tested-on)), the test app imported base 1.0.0 (`v0`) and update 1.0.1 (`v65536`) NSZ dumps into one `.nup` and prepared the pack on the device via Fast Prepare: 12,123 of 12,123 shader files scanned, 4,209 of 4,209 shaders translated (10,655 SPIR-V modules, 110.4 MiB) in 41 s, 0 undecoded bindings, final pack 132.8 MiB.

A fresh English New Game on Normal played through the title screen, difficulty selection, opening scenes, underground fog tunnel, tutorials, Edith Old Town (streets, Melrose Kiosk, Montmart Bistro, bus stop), and Edith Riverside (canal promenade, Cafe & Bar Bermotti, Blue Score Live House, stone canal bridge) over a 33-minute session (20m 42s in-game clock, over 12 minutes of active controllable 3D gameplay, 109,484 frames presented).

- **Rendering (Turnip 27.0.0-R2):** Clean across every checked screen (title, menus, save/load thumbnails, opening scenes, Old Town streets and shadows, Riverside sky, canal water ripples, bridges, buildings, NPCs, lighting). No graphical glitches, no unregistered texture IDs, 0 crashes, 0 GPU hangs, 0 unexpected `[RED]` lines (only the 13 expected Android Metal stubs).
- **Save and load:** Manual save to Slot 1 (Edith Old Town) and manual reload verified in-session; manual save to Slot 2 (Edith Riverside, 000:20:42) verified across a full restart.
- **Frame rate (30 and 60 fps):** The game holds itself to 30 fps (`SetTargetFps` at `main+0x310c34` writes `w1` to `[x0, #0x34]`, where `x0 = *(main + 0x548b80)` via GOT `0x5410f8`, and the frame loop at `main+0x310894` computes `1.0 / target_fps` and steps by clamped elapsed wall time). The profile configures `fps_limit 30`, `fps_limit_min 30`, `fps_modes 30,60`, and the reviewed FPSLocker Warehouse 1.0.1 (`43D0D0D68A22E370`) `fpslocker` `target_i32` write `0x548b80/0x34` so the launcher offers 30 (default) and 60 fps (`Game owned` leaves the game untouched and applies at next start).
  - Live switching `30 -> 60 -> 30 -> 60` applied immediately (`effective: "now"`). Unsupported caps (`45`, `40`) were refused (`not_offered`: `own, 60, 30`).
  - SurfaceFlinger `--latency` at 60 fps on Thor's 59.52 Hz panel:
    - Edith Old Town (32.60 s, 1,941 frames): **59.52 fps**, p50 16.80 ms, p95 16.81 ms, p99 16.81 ms, max 16.81 ms, 100.0% at 1x refresh, 0 stalls.
    - Edith Riverside bridge while moving/panning (~1,985 draws/frame, GPU busy p50/p90 8.8/9.0 ms; 32.84 s, 1,956 frames): **59.52 fps**, p50 16.80 ms, p95 16.80 ms, p99 16.81 ms, max 16.94 ms, 100.0% at 1x refresh, 0 stalls.
  - SurfaceFlinger `--latency` at 30 fps in Edith Old Town while moving/panning (33.94 s, 1,011 frames): **29.76 fps**, p50 33.60 ms, p95 33.61 ms, p99 33.61 ms, max 33.62 ms, 100.0% at 2x refresh, 0 stalls.
  - **Paired 1.0x walk-speed check:** Reloading Slot 1 in Edith Old Town and running an identical 2.0 s right walk (`LRight~2.0`) at 60 fps and at 30 fps ended at the exact same street landmark (minimap arrow, downspout, storm drain, bicycle edge, and bus-stop trigger line): `start60 vs start30` mean grey diff `2.93 / 255`, `end60 vs end30` `10.96 / 255` vs `39.64 / 255` (60 fps) and `39.86 / 255` (30 fps) moved.
  - Whole-session Turnip host digest (109,484 frames): 33 dropped (0.03%), 499 pipelines built (0 failed, 474 prewarm keys), memory footprint 925 / 1,868 / 2,125 MiB (peak `VmHWM` 2,275 MiB / 2.22 GiB), GPU memory 506 / 978 / 1,355 MiB.
- **Fast Prepare (PC):** Reading `daybreak.nup` (base `v0` + update `v65536`) in place, the full split took 94.3 s across 85,246 RomFS files and the targeted split (`DM_SPLIT_TARGETED=1`) took 18.0 s across 12,123 files, matching `shader_map.tsv`, `shader_facts.tsv`, `shader_pairs.tsv`, and `pso_pairs.tsv` byte for byte.

## Tested on

| Phone | Chip, RAM | Android | Driver | App build | Played |
|---|---|---|---|---|---|
| AYN Thor | QCS8550 (Adreno 740), 12 GB (11.0 GiB reported) | 13 (SDK 33) | Turnip 27.0.0-R2 (Mesa 27.0.0-devel git-2648b2059f, Vulkan 1.4.367, driver ID 18) | test app of `dev` `d10f3c4c473a` with this profile, pack prepared on device | Fresh pipeline cache; New Game on Normal through opening, Edith Old Town and Edith Riverside (33 min run, 20m 42s save clock, >12 min active gameplay, 109,484 frames). Locked 59.52 fps at 60 cap and 29.76 fps at 30 cap, verified 1.0x walk speed, live cap switching, manual save/load; zero graphical glitches, zero crashes. 2026-12-02 |
| AYN Thor | as above | 13 (SDK 33) | Qualcomm system driver (512.676, build `69e13475cb`, Vulkan 1.3.128, driver ID 8) | as above | Fresh pipeline cache; booted to title, loaded Edith Riverside Slot 2 save, walked promenade and canal bridge at 60 cap (58.9 fps median, 19,790 frames, 0 failed pipelines, no crash or device loss). Canal water renders dark/black instead of sky-blue (see [Open](#open)). 2026-12-02 |

The logs reported `PN_BUILD_ID=43D0D0D68A22E370...`, the 1.0.1 `main` below.

## Builds

| Version | Module | Build ID |
|---|---|---|
| 1.0.1 (`v65536`) | `main` | `43d0d0d68a22e37074dcfc5621d1d8f8` |
| 1.0.1 (`v65536`) | `subsdk1` | `368f01d5cb42f06cd125dc739d036719` |
| 1.0.1 (`v65536`) | `sdk` | `8618895246b420329b77746b960a66ab` |

The patch CNMT `010040C01D248800` updates application `010040C01D248000` to 1.0.1 (`v65536`). Base 1.0.0 (`main` `124b9bcfaf73071f36c8f7f20fb27aaa`) is not registered separately; install the 1.0.1 update alongside base.

## Shaders

RomFS holds 12,123 loose `.nvn` files under `/asset/` (identical between base `v0` and update `v65536`). The split over the merged 1.0.1 RomFS and `main` finds 4,209 distinct shaders: 3,319 pixel, 865 vertex, and 25 compute (4,191 from `/asset/`, 18 from `main`; 1,730 variation pairs; 25 compute answers). `shader_files.tsv` lists the 12,123 `.nvn` files for Fast Prepare.

## Memory

`nninitStartup` (`main+0x361ca0`) computes `floor2MiB((total - used) - 0x48e00000)` and passes it to `nn::os::SetMemoryHeapSize`. With `app_pool 0xCD500000` (3,285 MiB) and the 64 MiB floor, the heap reaches at most `0x80600000` (2,054 MiB). `main+0x365674` multiplies the budget by 10.0 (`fmov d0, #10.0; fmul`) and calls `nn::os::AllocateAddressRegion` (`main+0x364760`), reserving ~11.38 GiB of virtual alias space. The profile sets `mem_reserve 0x4b0000000`, `mem_alias 0x400000000` (16 GiB virtual reservation, not physical commit), `mem_stack 0x10000000`, `app_pool 0xCD500000`, and `sys_resource 0x1000000`.

Measured on AYN Thor (Turnip 27.0.0-R2, Edith Old Town and Riverside): peak `VmHWM` 2,275 MiB (2.22 GiB), host memory footprint 925 / 1,868 / 2,125 MiB, GPU memory 506 / 978 / 1,355 MiB. On Qualcomm system driver (Edith Riverside): peak `VmHWM` 1,086 MiB, GPU memory 504 / 752 / 1,001 MiB.

## Open

- **Qualcomm system driver (AYN Thor, 512.676, build `69e13475cb`):** Unlike Trails through Daybreak II (which loses the device before the title screen on this driver), Trails through Daybreak boots, loads saves, and runs Riverside at ~58.9 fps with 0 failed pipelines and no `VK_ERROR_DEVICE_LOST`. However, the Edith Riverside canal water surface renders dark/black instead of sky-blue (and faint dark shadow blotches appear on distant roofs); Turnip 27.0.0-R2 renders both cleanly. Use Turnip.
- **Not yet tested:** Field Battle and Command Battle (past the Riverside informant wait), later chapters, DLC packs, and extended play on Qualcomm.
- **Frame rate:** Only 30 and 60 fps are offered (`own, 60, 30`); 40 and 45 fps are not offered. Combat and cutscene pacing at 60 fps have not been timed separately from the paired field walk test.

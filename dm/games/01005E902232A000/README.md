<!-- PEANUTS: Peanuts-only profile, provisional -->
# Mortal Kombat: Legacy Kollection (`01005E902232A000`)

Switch update 1.0.2 (`v131072`) over the base game (`v0`), SDK 20.5.15. Digital Eclipse's collection on its own engine: `main` gets NVN through its bootstrap loader and compiles its GLSL shaders with GLSLC (`subsdk2`, `glslcCompile`) at run time. It also imports EGL; NVIDIA's OpenGL driver (`subsdk0`) is not loaded. The games themselves run in emulator cores that are NRO modules in the RomFS (`nro/pancake_libretro_nx.nro`, `nro/libmipsaot-*_nx.nro`), with PlayFab and HTTP client NROs beside them. The registered modules are `main`, `subsdk1` (NintendoSDK_movie), `subsdk2` (GLSLC) and `sdk`. The base game alone is not registered.

## Status

Provisional. On an AYN Thor with Turnip the game boots, draws its intro and menus with the 50 captured shaders (below) at 60 fps, and plays Mortal Kombat Trilogy (PS1) after the address space fix below. The other versions are not checked yet.

### Fixed: the PS1 versions crashed on their first RAM read

Mortal Kombat Trilogy (and MK4's PS1 version, the same core) runs in the PS1 core `nro/pancake_libretro_nx.nro` with its game code translated ahead of time (`nro/libmipsaot-SLUS00330_TRILOGY.EXE_nx.nro`). The core lays the PS1 address space out with `nn::os::AllocateAddressRegion(0x1fc80000)` (`nro5+0x26b30`) and its pages; the AOT code reads RAM through that base (`nro0+0x36c`: `ldr w10, [x10, x11]` with the base at the core state's `+0x2a8`). The region request failed with 0x1803 (out of virtual address space): `nninitStartup` asks `StandardAllocator::Initialize(nullptr, 8 GB)`, the host caps that to the alias region less 256 MB (6.06 of 6.38 GB, `hle_svc.c` "StandardAllocator's address space"), so the core logged "PS1 address space failed or unsupported", kept a null base and crashed at address `0xb5f6c`. A larger alias region alone moved the cap with it; `stdalloc_cap 0x140000000` (5 GB, the game never maps more than the 3.2 GB pool) with a 6.375 GB alias region leaves about 1.3 GB for the core's region. The frontend's libretro environment callback (`main+0x3d9590`) answers `SET_HW_RENDER` false as on the Switch, so the core renders in software; that refusal (`HW render: callback setup error` in the log) is not the fault.

## Tested on

- AYN Thor: Qualcomm QCS8550 (Adreno 740), 14.9 GiB of reported RAM, Android 13. Turnip PurpleVK T30 (26.3.0-devel, `git-62ac221a33`): boot, the intro and menus, Mortal Kombat Trilogy (PS1). Qualcomm's own driver: not tested.

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v131072` | 1.0.2 | `0431838ee209527e6eed49a85469447a` |

The update NSP cannot be used alone: its RomFS is a patch (BKTR) over the base game's. Import both NSPs into one `.nup` ([NEW-GAME.md](../../../peanuts-docs/development/NEW-GAME.md) step 1); the result is 11.8 GB.

## Shaders

No NVN shaders in the game files. The game's 50 shader files (`assets/shaders/*.shader`, RIFF containers of type `SHDR`) hold GLSL sources, each in GLSL 330, GLSL 430, GLSL ES 300 and GLSL ES 100 versions, which it compiles with GLSLC at run time. A first run on an AYN Thor (Turnip) with `DM_GLSLC_CAPTURE=<dir>` saved 25 GLSLC outputs during boot (the game ran at 60 fps with a black screen: every shader missing from the library); the split reads them from `<work dir>/glslc_capture` (`DM_GLSLC_CAPTURE`) and wrote 50 shaders (25 pixel, 25 vertex) and 25 variation pairs, every row a `/glslc_capture/` source, so the on-device build runs its capture boot (`RuntimeShaderMap.allRuntime`). Full split 27 s, targeted 1 s, on a Windows PC from the `.nup`; their tables are identical. `shader_files.tsv` lists no RomFS file. Shaders the game compiles later (menus, the games, fights) are not in the tables yet.

## Memory

The NPDM declares 2 MB of system resource (virtual address memory) and `main` never sets a heap: the game maps its memory itself in the alias region, 6.375 GB here (the survey's 4.375 GB left no room for the PS1 core, above), with `StandardAllocator` capped at 5 GB (`stdalloc_cap`). The memory peak is not measured.

## Open

- A run on a device (Turnip and Qualcomm's own driver): where it stops.
- The run-time GLSLC compiles after boot (menus, the games, fights): more captures.
- Whether the game draws with NVN or with OpenGL through EGL (Android has no layer for a whole frame drawn with GL).
- The NRO modules (8, registered by `.nrr/mk_legacy_kollection.nrr`): collected and rewritten at the build, not checked.
- The base game alone (`v0`).

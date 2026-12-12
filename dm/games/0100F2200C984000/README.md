<!-- PEANUTS: Peanuts-only profile, provisional -->
# Mortal Kombat 11 (`0100F2200C984000`)

Switch update `v1703936`, SDK 9.3.1. The update holds the whole game, so the `.nup` imported from the update alone is complete (27.4 GB, 9.7 GB of it `.mp4` movies). NetherRealm's engine, derived from Unreal Engine 3: packages are `*.xxx` files (tag `c1832a9e`, file version `0x301`, licensee `0x9d`, folder `MK11P`), with Wwise audio, Havok and NVN. The registered modules are `main`, `subsdk0` (NintendoSDK_movie) and `sdk`.

## Status

Provisional. The profile comes from the survey and a full shader split on a Windows PC; the game has not run on a device yet.

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v1703936` | ? | `4f7ab1a3eefc7eb20413936e8e37c2e9` |

## Shaders

The shaders are in the 943 `*_shaders.xxx` packages under `Asset/`. Their compressed chunks use 64-bit sizes (tag, `u32 0`, then block size, compressed and raw size and each block's two sizes as `u64`), which `shader_split.py` `ue3_body` reads beside the 32-bit layout of Batman: Arkham Knight. Blocks are 128 KiB, mostly Oodle Kraken; some chunks have blocks of Oodle's older LZ family (decoder type 2). The ooz worker the PC split uses has no decoder for those and reads them as zeros; the phone's split decodes them with the game's own `OodleLZ_Decompress` in `main`.

A shader record is `u32 control length, u32 code area length, u32 0, u32 control length`, then the control section (it carries the program's assembly text after the usual 0x880 bytes, so it is longer than GLSLC's), then the code area (`ue3_shaders`).

The full split on a Windows PC from the `.nup` found 76,879 shaders (63,739 pixel, 11,889 vertex, 972 compute, 152 domain, 127 hull; a compute shader's code area has no header, `GlobalShaders_shaders.xxx` holds 683 of them) and 23,778 variation pairs. Two files that are not shader packages could not be read (`GEARASSETS_RAI_ScriptAssets_GER.xxx`, one Kraken block the ooz worker refused; `Tweakvars.xxx`, not Oodle).

## Memory

From the survey, not measured: `main` sets a heap (no system resource in the NPDM), a 4 GB block with a 256 MB alias region and a 39-bit address space.

## Open

- A run on a device (Turnip and Qualcomm's own driver): where it stops.
- The engine's allocator: Batman: Arkham Knight's UE3 needed it on the host (`ue_malloc`); whether this engine does.
- NVN object sizes for SDK 9 (the host's sizes are SDK 16's).
- The movie module (`subsdk0`) and the 9.7 GB of `.mp4` movies.
- The display version (the `.nup` has no control data).

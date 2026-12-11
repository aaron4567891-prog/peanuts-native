<!-- PEANUTS: Peanuts-only profile, provisional -->
# Sonic Frontiers (`01004AD014BF0000`)

Switch update 1.4.1 (`v458752`) over the base game (`v0`), SDK 13.3.2. SEGA / Sonic Team's game on Hedgehog Engine 2 with CRIWARE (`.acb` / `.awb` sound, `.usm` movies). The registered modules are `main` and `sdk`. The base game alone is not registered.

## Status

Provisional profile, made from the game files on a PC: the survey (`scripts/build_ipa_from_nsp.py`) and both shader splits. Not yet run on a device.

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v458752` | 1.4.1 | `d7a05d106ff46fc0c09605c54dc8fbbd` |

The update NSP cannot be used alone: its RomFS is a patch over the base game's. Import both NSPs into one `.nup` ([NEW-GAME.md](../../../peanuts-docs/development/NEW-GAME.md) step 1); the result is 14.2 GB.

## Shaders

The RomFS holds 1,418 `.pac` archives under `raw/` (Hedgehog Engine 2's PACx 403, LZ4 chunks), 166 `.acb` and 91 `.usm`; there is no loose BNSH. The shaders are Needle (`HNSHV002`) containers, in `main` and in `raw/NeedleShader.pac`, read by the split's `needle_shaders` (the same reader as the Switch 2 Definitive Edition's NVN2 shaders, here NVN). No game decoder or Mac host is needed.

The split gave 6,587 shaders (4,413 pixel, 1,775 vertex, 399 compute; 4,273 from `raw/NeedleShader.pac`, 2,314 from `main`) and 7,100 variation pairs. The 1,775 vertex shaders are single-stage programs, paired with a cover of 4 pixel shaders.

| Split | Files scanned | Time (Windows PC, from the `.nup`) |
|---|---|---|
| Full (`DM_SPLIT_FILES`) | 1,871 | 26 s |
| Targeted (`DM_SPLIT_TARGETED=1`) | 1 (`raw/NeedleShader.pac`) | 4 s |

The targeted split's tables (`shader_map.tsv`, `shader_facts.tsv`, `shader_pairs.tsv`, `pso_pairs.tsv`) and package are the full split's, byte for byte. `shader_files.tsv` lists the one RomFS file with shaders.

## Memory

The survey's values: `main` sets a heap of at most the pool − 64 MB (a 3,328 MB heap region), and the NPDM declares no system resource. Not checked on a device.

## Open

- Boot, rendering, frame rate and memory on a device (system driver and Turnip).
- A prewarm seed list (`vk_prewarm.bin`) once a device has played it.
- The base game alone (`v0`).

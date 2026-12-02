<!-- PEANUTS: Peanuts-only profile, provisional -->
# Crash Bandicoot 4: It's About Time (`010073401175E000`)

Switch update `v131072` over the base game (`v0`), SDK 10.4.0. Toys for Bob's game (project `Lava`) on Unreal Engine 4 with NVN and Wwise. The registered modules are `main`, `subsdk0` (NintendoSDK_movie) and `sdk`. The base game alone is not registered.

## Status

Provisional: the survey's values and the split's tables. Not yet run on a device.

## Tested on

Nothing yet.

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v131072` | ? | `e8db38f170b0149d7040d492e66825b3` |

The update (`v131072`) is the build the app makes and plays. The update NSP (1.3 GB) cannot be used alone: its RomFS is a patch (BKTR) over the base game's. Import both NSPs into one `.nup` ([NEW-GAME.md](../../../peanuts/docs/NEW-GAME.md) step 1); the result holds the update's whole RomFS, 9.3 GB. The display version of `v131072` is not in the game files the tools read (the `.nup` keeps no control data, and the paks' `VersionInfo/changelist.json` says only changelist 499919).

## Shaders

The RomFS has two version 9 paks (`Lava/Content/Paks/pakchunk0-1-Switch.pak`, 8.5 GB) and 57 `.mp4` movies. The shader code is in two version 2 shader code archives in `pakchunk0-Switch.pak`, every shader an LZ4 block holding an LSLG record:

- `ShaderArchive-Global-GLSL_SWITCH.ushaderbytecode`: 7.7 MB, 1,461 shaders.
- `ShaderArchive-Lava-GLSL_SWITCH.ushaderbytecode`: 328 MB, 49,986 shaders.

`uepak.py job` decodes them without the Mac host (0 Oodle records), and the phone's Prepare decodes them the same way (`ue_ondevice.py`). The split gave 50,618 shaders (42,574 pixel, 7,350 vertex, 635 compute, 59 geometry; 49,161 game, 1,457 global) and 7,350 variation pairs.

Fast Prepare, on a Windows PC from the `.nup` with the decoded archives: the full split took 1 minute 5 seconds and the targeted split 1 minute 39 seconds; their `shader_map.tsv`, `shader_facts.tsv`, `shader_pairs.tsv` and `pso_pairs.tsv` match byte for byte. `shader_files.tsv` lists no RomFS files: every shader comes from the archives, so the targeted split has no file to narrow down to and scans the whole set.

## Memory

The survey's Unreal preset (64 GB alias region). The NPDM declares 80 MB of system resource. Not checked on a device.

## Open

- Boot, rendering, frame rate and memory on a device (system driver and Turnip).
- The display version of `v131072`.
- The pipeline keys of a fresh-cache run per driver for the prewarm seed.
- The base game alone (`v0`).

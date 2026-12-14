<!-- PEANUTS: Peanuts-only profile, provisional -->
# Portal Knights (`0100437004170000`)

Switch update `v524288`, SDK 9.3.1. The update holds the whole game, so a `.nup` of the update is complete (3.9 GB with the Emoji Box add-on, `0100437004171005`). Keen Games' own engine on NVN: the RomFS is two containers, `gamebuild/core_game.kfc_data` (4.0 GB) and `gamebuild/core_game_small.kfc_data` (57 MB), each with a `.kfc_dir` index, and one shader package. Modules `main` and `sdk`. `main` links Nintendo's NEX 4.6.3 and Pia 5.25.0 online libraries and imports `nn::ldn` (local wireless).

## Status

Provisional. The profile comes from the survey and a full shader split on a Windows PC; the game has not run on a device yet.

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v524288` | ? | `d59d81c06f923846e33a427f487642d1` |

## Shaders

The shaders are in `shader_package/portal_knights.nvn.ksp`, a zip of 2,519 members named `<material>_<options>.vso.nvn`, `.fso.nvn` and `.cso.nvn` (291 vertex, 2,223 pixel, 5 compute). A member is `u32 code area length, u32 control length`, then the code area, then the control section (0x880 bytes), and nothing else (`shader_split.py` `ksp_shader`). The five compute shaders (`light_x_neg.cs` and four more, thread group 32 x 32 x 1) have a code area with no header.

The split from the `.nup` found 2,290 different shaders (2,018 pixel, 267 vertex, 5 compute); the other 229 members repeat one of them. Every member is one stage, so the vertex shaders are paired as single-stage programs: 267 with a cover of 2 pixel shaders, 534 pairs.

## Memory

From the survey, not measured: `main` sets a heap (no system resource in the NPDM), a 4 GB block with a 256 MB alias region and a 39-bit address space.

## Open

- A run on a device (Turnip and Qualcomm's own driver): where it stops.
- The memory rows are the survey's guesses.
- SDK 9.3.1: the NVN object sizes and service layouts of this SDK on the host.
- Online and local wireless (NEX, Pia, `nn::ldn`): what the game does when they do not answer.
- The display version of `v524288`.
- No prewarm seed and no smoke route yet.

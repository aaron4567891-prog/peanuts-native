<!-- PEANUTS: Peanuts-only profile, provisional -->
# Portal Knights (`0100437004170000`)

Switch update `v524288`, SDK 9.3.1. The update holds the whole game, so a `.nup` of the update is complete (3.9 GB with the Emoji Box add-on, `0100437004171005`). Keen Games' own engine on NVN: the RomFS is two containers, `gamebuild/core_game.kfc_data` (4.0 GB) and `gamebuild/core_game_small.kfc_data` (57 MB), each with a `.kfc_dir` index, and one shader package. Modules `main` and `sdk`. `main` links Nintendo's NEX 4.6.3 and Pia 5.25.0 online libraries and imports `nn::ldn` (local wireless).

## Status

Provisional. The profile comes from the survey and a full shader split on a Windows PC. First run on a device 2026-12-14 (AYN Thor, Adreno 740, Turnip, prepared on the device): the game starts and plays. `smoke.tsv` goes from a save through the menus into the first island (Squire's Knoll): `device_smoke.py` passes on the Thor (Turnip T30, five runs, 30.0 fps in the window, p95 34.4 ms, every shader in the library). No soak and no second driver yet.

Three things stood in the way of that run:

- **Prepare stopped at the shaders step.** 24 vertex shaders are in two parts (VertexA + VertexB), 12 of them with two pages of VertexA constants before VertexB; `dmsh_build.py` `vertex_ab` took one page only.
- **A fault at 0 three seconds in** (`sdk+0x22fd44`). `main` calls `nn::codec::HardwareOpusDecoder::Finalize` by name, not through the vtable, and the sdk's own called through the hwopus session a console keeps in the decoder. `hle_codec.c` ends the host's software decoder instead.
- **`nnMain` returned under a second after its start.** The game makes its shop provider (`CommerceProviderNx`, `main+0x2d66d8`) among its start-up steps and takes an accessor that does not initialize as the step's failure, then undoes every step. The host's `ShopServiceAccessor::Initialize` now succeeds with no session for every game, as on a console that is offline; its requests still fail (`hle_misc.c`, `DM_EC_SHOP_INIT=0` for the old answer).

## Builds

| Version | Display | `main` build ID |
|---|---|---|
| `v524288` | 1.7.2 | `d59d81c06f923846e33a427f487642d1` |

## Shaders

The shaders are in `shader_package/portal_knights.nvn.ksp`, a zip of 2,519 members named `<material>_<options>.vso.nvn`, `.fso.nvn` and `.cso.nvn` (291 vertex, 2,223 pixel, 5 compute). A member is `u32 code area length, u32 control length`, then the code area, then the control section (0x880 bytes), and nothing else (`shader_split.py` `ksp_shader`). The five compute shaders (`light_x_neg.cs` and four more, thread group 32 x 32 x 1) have a code area with no header.

The renderer's own shaders are not in that package: `main` holds a second zip of 13 members in the same form (`main+0xd16860`, 5,215 bytes: `clear`, `copy`, `copy_depth`, `fxaa` and `immediate`), which `ksp_main` reads. The first run had no reader for it, and the host named three shaders missing when a world loaded (`[RED] vk: shader b92e69bc2c0d8390 … is not in the shader library`, with `ffce799a4ecce0e3` and `64e1a032f9543213`): the `copy` and `copy_depth` programs, saved with `DM_NVN_SHDUMP` and matched to the members byte for byte.

The split from the `.nup` finds 2,301 different shaders (2,025 pixel, 271 vertex, 5 compute): 2,290 from the package, whose other 229 members repeat one of them, and 11 from `main` (`copy.vso` and `copy_depth.vso` are one shader, as are `fxaa_0.fso` and `fxaa_1.fso`). Every member is one stage, so the vertex shaders are paired as single-stage programs: 271 with a cover of 2 pixel shaders, 542 pairs.

## Memory

From the survey, not measured: `main` sets a heap (no system resource in the NPDM), a 4 GB block with a 256 MB alias region and a 39-bit address space.

## Open

- A soak and Qualcomm's own driver.
- What the game shows where it asks the shop (the add-on's page): its requests fail.
- The memory rows are the survey's guesses.
- SDK 9.3.1: the NVN object sizes and service layouts of this SDK on the host.
- Online and local wireless (NEX, Pia, `nn::ldn`): what the game does when they do not answer.
- No prewarm seed yet.

<!-- PEANUTS: Switch 1 host bring-up. Not a hardware compatibility claim. -->
# The Legend of Heroes: Trails beyond the Horizon

## Status and build

Switch update **1.0.6 (v131072)** only. The patch CNMT `01007B102141A800` names application `01007B102141A000`; the version label comes from its `control.nacp`. Its program-0 ExeFS supplies `main`, the Nintendo movie library (`subsdk0`, imported by `main`) and `sdk` 20.5.21. Their IDs are in [game.tsv](game.tsv). The base reports 1.0.2 (`main=b008189564487bf4e18dfa587286f6c1`); its executable is not registered.

**Odin 2 bring-up:** the original profile opened its heap but stopped before presenting. With the larger alias region it reserved 13.01 GiB, retained the same 1.84 GiB heap and presented at least 144 frames. The opening capture on Turnip v27.0.0-R1 shows tiled, overlapping colored glyphs above a black area instead of a readable image. Presenting frames is not evidence of correct rendering or playable gameplay. The newer private runtime is a comparison candidate, not a verified fix.

## Shaders

Use the merged update view. The patch contains the whole updated ExeFS but none of the bytes of `asset_shader.p3a`: its BKTR mapping points back to a single extent of the base's RomFS. `z_patch.p3a` contains model and voice overrides, not shader overrides. The existing ExeFS GLSLC scan alone yields 18 keys (11 compute, 6 pixel, 1 vertex), not a usable map of this game.

`asset_shader.p3a` is a 456,902,689-byte [PH3 archive](https://github.com/ph3at/p3a-format), v1200. It contains 37,619 raw LZ4 blocks named `asset/nx/shader/*.nvn`. Decoding their GLSLC stages yields 10,302 distinct archive shader keys: 8,790 pixel, 1,487 vertex and 25 compute. The splitter reads the member indexes of the game's other P3As too, without inflating models, textures or voice data.

The complete merged split scanned 35 RomFS files and `main`. It produced 10,320 unique keys: 8,796 pixel, 1,488 vertex and 36 compute. `shader_files.tsv` names only `asset_shader.p3a`. The 1,488 rows in `shader_pairs.tsv` are the splitter's single-stage input cover, not observed in-game pipeline pairs.

Host pack result: all 10,320 keys translated; all 27,588 generated SPIR-V modules passed Vulkan 1.3 validation. The three rewritten modules and the library are local build outputs, not distributed with this profile. These checks do not establish that a scene renders correctly.

To reproduce from a matching base and update, follow the [import workflow](../../../peanuts/docs/NEW-GAME.md#1-the-nup). From the repository root, with `OUT` an existing local work directory:

```sh
nximport_cli --keys "$KEYS" nup "$OUT/horizon.nup" 01007b102141a000 "$BASE" "$PATCH"
export DM_GAME=01007B102141A000
root="$OUT/horizon.nup:update/131072"
DM_SPLIT_FILES="$OUT/shader_files.tsv" python dm/gfx/tools/shader_split.py \
    "$root/romfs" "$root/exefs/main" "$OUT/pkg" "$OUT/shader_map.tsv" \
    "$OUT/shader_facts.tsv" "$OUT/shader_pairs.tsv" "$OUT/pso_pairs.tsv"
DMSH_VK_REQUIRE_ALL=1 python scripts/pack_android.py "$OUT/horizon.nup" --version 131072 \
    --out "$OUT/pack" --shader-pkg "$OUT/pkg" --shader-cache "$OUT/shader-cache"
```

A `--heads` extraction is suitable for a survey, not for reading the shader archive.

## Memory

The NPDM declares 16 MiB of system resource. `nninitStartup` (`main+0x80ec40`) subtracts used from total memory, rounds down to 2 MiB, subtracts `0x53400000`, then calls `SetMemoryHeapSize`. With the host's 3,285 MiB pool and default 64 MiB used floor this asks for at most 1,888 MiB. The profile leaves 1,920 MiB for the heap, following the packer's 128 MiB rounding, instead of the provisional layout's 128 MiB heap. This comes from the executable, not a measured memory peak.

The heap is not the game's virtual arena. `main+0xa2db8` loads a `0x53400000` budget; `main+0xa2e98` through `+0xa2ec0` multiply it by ten, round up to 2 MiB, and request `0x340800000` bytes with `nn::os::AllocateAddressRegion`. The original 2.625 GiB alias region could never fit that request: the Odin log reported `0x1803` and retained the requested byte count in `x26`.

The profile now gives the alias region 16 GiB without changing the heap capacity, pool, stack, or system resource. Replaying the update SDK's range search with its rewritten 62 MiB node area and the Odin address base placed the arena at `[0x4014000000, 0x4354800000)`, inside the alias range `[0x4010000000, 0x4410000000)` and below the stack. This is a virtual reservation; it does not commit 13 GiB of physical memory.

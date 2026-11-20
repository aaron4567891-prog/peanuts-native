<!-- PEANUTS: opt-in KH2 native bring-up; not a release compatibility claim. -->
# Kingdom Hearts II Final Mix

**Bring-up, not certified playable.** The local Kingdom Hearts HD 1.5+2.5 ReMIX v0 collection (`010090C022978000`, NACP 1.0.0) contains six programs. Program 0 is the collection menu. Program **3**, `010090C022978003`, owns the KH2 executable and RomFS. Reaching program 0 does not demonstrate KH2 gameplay.

| Program 3 module | Build ID |
| --- | --- |
| `main` | `e1bced80ffd14436980f7490b1d3c3e7` |
| `subsdk1` | `99e21f98a397434b534c1459fc38a2b8` |
| `sdk` | `bc204aae7319bab274894f1cc3f5da92` |

At v0 startup, `main`, `subsdk1`, and `sdk` occupy `0x2d5c000`, `0x6e0000`, and `0xd14000` bytes after mapping. The host rounds their combined `0x4150000` up to `0x4200000` (66 MiB) for `SetHeapSize`; none has separately charged BSS. With the default 64 MiB reported used, KH2 requested `0xc9400000` and aborted at `main+0x343eb0`. The profile reports the 66 MiB charge without increasing the application pool.

## Inputs and rendering

Keep both the application's own ExeFS/RomFS and program 3's separate ExeFS/RomFS. The KH2 v0 RomFS has 26 files totaling 11,020,290,317 bytes, including six `kh2_*.hed`/`.pkg` pairs and `Switch/juefigs/KH2ReSource/`. A NUP that only contains the collection menu cannot supply the missing files. `pack_android.py <dump> --program 3` selects the KH2 build rather than the menu's.

The corrected heap profile reached New Game, the opening movie and Roxas's bedroom on Odin 2. At the next draw, `main+0x1d82c` read a null virtual table from the vertex-buffer object, before `vkCmdBindVertexBuffers`. That object was `0x13a60` bytes below the current stack pointer. The draw runs on a `0x12000`-byte `nn::os` fiber and can synchronously call `vkCreateGraphicsPipelines` at `main+0x1f420`. The Android bridge now dispatches that call on the host stack so driver compilation cannot overrun the fiber into adjacent game objects. The crash dump identifies the damaged object, not the first write; player control still requires a device retest.

The program imports Vulkan directly. Its `main` contains 48 SPIR-V modules (46 distinct), not an NVN shader library. [`embedded-spirv.tsv`](embedded-spirv.tsv) records their offsets, stages, lengths and SHA-256 hashes. All distinct modules validated as Vulkan 1.0. The profile pins the hash of the bank in the rewritten main. The Android guest Vulkan bridge maps the game's VI surface to the launcher's actual window. Shader validation alone proves neither drawing nor correct presentation.

## Controls and promotion criteria

Use the standard controller mapping; no title-specific input patch or scripted sequence is asserted. With a separate test save, verify the KH2 title screen, start **New Game**, and capture a repeatable gameplay input that changes the player character. Check that the character, scene and HUD render correctly on the target device before marking the title playable. No resolution, frame-rate or driver override has been validated for this profile.

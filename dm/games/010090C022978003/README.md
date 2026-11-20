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

The corrected heap profile reached New Game, the opening movie and Roxas's bedroom on Odin 2. The next draw read a null vertex-buffer virtual table at `main+0x1d82c`. Its object lay `0x13a60` bytes below the current stack pointer. This draw runs on a `0x12000`-byte `nn::os` fiber and can call `vkCreateGraphicsPipelines` at `main+0x1f420`. After moving driver compilation to the host stack, the device reached controllable Roxas in the Armor Shop field.

The program imports Vulkan directly. Its `main` contains 48 SPIR-V modules (46 distinct), not an NVN shader library. [`embedded-spirv.tsv`](embedded-spirv.tsv) records their offsets, stages, lengths and SHA-256 hashes. All distinct modules validated as Vulkan 1.0. The profile pins the hash of the bank in the rewritten main. The Android guest Vulkan bridge maps the game's VI surface to the launcher's actual window. Shader validation alone proves neither drawing nor correct presentation.

The field run on Turnip Gen8 V39 had mixed physical and scripted input, including a recorded 2.5-second forward walk. As the game changed its VI crop from `0,0 1920x1080` down to `480,270 960x540`, the old direct presenter showed stale borders and duplicate HUDs. The presenter now queues the VI source rectangle on the Android window, leaving the guest swapchain and drawing resolution unchanged. Retest that the scene fills the window with one HUD both during a crop and after it returns to full size.

## Controls and promotion criteria

On Odin 2 with Turnip Gen8 V39, a fresh Standard run reached the first movement tutorial after the opening movies without physical assistance. The recorded Armor Shop field segment shows Roxas crossing the square and approaching the NPC/door with one HUD (2,039 frames, 33.98 seconds). The compositor used the full buffer in that walk: it establishes player control, not a dynamic-crop verdict or certification for later gameplay.

### Guarded opening route

Use a separate test save. The [route runner](../../../peanuts/scripts/kh2-opening-route.py) takes a trusted local evidence directory containing `step.py` and the operator's own `odin2/*.png` references, plus a **new** output directory per phase. No game images are distributed. The helper must check the isolated package, active member `010090C022978003`, foreground game process, fresh status, and reference region **before** each input; a mismatch must not send input.

1. At the title menu, run `python peanuts/scripts/kh2-opening-route.py title <evidence> <new-title-output>`. It confirms New Game, Standard, rumble and Yes, matching each selected option. Leave the controller idle during the movies; do not advance by a fixed timer.
2. At Roxas's **first movement help**, run `python peanuts/scripts/kh2-opening-route.py field <evidence> <new-field-output>`. It dismisses movement help, the objective, and the reminder with three individually guarded A presses. From the matching camera it holds the left stick up for 2.50 seconds, checks the door view, holds up for 1.30 seconds, and dismisses the new ledge tutorial. A different camera is not a valid start. The earlier mixed-input market walk is not a substitute reference.
3. Inspect the end capture and native present log. To evaluate the crop change separately, capture a **non-full** source rectangle while moving and its return to full size. Confirm the picture fills the display with a single scene and HUD throughout both transitions.

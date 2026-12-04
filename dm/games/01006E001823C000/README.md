# Sonic Racing CrossWorlds (`01006E001823C000`)

Switch update v786432, SDK 18.3.1. Unreal Engine 4 on NVN, with CRIWARE. Modules `main`, `subsdk0` (NintendoSDK_movie) and `sdk`.

## Status

Boots and plays races on Android (AYN Thor, Turnip T30, PeanutsTest from my-main), 2026-12-04: the first run played well at the game's own 30 fps.

- **Frame rate:** 60 fps (30 on the Switch), see [Frame rate](#frame-rate). A one-minute race recording held 59.7 fps on average, and the log 59.6-59.9 with short dips to about 50.
- **Online:** off. The game loads Epic Online Services (`nro/EOSSDK-Switch-Shipping.nro`, 14.5 MB, registered by `ModuleInfo-Shipping.nrr`) with `ro::LoadModule`; the host never loads an online SDK (`nro_collect.py` lists it as `refused`), so the game plays offline, as Absolum and Hades do.
- **Textures:** `tex_dyn_slots on`: 19 vertex shaders pick their texture slot at run time, and without the key the replay skipped their draws (a race log of the 60 fps build).
- **Seed:** a local `vk_prewarm.bin` from the first Turnip run (627 keys) is not part of this profile in git (`*.bin` is ignored); the run's keys are kept with the evidence.

## Shaders

52,943 shaders (12,127 vertex, 38,443 pixel, 2,367 compute, 6 geometry), all from the 13 Oodle-compressed shader code archives in the version 11 paks (79,581 entries, `/ue_shaders/` sources). They come from a full split of update v786432 on a Windows PC: the archives were decoded with the ooz worker (`dm/third_party/ooz`), so the phone's split, which also decodes with ooz first, checks its output against these tables.

- The phone could not make these tables itself: with the header-only map of the first provisional profile its split took the full scan, and Android ended the packer for low memory three times at "Finding the shaders: 71 of 87 files" (3.7 GB resident at 1 worker, 8 to 9 GB free) on an AYN Thor.
- The full scan also gave one domain shader, `879e432f4d13ee1f` from `/UNION/Content/Paks/pakchunk42-Switch.pak#BIGANT@0x2ee06764`. It is a false match: that offset is inside the stored `ShaderArchive-UNION_Chunk42` archive, whose shaders the Unreal decode already gives, and `bigant_shaders` paired one of its stored control sections with a code area. It is left out of `shader_map.tsv`, so no RomFS file holds a shader of the map.
- A targeted split (`DM_SPLIT_TARGETED=1`) with these tables reads 0 of the 38 RomFS files, takes 18 s, and its tables are the profile's byte for byte.

## Frame rate

- **Switch:** 30 fps. Not Unreal's `t.MaxFPS`: `UNION/Config/Switch/SwitchEngine.ini` sets `bUseFixedFrameRate=True` and `FixedFrameRate=30` (`UNION/Config/DefaultEngine.ini` has 60), and with a fixed frame rate the engine steps and limits by `GEngine->FixedFrameRate`. Writing 60 into `t.MaxFPS` (found by name, `ue_cvar.py`) with `r.VSync` off left the game at 29.9 fps everywhere.
- **The game's own modes:** a table of 32-byte entries at `main+0x5ec3c4c` (`{int fps, int ticks a second, int, int present interval, float frame time, float tick step, float speed, int type}`): 1 = 25 fps at 50 Hz, 2 = 30 fps, 3 = 50 fps, 4 = 60 fps (interval 1, frame time 1/60). The start-up code (`main+0x4ebbd5c`, `main+0x4ebeb50`) picks mode 2 into the mode bytes `main+0x98e027d` / `main+0x98e027f`, writes 30.0 into `FixedFrameRate` (`GEngine+0xaa8`, `GEngine` at `main+0x98ad1a0`, `bUseFixedFrameRate` bit 6 of `GEngine+0xaa4`) and interval 2 into `[main+0x98f2db0]+0x234`. About 150 places read the table at the current mode; of its fields only `+0x0` (read by the setter `main+0x1b04d4c`), `+0xc`, `+0x10` and `+0x1c` differ between modes 2 and 4, and the tick step `+0x14` (57 reads) is 1/60 in both.
- **Fix:** `fpslocker_plan` gives entry 2 entry 4's four words (each checked against the 30 fps word), and two `fpslocker` rows keep `FixedFrameRate` at the cap and the game's interval at 60 / cap. `fps_modes 60`: no mode above 60 exists, and a 30 cap would pair a 30 fps engine step with the patched entry; Game owned is the game's 30.
- **Seen:** races at 59.6-59.9 fps on the AYN Thor (Turnip T30), the player saw normal speed ("runs really good"); a one-minute screen recording: 3,584 frames in 60 s.


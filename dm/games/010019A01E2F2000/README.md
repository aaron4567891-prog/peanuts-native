# Metroid Prime 4: Beyond (`010019A01E2F2000`)

This profile targets the **original Switch** game with update `010019A01E2F2800` v131072 (1.1.0). It does not register the base executable alone or the Switch 2 Edition. The update's AArch64 `main`, `subsdk0` (Nintendo's movie library), and `sdk` match the build IDs in [game.tsv](game.tsv). The SDK is 19.3.15 and the NPDM requests no system resource.

The merged RomFS has 445 files (28,167,066,762 bytes), including 441 `.pak` archives, `MaterialArchive.arc`, and the update's `.patch`. The base game's 1.0.0 `main` starts with build ID `e860cbed57b09346`; it is not interchangeable with the update's `8275fbe1ec5191c2`.

Retro's Switch shaders are in `SNVN` records, not the `NVN2` chunk in the material archive. The pack reader and its regression tests come from [nxnative 430ace12](https://github.com/seedds/nxnative/commit/430ace123293221937234fb89290876f57c2754a): the game uses 60-byte `ADIR` entries, zstd-compressed materials and programs, and 16-byte alignment between variable-length control sections. [`dual_want.tsv`](dual_want.tsv) identifies the first area's secondary blend output observed in that version's upstream Mac run.

The full split of the merged dump finds **259,989 unique shaders** in 146 files: 129,992 vertex, 129,972 pixel, 19 geometry and 6 compute, with 129,972 vertex/pixel pairs. The patch contributes 21,360 first-seen keys. The tables contain only lookup metadata; the user must supply the game data.

The host already handles this game's [backslash paths and aligned file handles](../../../docs/reference/services.md#file-handles-with-low-bits-set-and-backslash-paths). The upstream Mac run is not evidence of Android playability. Android status is **bring-up**; no release-list entry or device performance claim.

On Flip 2 the original Android pack displayed the Metroid Prime 4 logo, then exited with `SIGSEGV` before New Game. At `main+0x1159f4` the engine popped an empty three-entry GPU timing-query pool. Its store before the beginning of the array overwrote the count; the next lookup faulted at `main+0x115a2c`. Query reuse depends on the command manager advancing its completed serial from `nvnSyncWait`, not on a shader being missing.

The v1.1.0 [fence correction](patches.py) waits for older submitted fences and still polls the newest. A timeout or failed wait does not retire a fence; the timestamp collector and its results are unchanged. To check the emitted instructions on the host with Unicorn installed, run `python check_fence.py <android-pack/main.patched.bin>` from this directory.

**Verified on Retroid Pocket Flip 2, fresh save, 2026-11-20.** The corrected pack (`e8d9d108a5`) passed the former crash, accepted Press A, default brightness, dual-stick controls and Normal difficulty, and played the Cosmic Year 20X9 introduction and Tanamaar Federation facility sequence. In first person, `LUp~2.10` moved Samus from the landing platform past burning wreckage; `ZR~1.20` fired a visible projectile with a blue impact. Testing stopped there. Later gameplay, other devices and sustained frame rate are unverified.

From this directory, `python tanamaar_route.py <local-checkpoint-kit> <new-output-directory>` replays those six inputs from the fresh-save Press A screen. The [route](tanamaar_route.py) waits for each matching image, including the transition to the controllable canyon, and stops on a failed session guard. It does not import a save or skip a movie. Keep the PNGs, videos and save files local.

Local evidence in `evidence/peanuts-six-native-20261120/flip2/` includes the accepted input receipts, `metroid4-walk-forward-after.png` (SHA-256 `ffdaf9ec3a73d5d2dad993f6160c576e5d8d393c9511656fe23d8b007f6dafe4`) and `metroid4-fire-cannon-after.png` (`87b1f6a2a9c2f47133c2ddcf81bb88693a2502877c18d86935b1c7fddfb4427c`). `metroid4-first-person-control.mp4` (`7aae5f90389abdc112078b02b7b36088aeb3fc3adc027f078a488f122f619fe5`) records the same session.

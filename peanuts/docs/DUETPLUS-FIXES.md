# Duet Plus fixes and Peanuts Native

Duet Plus is an Eden-based Switch emulator for Android (the `duet-plus` branch of the eden-duo fork). Peanuts Native is not an emulator: the game's
code runs natively, a host answers Horizon's SVCs and services, NVN is translated to Vulkan and the shaders are translated ahead of time. So a Duet
Plus fix carries over only where Peanuts has the same cause underneath: Horizon semantics, the Vulkan driver, shader translation, Android memory and
threads, frame and audio pacing, the game's own code. This page lists what Duet Plus fixed, what each means here, and which commit ports it.

Checked on 2026-11-17 against the branch `fix/duetplus-all` (off `feat/save-sync`). Sources: the 286 commits of the fork's own author on
`personal/duet-plus` that neither Eden's `master` nor igawa6's `main` has (release and version commits not listed), the unmerged branches
`fix/ctr-audio`, `perf/dkb`, `perf/dkb-lists`, `perf/za-station-performance`, `fix/za-buffer-preservation`, `fix/fortunes-weave-sgsr2-tune`, the
workspace's notes on each investigation, and the switch-mods repository (60 fps patches for Fire Emblem Engage and Three Houses).

**Status words.** *Ported*: the commit named carries it over. *Ported before*: an earlier commit did. *Covered*: Peanuts already does what the fix
does, in its own way (the evidence says where). *Partly*: the cause exists here in part; what is not ported and why. *N/A*: the cause is in a part
Peanuts does not have (Eden's GPU emulation: the Maxwell engines, its texture, buffer and query caches, the NCE fault path, the macro engine,
nvdrv), or the change is an emulator setting, a tool, a build fix or a release.

**Verified** means: read in the code, and the unit test named run on a PC. **No ported fix has run on a phone yet.** The device checks are at the end.

## Peanuts 0.1.7 upstream sync

The Duet distribution starts at `c678fd265217` and integrates igawa6 `main` at
`719d4f7b`. It retains the private raw pool-local texture/sampler handles, sparse
registry, fp16-subnormal correction, texel-buffer reuse, and Hogwarts's local-memory
bindless-handle fix. Upstream adds record-strided bindings, pipeline preparation and
concurrent compute warming, and Vulkan fixes for bounded draws and image lifetimes.

Vulkan ABI `3d4e8bb1e1e8` puts a stride in the former reserved field; the replay still
accepts `cb5a89b39291`, where zero uses the previous eight-byte stride. Duet keeps
its exact build and shader-coverage checks, shared saves and driver inheritance.
Its embedded assets exclude captured pipeline seeds; standalone Peanuts can use them.

Sky 1st Chapter keeps 1.0.4 and 1.0.8 and adds 1.0.7. Each build has its own required
shader keys. Hogwarts 1.0.5 remains the Android build; base code stays registered,
but does not have the update's supported shader inputs.

The Hogwarts 1.0.5 reference was rebuilt for `6874df3070a8` with the combined
translator: 65,045 of 65,047 shader keys and all 83,431 emitted SPIR-V modules
passed Vulkan 1.3 validation. The two omissions are unchanged. The delta from
Duet's previous `b1683fc3bd6d` reference translates 13,469 entries.
Daybreak II's tessellation proof still applies only to the recorded shader chain;
its annotations were not retagged. No handheld gameplay was measured for this sync.

## Summary

| | Rows |
|---|---:|
| Ported in this branch | 3 |
| Ported before (Z-A, fp16 subnormals) | 2 |
| Covered already | 23 |
| Partly (not ported, reason given) | 5 |
| N/A | 27 |

Ported in this branch, Hogwarts Legacy first:

| Commit | Fix | Duet Plus origin |
|---|---|---|
| `6bb2d512` | MapPhysicalMemory opens whole 256 KiB windows, so scattered pieces share one mapping | `bb68d4ee62` (Hogwarts Legacy's minute freeze) |
| `6a2476a4` | Companion: a display named as the game's own is not a second screen (the Odin 2's HDMI bridge) | `b88c1819c1` single-screen gating; the Odin's phantom display found in Calamansi |
| `56670aa9` | Frame generation: a fixed multiplier never asks for more than the display shows or slows the game | `310f1cbc81`, `84bfa46162`, `0a79ea8ebb` (Duet Plus 1.2.1 / 1.2.2) |

## Hogwarts Legacy (0100F7E00C70E000)

Peanuts has no profile of this game on this branch yet; every row here is about the mechanism.

| Duet Plus fix (commits) | Status | Evidence / port |
|---|---|---|
| svc: MapPhysicalMemory maps whole 256 KiB windows (`bb68d4ee62`). UE4 commits its heap in 100,000+ scattered 4 KiB pieces; under NCE each is a host mapping, past `vm.max_map_count` the heap tracker evicted half of them every ~61 s (a 1 s freeze) | **Ported** `6bb2d512` | Here each piece was its own `mprotect` between inaccessible neighbours (`hle_svc.c` case 0x2C), so the same game would pass 65,530 maps and stop with `FATAL SVC 0x2c mprotect … errno=12`. Now a window holding any mapped page is accessible whole ([memory.md](../../docs/reference/memory.md#scattered-mapphysicalmemory-pieces-fill-the-processs-memory-maps-android)). `t_svc_memory` `map_windows` |
| Handle tables: texture handles read from cbuf and storage tables, up to 1024 entries, per-variant array sizes, CPU-resolved indices (`98f0d31879`, `b6a33cc796`, `07965ff6e6`, `191918ac27`, `2629fe91fd`, `6259c39614`, `6b69758a2e`, `40dac9d75e`, `c29c65066f`, `e2112efe2d`) and the recompiler's handle tracking (`f759b5e332`, `bee8f32061`, `4a02855d91`, `ff25909cac`, `54b5e02380`, `db20d40677`) | N/A | Eden binds each handle a shader can reach into a fixed descriptor array, so it must find the handles; the 64-entry cap gave black roughness and a chrome world. Peanuts' shaders index the bound texture pools by the handle value itself ([Texture handles from game memory index the pools](../../docs/reference/shaders.md#texture-handles-from-game-memory-index-the-pools), [An array of handles in a uniform buffer](../../docs/reference/shaders.md#an-array-of-handles-in-a-uniform-buffer)). If Hogwarts shows wrong materials here, the cause is in the translator: a chain change, to be described, not edited |
| Fences: Immediate vs Default, reactive flushing, immediate fences wait for queued texture downloads (`ff2c1c48b8`, `0b984db4e2`, `5d5499bff7`, `0806a21825`, `c957e46d1b`) | N/A | When an emulator signals a guest fence. Here an NVN sync is signalled from the Vulkan fence's completion (`vka_dev.c` `completion_main`), and the pools the CPU reads are the GPU's own memory (placed, host-coherent): nothing to flush |
| Per-title texture cache budget, pinned device-local pool, caches collect by their own tally (`1f26632acb`, `76bb161ba5`, `1f3412942e`) | N/A | No texture cache: the game's memory pools are placed as Vulkan memory |
| Descriptor sets shared by layout, big-set allocators grow 4 at a time, pools sized by need, larger descriptor payload (`468f89e0d8`, `ed7c9e8429`, `1bd59f6935`, `f8a2f128cc`) | N/A | Eden's per-pipeline descriptor pools; Peanuts uses push descriptors and per-slot pools (`vka_draw.c` descriptor pools) |
| Free shader modules once the pipeline is built (`df20c54a45`; part of the Thor's native-heap cut 1.75 → 1.48 GB) | Partly | Peanuts keeps each library shader's `VkShaderModule` (`vka_shader.c` `s->mods`) for the variants it makes later (vertex inputs, retyped textures); freeing means making them again on a new variant. Not ported: measure the module memory first (`DM_MEMSTAT` with Hogwarts on the Odin) |
| Thor kills at save loads: guest RAM (a shared memfd) and kgsl pages share the 7 GB Normal zone (investigation, no commit) | Partly | Peanuts' guest block is private anonymous memory (`plat_android.c` `plat_mem_reserve`), which the Movable zone can hold; placed pools are kgsl and Normal-only as there. Check on the device: `/proc/zoneinfo` Normal free and PSI at a save load |
| A CPU write marks the 8 pages after it dirty within its buffer (`91479af610`, walking hitches −45 %) | Covered | No buffer tracking here (placed pools); texture write tracking already works in blocks once there are many ([Write tracking of small textures](../../docs/reference/memory.md#write-tracking-of-small-textures-fills-the-processs-memory-maps-android)) |
| GPU-dirty writes per 2 KiB page (`ba61717d6a`), shader code read without flushing the buffer cache (`aeb90ab3b4`), hot shader entries validated by hash (`ddd4d62251`), guest write faults spin for the cache locks (`a7ce3b10b0`) | N/A | Eden's buffer cache and NCE faults; shaders here are translated ahead of time |
| No GPU wait after each ASTC decode (`e73e65638d`) | N/A | PC-only in Duet Plus too; Adreno samples ASTC natively (`vka_tex.c`: NVN's ASTC formats map to `VK_FORMAT_ASTC_*`) |
| Dispatch every 16 draws on Android, wake the worker only when waiting (`a54b54d81c`, `ccad6e375f`) | Covered | [Submissions handed to the GPU in segments](../../docs/reference/frame-rate.md#submissions-handed-to-the-gpu-in-segments) |
| Pace main-screen presents on the panel's real refresh (`2dba886bcd`) | Covered | `UPSTREAM-EDITS.md` Round 10, "pacing on the panel's own refresh" |
| Fermi2D tile blits, pipeline transition hash, template pipelines (`f468fa723e`, `19e77b769c`, `c29c65066f`) | N/A | Eden's 2D engine and pipeline cache |
| Optimal settings for the game (`26d304b53a`) | N/A | Emulator settings; Peanuts' equivalent is the game's profile, not on this branch |

## Other games' fixes

| Duet Plus fix (commits) | Status | Evidence / port |
|---|---|---|
| fp16 subnormals kept on hosts that flush them; on for Fire Emblem Engage and Dragon Quest VII Reimagined (`8a164a75c5`, `2281dc2c81`, `636ea2b07c`, `eae5a3ddba`) | **Ported before** `3c02832c` | General here: [Half conversions flushing fp16 subnormals](../../docs/reference/shaders.md#half-conversions-flushing-fp16-subnormals-on-adreno-6xx--7xx), by the device's `shaderDenormPreserveFloat16`, every game |
| Pokémon Legends: Z-A: boot race, occlusion samples carried over at submit, buffer coherence and NCE invalidation, 30 fps without vanishing geometry (`cb2ec406f6`, `1249743d87`, `c9c08a6a30`) | **Ported before** `73d47545`, `09b1a55d` | [Z-A's note, "Duet Plus fixes checked for Android"](../../dm/games/0100F43008C44000/README.md#duet-plus-fixes-checked-for-android): the boot race ported, the rest do not apply |
| Discard instead of zero-filling aligned guest allocations (`ac257ae2da`) | Covered | `guest_release` maps fresh pages over a range given back ([Unmapped guest memory stays resident](../../docs/reference/memory.md#unmapped-guest-memory-stays-resident)) |
| Frame generation: a fixed multiplier is a ceiling under the measured refresh; generation that slows the game gives a frame back; the rate without generation learned only while it is off (`310f1cbc81`, `84bfa46162`, `0a79ea8ebb`) | **Ported** `56670aa9` | The pacer is the same code, ported to C (`dm/gfx/vk_android/lsfg/lsfg_pacer.c`). `peanuts/tests/test_lsfg_pacer.py` (three of four cases fail on the old pacer) |
| FINAL FANTASY RESONANCE: the GPU fencing thread at the guest threads' priority (`e787fac19a`) | Covered | `vk-complete` runs at nice −8, above the game's threads (−4) (`vka_dev.c` `completion_main`) |
| FINAL FANTASY RESONANCE: synchronous/asynchronous GPU, macros as HLE or interpreted, accurate fences, render to memory on Adreno 6xx, bloom hack, docked mode (`507c3202a9`, `5a71c78616`, `31807aee69`, `489461152b`, `95cb4be94d`, `fdb0d73d28`, `cf7b807964`, `41ffd82102`) | N/A | Emulator settings and the macro engine |
| Composites: hold presented buffers until their composite ran, don't block the composer (`8ee96fb984`, `047bba0a56`, `e6ab766961`, `63b9180188`) | N/A | Eden's nvnflinger; here [Present snapshots](../../docs/reference/frame-rate.md#present-snapshots-the-games-swapchain-texture-free-at-once) |
| Thread placement: real CPU mask, the GPU thread on the prime core, core groups kept with a hint session, `EDEN_NX2_BACK_CORE` / `CORE_AFFINITY` (`e2154be701`, `31af58f16e`, `bec32716c6`, `cdca07f41d`, `7e27fad4b5`, `2024f8f606`) | Covered | Peanuts places no thread by default and reports frames to an ADPF session (`vka_perf.c`); affinity experiments are opt-in (`DM_VK_AFF_REPLAY`, `DM_VK_AFF_ALL`, `vka_worker.c`). Placement is per-device tuning: measure on the Odin before any default |
| Crash Team Racing: render audio on a 5 ms clock, keep the sink fed through large host callbacks, audio threads at high priority (`1542eb2e86`, `106612b48e`) | Covered | `hle_audren.c`: one block per 5 ms by the clock (`FRAME_NS`), 8 blocks in flight for AAudio's 20 ms bursts (`NBUF`), the render thread at nice −16 |
| Crash Team Racing: never render more than two frames ahead of a game that answers every render (part of `1542eb2e86`) | Partly | Horizon's renderer runs by its own timer whatever the game does ([At least one rendered frame between two updates](../../docs/reference/audio.md#at-least-one-rendered-frame-between-two-updates)); FMOD loses a buffer when two renders fall between two of its updates. A native game thread wakes late far less often than an emulated one. Not ported without a run of an FMOD game here (Crash Team Racing has no profile) |
| Audio renderer revision 16, the crossfade curve logged (`9105689a46`, `bedfa81537`, `86f125d50b`) | N/A | Peanuts runs the SDK's own renderer ([Running the SDK's own renderer on the CPU](../../docs/reference/audio.md#running-the-sdks-own-renderer-on-the-cpu)): the revision check is the game's SDK |
| Ys vs. Trails / Double Dragon Revive: EventFd as a real eventfd; poll ignores input revents (`bf3ffac9d8`, `45ddf91ac5`) | Covered | `hle_net.c` `efd_*` (unit test `t_net_eventfd.c`); its poll writes every entry's revents and asserts nothing |
| Blocking eventfd waits give up when emulation shuts down (`3b6d2d3761`) | N/A | The process ends with the game |
| AES with the ARMv8 Cryptography Extensions (`642bdfe9f3`) | N/A | No content decryption at run time (dumps are decrypted); the game's own crypto runs natively |
| Double Dragon Revive's fence reports held until the GPU is done (`11039421a9`) | Covered | Reports are written on completion ([Counter reports carried to a later signal keep their segment time](../../docs/reference/frame-rate.md#counter-reports-carried-to-a-later-signal-keep-their-segment-time-android)) |
| Kingdom Hearts 1.5+2.5: single-sample render targets on Adreno 7xx; multisampled images and their aliases in step (`c3fb276d83`, `6adcc7172a`) | N/A | Eden's per-sample copies; NVN multisample textures are Vulkan multisample images here ([Multisample texture slots](../../docs/reference/rendering.md#multisample-texture-slots)) |
| Pokémon Scarlet / Violet: no queue drain for GPU writes, asynchronous shaders, settings (`f52b67cf33`, `e4a4a5a5c9`, `fb4d71b894`) | N/A | Eden's GPU-write handling and settings |
| Trails in the Sky 1st / 2nd Chapter, Ys X: tuned settings and buffer download skip (`4f5f7b67a6`, `e44f83690f`, `ab9d417620`) | N/A | Emulator settings, buffer cache |
| Fire Emblem: Three Houses docked at 0.75x (`2d56939a31`) | N/A | Resolution scale setting; Peanuts' profile already plays handheld at 1280x720 on the Thor (`dm/games/010055D009F78000/game.tsv`) |
| Shader warm-up, record shaders and compile the combinations a plan implies (`64c7b7cdd1`, `5921c41976`) | Covered | Prewarm threads and the pipeline archive (`vka_pso.c` `vk-prewarm`, `DM_VK_PREWARM`) |
| Eden Duo memory guard: purge the caches on Android's trim callbacks (`d97ee00021`) | Partly | No renderer caches of that kind; low-RAM profile keys cover placement and the image cache (`vka_lowram.h`). Nothing ported |
| Turnip v27.0.0-R2 recommended for Adreno 711-799; Turnip R1 fetched for Xenoblade; an optimal driver drops the shader cache (`0b8dca5421`, `c760e18be2`, `3fbac7e355`, `6f152dada9`) | Partly | Peanuts' picker marks no driver on purpose (`GpuDriver.java` `RECOMMENDED_NAME_PREFIX`: the system driver was fastest on the phone measured). Driver choice is per-device tuning: compare R2, T30 and the system driver on the Odin 2 with Peanuts before marking one |
| Save sync through an embedded Syncthing: conflict prompt, 15-minute periodic sync, upload on exit in a retried job, plain HTTP to 127.0.0.1 only (`0957ce2c9f` … `be57f243aa`, `3a47382d53`) | Covered | `feat/save-sync`, this branch's base ([SAVE-SYNC.md](SAVE-SYNC.md)) |
| Save transfer between Eden-family apps (`c046319854` … `83cc579c57`, `a4ff9beb6b`) | N/A | A feature for moving saves between emulators, not a fix |
| Single-screen devices: no dual-screen path (`b88c1819c1`, `62014e488f`) | Covered, then **ported** `6a2476a4` | The companion is shown only when one loaded and a second display exists (`Companion.java` `decide` / `show`). Duet Plus decides from the display count, which the Odin 2's always-on HDMI bridge passes; `secondDisplay` now skips a display named as the game's own |
| Switch 2 titles (Ocarina of Time, Donkey Kong Bananza, Fortune's Weave): macro JIT, write barrier and page hand-over, NCE pointer authentication, no fence wait, Maxwell3D same-value skip, chunked uploads, IPC reply hold, cold memory hints, kernel pools given back (`bd56ea9b61` … `a57bfad42d`, `deca9515ba`, `bdfb0083fd`, `e8f75d4f27`, `42bc721908`, `89dc310732`, `242a6fdab6`, `c997ac69d8`, `2a6b52a792`) | N/A | Eden emulating NVN2 hardware; Peanuts runs these games through Banana Native's own path |
| Switch 2: AV1 through MediaCodec (`0cea6095ac`, `bc96a1426b`) | Covered | dav1d (`android/host/dav1d_config`) |
| Switch 2: subgroups a multiple of 32 lanes, software HMMA, per-lane shuffles through workgroup memory on Turnip (`2bbf7d0624`, `6434d4b803`, `aa16bb71a4`, `ee662b5fc9`, `663311b2d6`, `acd35aab18`) | Covered | [Subgroup shaders at Turnip's 128-lane subgroups](../../docs/reference/shaders.md#subgroup-shaders-at-turnips-128-lane-subgroups), [Ampere HMMA and warp shuffles](../../docs/reference/shaders.md#ampere-hmma-and-warp-shuffles-of-agls-upscaler-on-adreno) |
| Switch 2: host FPCR around Vulkan compiles (`93493680d7`) | Covered | `vka_fpenv.h` (`vka_fp_host`: every Vulkan-side thread and every compile runs with the host's FPCR) |
| Donkey Kong Bananza: sample a copy of a colour target the draw also renders to (`254c758c0c`) | Covered | [Same-pass feedback read through a snapshot](../../docs/reference/rendering.md#same-pass-feedback-read-through-a-snapshot) |
| SGSR 2 as a DLSS replacement, Fortune's Weave's white burst, anti-ghosting tune (`81259037b1`, `e26b59357b`, `dfcbf0a324`) | Covered | GSR 2 / SGSR here (`dm/gfx/vk_android/gsr2`, `vka_ndsr_sgsr.h`); the Duet Plus tune came from Banana Native's GSR 2 |

## Vulkan and shader robustness (from crashes in several games)

| Duet Plus fix (commits) | Status | Evidence / port |
|---|---|---|
| Unbound texel buffers as null descriptors (`703440e667`) | Covered | `nullDescriptor` (`vka_dev.c`: `V.null_desc`) |
| No abort on an unknown pixel format (`c1bbea1da8`) | Covered | `vka_tex.c` `vka_fmt_of`: a format with no Vulkan one answers 0 (remembered as none) to its callers instead of stopping |
| Bounds-check the primitive topology lookups (`ac650478c4`) | Covered | `vka_draw.c`: a `switch` over NVN's topologies, patches skipped |
| Red/blue-reordered views sampled in the image's own format (`a690ed097c`) | Covered | [Textures of two formats over one image](../../docs/reference/rendering.md#textures-of-two-formats-over-one-image-on-the-vulkan-replay) |
| Compute pipelines whose workgroup exceeds the device's limits are skipped (`f2f8a39343`) | N/A | NVN's compute limit (1,024 invocations) is the Adreno's; task and mesh workgroups are checked (`vka_shader.c`) |
| ATOM.CAS on global memory (`c46bbf5410`) | Covered | [ATOMG.CAS and multisample fetches with offsets](../../docs/reference/shaders.md#atomgcas-and-multisample-fetches-with-offsets) |
| The no-end-marker CFG path bounded (`3d1d251a21`) | N/A | Eden's recompiler; Peanuts' translator decodes ahead of time (a chain matter if it ever loops) |
| VP9: NVDEC's probability contexts for backward-adapting streams (`0a83179bd4`) | N/A | VP9 is decoded by libvpx, which keeps its own contexts ([VP9 on host threads with libvpx](../../docs/reference/movies.md#vp9-on-host-threads-with-libvpx)) |
| Inline keyboard input before the applet exists (`922f335efa`) | N/A | The inline keyboard is the host's own (`hle_swkbd.c` InlineKeyboard) |
| File-system JNI calls off fiber stacks (`b57fcb7adc`) | N/A | No fibers: guest threads are host threads |
| Firmware version lookup skipped for ungated functions (`297eb7d051`) | N/A | Eden's service framework |
| Eden internals: nvhost_ctrl / host1x waits, query cache, buffer and texture caches, Maxwell DMA, inline uploads, GPU address checks, semaphore acquire timeout, NCE TLS / zero register / ST1 / unmapped accesses, staging pool, pipeline cache, the 1.1.18 behaviour restored after Eden merges, Switch-2-only gates, diagnostics (about 90 commits from `431dfea0f9` to `184c4da2cd`) | N/A | No nvdrv, Maxwell engine, GPU caches or NCE fault interpreter here |
| Tools, builds, branding, releases (eden-cli, skills, build fixes, updater, README, icon) | N/A | |

## switch-mods

| Mod | Status | Evidence |
|---|---|---|
| Fire Emblem Engage 60 fps (`GameTime.SetVsyncCount` always 1; builds 1.0.0 `E7E1382D…`, 2.0.0 `8C08B971…`) | Covered | The profile's rewriter cut on 2.0.0 does the same through Unity's `QualitySettings.set_vSyncCount` wrapper (`dm/games/0100A6301214E000/patches.py`, main+0x32f92d4). 1.0.0 is not a build the profile lists |
| Fire Emblem: Three Houses 60 fps (interval table and the forced 30 set to 1; builds 1.0.0 `CECF500C…`, 1.2.0 `89048449…`) | Covered | The profile's cuts on 1.2.0 set both interval tables, the forced interval and the render wait (`dm/games/010055D009F78000/patches.py`), a superset of the IPS. 1.0.0 is not a build the profile lists. Both IPS files would also install as code mods (FAQ, "What kinds of mods work?"), but add nothing |

## Not ported, and why

- **Free shader modules after pipeline builds** and the **Thor's Normal-zone kills**: worth doing only if Hogwarts on the Odin shows the memory; measure first (above).
- **Audio never two frames ahead**: Horizon itself does not hold its renderer for the game; needs an FMOD game run here to show the loss.
- **Turnip R2 as the recommended driver**: a per-device choice; measure on the Odin 2.
- **Handle tables**: nothing to port in the host. Should Hogwarts render wrong materials, the fix is in the translator (a shader-chain change, which follows the `--header` procedure).

## Device checks on the AYN Odin 2 (Adreno 740)

Test app only, the device's own save, ~20 s of play per run, the system driver and a Turnip driver (`DM_VK_DRIVER`), force-stop afterwards.

1. **MapPhysicalMemory windows** (`6bb2d512`), any game, then Hogwarts Legacy once it has a profile:
   - the log has no `FATAL SVC 0x2c`, no `[RED] MapPhysicalMemory mprotect … ENOMEM`, no `[RED] guest memory … not given back`;
   - the `[vk] memory maps:` line's `guest block anonymous` count stays in the hundreds, not climbing (compare one run with `DM_ALIAS_MAP_WINDOW_KB=0`);
   - `[mem] alias region mapped … GB` the same with and without the windows (the guest's count does not change);
   - Hogwarts: walk for 3+ minutes (past the ~61 s freeze interval Duet Plus had) and check the pace lines for gaps.
2. **Companion display** (`6a2476a4`): a game with a companion on the Odin 2: logcat `peanuts` shows `display 4 "Built-in Screen" has the game display's name` and `no second display: companion not shown`. On the Thor the companion still shows on `Screen-2`.
3. **Frame generation** (`56670aa9`), with frame generation on and a fixed multiplier:
   - a 60 fps game at 3x: no more images per game frame than the panel's measured refresh leaves room for (on a 60 Hz panel none, as before);
   - a 30 fps game (Hogwarts) at 2x: the game's own rate stays within 5 % of its rate with generation off, or generation drops back (the status line and the pace lines say which);
   - `DM_VK_FG_REFRESH_CAP=0` gives the old behaviour (the multiplier at once).

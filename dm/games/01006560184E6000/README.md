# Mortal Kombat 1 (`01006560184E6000`)

Switch update 1.29.0 (`v1900544`), SDK 15.3.2. The game uses Unreal Engine 4, NVN and Wwise. The registered modules are `main`, `subsdk0` (NintendoSDK_movie) and `sdk`. The base build is unregistered.

## Status

Provisional profile for Android bring-up. The update has two Oodle-compressed Switch shader archives, one global and one game-specific, with 131,586 records in total. Both archives were decoded offline. The split produced 123,377 shader keys and 73,665 variation pairs. The raw scan skipped the 24 GiB IoStore data container after its TOC showed no shader library entries.

## Video

The cinematics and the intro are Bink videos the game decodes on four threads (`BinkAsy0`-`BinkAsy3`) into double-buffered linear R8 planes (1280x720 luma, 640x360 chroma) that the Vulkan replay copies into images. A screen recording with a trace of every copy and draw (thumbnails of the copied pictures, the game's waits and signals) showed the cause of the shaking: each frame the render thread wakes the decoder threads to finish a set of planes and submits the draw that shows it about 0.1 ms later, without waiting; the decoders finish 2-5 ms after. On the Switch the GPU reaches that draw later. Replayed at once, the set was taken half decoded in about one frame in ten: the set's previous picture for a frame (X, Y, X) or a tear. `replay_delay_ms 4` and `tex_settle 8` cut the 20-80 such frames a minute to a few (4 a minute measured with 8 ms; 8 ms dropped the 60 fps intro to 42-54 fps, 4 ms keeps 59.9). Not the cause: copying at GPU time, copying again at the draw, the replay on the game's thread, the core lock, the decoder threads' host priority.

What judder remains in the intro and before fights is memory: the game makes 16-50 MB pools during the video and the fight's start, and placing each (copying its bytes into the driver's memory) took 8-27 ms on the game thread, 19 of 22 long frames in 30 s of the intro.

The story fights' meter bars use RGB_DXT1 textures with transparent texels; `bc1_alpha on` decodes them as the Switch's GPU does (a black background, constant flashing and a block above the bar without it).

The memory layout comes from the survey's Unreal preset. The Android rewriter did not recognize the allocator vtable layout, so the game retains its own Unreal allocator. Android boot, rendering and memory use still need validation on a device.

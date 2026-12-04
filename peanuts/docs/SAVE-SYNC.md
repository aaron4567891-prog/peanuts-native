# Save sync

Peanuts Native syncs Switch saves with Syncthing on your PC, before and after every game. It is one more client of the
same synced folder Calamansi and Duet Plus use ("Calamansi saves", folder ID `calamansi-saves`), so a save made in
Eden (Duet Plus, Calamansi) continues in Peanuts and back. The PC is the hub; the PC side is set up once with
[save-sync-hub](https://github.com/tapionallanaire/save-sync-hub).

## Using it

1. Settings › Library › **Save sync** › Connect. Peanuts starts its own Syncthing and looks for the PC on the Wi-Fi.
   With no PC found it shows this device's ID for the PC's *Add Remote Device*.
2. On the PC, in Syncthing (http://127.0.0.1:8384), **Add device** for "Peanuts Native (<model>)" (the test app says
   "Peanuts test (<model>)"). If the PC also asks about the "Calamansi saves" folder, **Add** it.
3. Peanuts compares the saves and asks about any game whose save changed on both sides since they last matched:
   *Use synced save*, *Use this device's*, or *Decide later*. The save replaced is kept as a backup.

From then on: Play (Home, a shortcut or a frontend) first fetches newer saves from the PC (a dialog with *Play now*
shows only when it takes more than 1.5 s; with the PC unreachable the game starts after about 3 s with this device's
saves); stopping the game uploads its save; Home syncs in the background at most every 5 minutes and Android runs a sync
every 15 minutes while there is a network. The row's dialog shows the state, *Sync now* and *Disconnect*.

## What is synced

- **Units.** The hub keeps Switch saves as `switch/<title ID>/` (16 upper-case hex digits, as Eden names its save
  folders), each holding the files of the game's save: in Eden `user/save/0000000000000000/<user>/<title ID>/`, in Peanuts
  the game's save folder (the host's `DM_SAVE`: `saves/<title ID>/`, or the folder picked in the game's Folders), whose
  files are the game's `save:/` root. Both hold the same files (Pokémon Legends: Z-A: `main`), so a save copies across
  unchanged. Only games in Peanuts' library sync; the hub's saves of other games stay on the hub.
- **The device save** (`<save>_device`, for a game that mounts a device save) is not synced: Eden keeps device saves
  apart from the user's save and Calamansi and Duet Plus sync only the latter. It stays on this device; a pull replaces
  the main save only.
- Three-way, per save (this device, the PC's copy, the hash both agreed on at the last sync): the side that changed wins;
  a save missing on one side is filled from the other (a deletion never travels); both changed is a conflict for you.

## Safety

- **A running game's save is never touched.** Each save is read and written under its lock (`<save>.lock`, which the game
  holds while its process lives, as Back up and Restore do). A save that is in use is left for the next sync; the upload
  after a game retries until the game's process has let go of it.
- A restore or a save commit stopped part way is finished first (the restore journal, as a game start does).
- Before a pull replaces a save, two backups: Save sync's own (the newest three, in the app's storage), and a Peanuts
  backup (`<stamp>-before-sync`, main and device save, checked file by file) where *Back up saves* puts its backups, so
  *Restore saves…* brings it back.

## How it is built

- `android/app/src/main/java/dev/peanuts/sync/`: `SaveSync.java` and `SaveMerge.java` are Java ports of the engine
  Calamansi and Duet Plus share (`SaveSync.kt`, `SaveMerge.kt`): the same REST calls, folder, ignores, SQLite table,
  hashes and decisions. Ported rather than copied because this app has no Kotlin, AndroidX or Material (its dialogs are
  the platform's); keep the ports in step with the Kotlin files. `SaveUnits.java` maps units to save folders and holds
  SaveStore's lock and journal; `PeanutsSaveSync.java` wires it to the app.
- Syncthing: the arm64 binary from Syncthing-Fork's release APK, the version and SHA-256 Calamansi and Duet Plus pin
  (`peanuts/gradle/syncthing.gradle`), stored in the APK as `lib/arm64-v8a/libsyncthing.so` (about 35 MB). The APK's
  libraries are not extracted (`extractNativeLibs="false"`) and an app may not run a file it can write, so Syncthing
  is started through the system linker straight from the APK (`/system/bin/linker64 <apk>!/lib/arm64-v8a/libsyncthing.so`).
- Ports: Syncthing's GUI and listen ports are 18400 / 22400 for the release; any other app id (the test app, a
  `-PnxApp` build) gets a pair of its own from 18401 / 22401 up, from its id. Calamansi uses 18384 / 22100 and Duet Plus
  18385 / 22101, so all of them run side by side on one handheld.
- Tests: `peanuts/tests/test_save_sync.py` (the JVM: the decisions, the ports, the unit mapping, push and pull with both
  backups, a conflict, the restore journal, a save held by another process, and the hash against `SaveMerge.kt`'s rule).

Known limits: a save file the host had to rename on a case collision (`.dm-case-N`, its guest name in an xattr) syncs
under that name. The upload after a game is scheduled from the in-game Stop and Back; a game that crashes is synced by
the next background or periodic sync.

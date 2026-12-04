// SPDX-FileCopyrightText: Copyright 2026 tapionallanaire
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.peanuts.sync;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * What Peanuts' saves are to Save sync, without Android classes (peanuts/tests/test_save_sync.py runs it on a desktop JVM with upstream's SaveStore):
 * a unit is a title ID (16 upper-case hex digits, as Eden names its save folders and the hub holds them under switch/), its contents the files of that
 * game's save folder (the host's DM_SAVE: the game's save:/ root, as Eden's &lt;user save&gt;/&lt;title ID&gt;/). The device save &lt;save&gt;_device beside it
 * is not a unit: Eden keeps device saves apart from the user's (Duet Plus and Calamansi sync only the user's), so it stays on this device.
 * The guard is SaveStore's: a save is held under its lock, as a game start holds it (a running game's save is never read or written), after its restore
 * journal is finished; a pull is preceded by a SaveStore backup, which Restore saves lists.
 */
final class SaveUnits {
    static final String RELEASE_ID = "dev.nxnative.android.peanuts";

    private SaveUnits() {}

    /**
     * Syncthing's {GUI, listen} ports for this app: the release 18400 / 22400, any other app id (the test app, a -PnxApp build) a port pair of its own
     * from 18401 / 22401 up, from its id, so two Peanuts apps on one device never share a Syncthing. Calamansi uses 18384 / 22100, Duet Plus 18385 / 22101.
     */
    static int[] ports(String applicationId) {
        int slot = RELEASE_ID.equals(applicationId) ? 0 : 1 + Math.floorMod(applicationId.hashCode(), 47);
        return new int[] {18400 + slot, 22400 + slot};
    }

    /**
     * The units this device syncs: each game of the library (title ID → its save folder, null when its picked folder is gone) whose save exists here or
     * which the synced folder has. A synced save of a game not in the library has no place here and stays on the hub.
     */
    static Map<String, File> units(Map<String, File> saves, List<String> remote) {
        Map<String, File> out = new LinkedHashMap<>();
        for (Map.Entry<String, File> e : saves.entrySet()) {
            File s = e.getValue();
            if (s != null && (s.exists() || remote.contains(e.getKey()))) out.put(e.getKey(), s);
        }
        return out;
    }

    /** SaveStore's lock and journal around a unit, and its backup before a pull. backupsOf: title ID → the backups folder (SaveUi.target), null for none */
    static final class Locks implements SaveMerge.UnitGuard {
        private final Function<String, File> backupsOf;

        Locks(Function<String, File> backupsOf) { this.backupsOf = backupsOf; }

        @Override public AutoCloseable hold(String unit, File local) throws IOException {
            AutoCloseable lock = (AutoCloseable) store("tryLock", new Class<?>[] {File.class}, local);
            if (lock == null) return null;   // its game runs (GameActivity holds it while its process lives), or a backup or restore of it works
            try {
                store("recoverLocked", new Class<?>[] {File.class}, local);   // a restore or a save commit stopped part way is finished first, as a game start does
                if ((Boolean) store("pending", new Class<?>[] {File.class}, local)) throw new IOException(local + " has an unfinished restore");
            } catch (IOException | RuntimeException e) {
                close(lock);
                throw e;
            }
            return lock;
        }

        @Override public void beforePull(String unit, File local) throws IOException {
            File dir = backupsOf.apply(unit);
            if (dir == null || !local.isDirectory() || !(Boolean) store("hasFiles", new Class<?>[] {File.class}, local)) return;
            String name = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + "-before-sync";
            store("backupLocked", new Class<?>[] {File.class, File.class, String.class}, local, dir, name);   // the save and its device save, checked file by file
        }

        private static void close(AutoCloseable c) { try { c.close(); } catch (Exception e) { /* the process ending releases it */ } }
    }

    /** A static method of upstream's SaveStore (dev.nxnative.android, package-private), as dev.peanuts reaches upstream's classes elsewhere */
    static Object store(String name, Class<?>[] types, Object... args) throws IOException {
        try {
            Method m = Class.forName("dev.nxnative.android.SaveStore").getDeclaredMethod(name, types);
            m.setAccessible(true);
            return m.invoke(null, args);
        } catch (InvocationTargetException e) {
            Throwable c = e.getCause();
            if (c instanceof IOException) throw (IOException) c;
            if (c instanceof RuntimeException) throw (RuntimeException) c;
            throw new IOException(name + ": " + c, c);
        } catch (ReflectiveOperationException e) {
            throw new IOException("SaveStore." + name + ": " + e, e);
        }
    }
}

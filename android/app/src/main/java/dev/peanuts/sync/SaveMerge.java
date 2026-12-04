// SPDX-FileCopyrightText: Copyright 2026 tapionallanaire
// SPDX-License-Identifier: GPL-3.0-or-later
// Steam-style save reconciliation, independent of Android so it can be checked on a desktop JVM (peanuts/tests/test_save_sync.py).
// A Java port of SaveMerge.kt, which Calamansi (org.calamansi.sync) and Duet Plus (org.yuzu.yuzu_emu.duo.sync) keep identical: the same decisions,
// hashes and file moves, so a save hashed here matches the hash those apps computed. Keep it in step with SaveMerge.kt. Peanuts adds one thing,
// UnitGuard: its save lock and its own backup around each unit. saveKey and savesUnder (ROM-named and folder-tree consoles) are not ported: Peanuts
// syncs Switch title folders only.

package dev.peanuts.sync;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

final class SaveMerge {
    private SaveMerge() {}

    /** What to do with one save, given its hash here, in the synced folder, and at the last sync (null = absent). */
    enum Action { NONE, PULL, PUSH, CONFLICT }

    static Action decide(String local, String remote, String base) {
        if (Objects.equals(local, remote)) return Action.NONE;
        // Never let a deletion travel: a save missing on one side is filled from the other.
        if (remote == null) return Action.PUSH;
        if (local == null) return Action.PULL;
        if (local.equals(base)) return Action.PULL;
        if (remote.equals(base)) return Action.PUSH;
        return Action.CONFLICT;
    }

    /** Syncthing's own files and half-written temporaries; never part of a save. */
    static boolean isSyncthingFile(String name) {
        return name.startsWith(".st") || name.startsWith("~syncthing~") || name.startsWith(".syncthing.") || name.contains(".sync-conflict-");
    }

    private static List<File> saveFiles(File unit) {
        List<File> out = new ArrayList<>();
        if (unit.isFile()) { out.add(unit); return out; }
        walk(unit, out);
        out.sort(Comparator.comparing(File::getPath));
        return out;
    }

    private static void walk(File dir, List<File> out) {
        File[] l = dir.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (isSyncthingFile(f.getName())) continue;
            if (f.isDirectory()) walk(f, out);
            else if (f.isFile()) out.add(f);
        }
    }

    private static String rel(File f, File root) { return root.toPath().relativize(f.toPath()).toString().replace(File.separatorChar, '/'); }

    /** Cheap change marker: file count, total size, newest mtime. Equal stamps reuse the cached hash. */
    static String stamp(File unit) {
        if (!unit.exists()) return null;
        long size = 0, newest = 0;
        List<File> files = saveFiles(unit);
        for (File f : files) { size += f.length(); newest = Math.max(newest, f.lastModified()); }
        return files.size() + ":" + size + ":" + newest;
    }

    /**
     * Content hash over relative paths and bytes (not mtimes); null when the save is absent or holds no bytes (melonDS
     * creates an empty .sav before a game first writes one).
     */
    static String hash(File unit) throws IOException {
        List<File> files = saveFiles(unit);
        if (files.stream().allMatch(f -> f.length() == 0L)) return null;
        MessageDigest md;
        try { md = MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        byte[] buf = new byte[64 * 1024];
        for (File f : files) {
            md.update(rel(f, unit).getBytes(StandardCharsets.UTF_8));
            md.update((byte) 0);
            try (InputStream in = Files.newInputStream(f.toPath())) {
                for (int n; (n = in.read(buf)) >= 0; ) md.update(buf, 0, n);
            }
            md.update((byte) 0);
        }
        StringBuilder s = new StringBuilder();
        for (byte b : md.digest()) s.append(String.format("%02x", b));
        return s.toString();
    }

    private static void copyTo(File from, File to) throws IOException {
        File p = to.getParentFile();
        if (p != null) Files.createDirectories(p.toPath());
        Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    static void deleteRecursively(File f) {
        File[] l = f.isDirectory() && !Files.isSymbolicLink(f.toPath()) ? f.listFiles() : null;
        if (l != null) for (File c : l) deleteRecursively(c);
        f.delete();
    }

    private static void copyRecursively(File from, File to) throws IOException {
        if (from.isDirectory()) {
            Files.createDirectories(to.toPath());
            File[] l = from.listFiles();
            if (l != null) for (File c : l) copyRecursively(c, new File(to, c.getName()));
        } else copyTo(from, to);
    }

    /**
     * Replaces to with a copy of from (a file or a folder), staging the copy next to to first so a failed copy
     * never leaves half a save behind.
     */
    static void replaceSave(File from, File to) throws IOException {
        File parent = to.getParentFile();
        if (parent != null) parent.mkdirs();
        File incoming = new File(to.getPath() + ".incoming"), old = new File(to.getPath() + ".old");
        deleteRecursively(incoming);
        deleteRecursively(old);
        if (from.isFile()) copyTo(from, incoming);
        else {
            incoming.mkdirs();
            for (File f : saveFiles(from)) copyTo(f, new File(incoming, rel(f, from)));
        }
        if (to.exists() && !to.renameTo(old)) throw new IOException("cannot move " + to + " aside");
        if (!incoming.renameTo(to)) {
            old.renameTo(to);
            throw new IOException("cannot move " + incoming + " into place");
        }
        deleteRecursively(old);
    }

    /**
     * Save units under root, depth levels down (Switch title folders are depth 1; 3DS high/low title pairs are 2).
     * Keys are relative paths with '/', identical between a device's save folder and the synced folder.
     */
    static List<String> listUnits(File root, int depth) {
        List<String> level = List.of("");
        for (int d = 0; d < depth; d++) {
            List<String> next = new ArrayList<>();
            for (String rel : level) {
                File[] l = new File(root, rel).listFiles();
                if (l == null) continue;
                Arrays.sort(l);   // (Kotlin's listFiles order is the file system's; sorted here only so a log reads the same twice)
                for (File f : l) {
                    String n = f.getName();
                    if (isSyncthingFile(n) || n.endsWith(".incoming") || n.endsWith(".old")) continue;
                    next.add(rel.isEmpty() ? n : rel + "/" + n);
                }
            }
            level = next;
        }
        return level;
    }

    /** What reconciling reads and records per unit of one console; SaveSync keeps it in SQLite. */
    interface SyncState {
        /** Hash of a save; side is "local" or "remote", so each side's hash can be cached. */
        String hash(String unit, String side, File file) throws IOException;
        String base(String unit);
        void synced(String unit, String hash, String state);
        void conflict(String unit);
    }

    /** Peanuts: what an app adds around each unit (Peanuts: its save lock and restore journal, and a backup of its own). NONE adds nothing. */
    interface UnitGuard {
        /** Holds the unit's save while it is reconciled; null when it is in use (its game runs): the unit is then left for the next sync */
        AutoCloseable hold(String unit, File local) throws IOException;
        /** Before a pull replaces the save, after the engine's own backup */
        void beforePull(String unit, File local) throws IOException;

        UnitGuard NONE = new UnitGuard() {
            @Override public AutoCloseable hold(String unit, File local) { return () -> {}; }
            @Override public void beforePull(String unit, File local) {}
        };
    }

    /** What reconcileUnits did: the units both sides changed (left for the user), whether anything was pushed, the units in use (Peanuts) */
    static final class Result {
        final List<String> conflicts = new ArrayList<>(), busy = new ArrayList<>();
        boolean pushed;
    }

    /**
     * Reconciles one console: units maps each unit to where it lives on this device, remoteRoot is the console's
     * part of the synced folder, pulls back up the replaced save under backups/&lt;unit&gt;.
     */
    static Result reconcileUnits(Map<String, File> units, File remoteRoot, File backups, SyncState state, Consumer<String> log, UnitGuard guard) {
        Result r = new Result();
        for (Map.Entry<String, File> e : units.entrySet()) {
            String unit = e.getKey();
            File local = e.getValue();
            try (AutoCloseable held = guard.hold(unit, local)) {
                if (held == null) { r.busy.add(unit); log.accept("busy " + unit); continue; }
                File remote = new File(remoteRoot, unit);
                String l = state.hash(unit, "local", local), rh = state.hash(unit, "remote", remote);
                switch (decide(l, rh, state.base(unit))) {
                    case NONE:
                        if (l != null) state.synced(unit, l, "synced");
                        break;
                    case PULL:
                        backupSave(local, new File(backups, unit), 3);
                        guard.beforePull(unit, local);
                        replaceSave(remote, local);
                        state.synced(unit, rh, "pulled");
                        log.accept("pulled " + unit);
                        break;
                    case PUSH:
                        replaceSave(local, remote);
                        state.synced(unit, l, "pushed");
                        r.pushed = true;
                        log.accept("pushed " + unit);
                        break;
                    case CONFLICT:
                        state.conflict(unit);
                        r.conflicts.add(unit);
                        log.accept("conflict " + unit);
                        break;
                }
            } catch (Exception ex) {
                // One unreadable or unwritable save must not stop the others; it is retried at the next sync.
                log.accept("failed " + unit + ": " + ex);
            }
        }
        return r;
    }

    /** The user's answer to a conflict: keep this device's save (push it) or take the synced one (pull it). */
    static void resolveConflict(String unit, File local, File remote, File backups, boolean keepLocal, SyncState state, UnitGuard guard) throws Exception {
        try (AutoCloseable held = guard.hold(unit, local)) {
            if (held == null) throw new IOException("the game is running: stop it first");
            if (keepLocal) {
                replaceSave(local, remote);
                state.synced(unit, Objects.requireNonNull(hash(local)), "pushed");
            } else {
                backupSave(local, new File(backups, unit), 3);
                guard.beforePull(unit, local);
                replaceSave(remote, local);
                state.synced(unit, Objects.requireNonNull(hash(remote)), "pulled");
            }
        }
    }

    /** Keeps the newest keep copies of save under dir before it is overwritten by a pull. */
    static void backupSave(File save, File dir, int keep) throws IOException {
        if (!save.exists()) return;
        File target = new File(dir, Long.toString(System.currentTimeMillis()));
        if (save.isFile()) copyTo(save, new File(target, save.getName()));
        else copyRecursively(save, target);
        File[] l = dir.listFiles();
        if (l == null) return;
        Arrays.sort(l, Comparator.comparing(File::getName).reversed());
        for (int i = keep; i < l.length; i++) deleteRecursively(l[i]);
    }
}

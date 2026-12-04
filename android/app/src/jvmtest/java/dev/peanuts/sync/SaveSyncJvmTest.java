// PEANUTS: a test of the fork's Save sync (dev.peanuts.sync, peanuts/tests/test_save_sync.py); upstream has no dev.peanuts tests
package dev.peanuts.sync;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Save sync's units and guard on the JVM (peanuts/tests/test_save_sync.py compiles this with dev.peanuts.sync's SaveMerge and SaveUnits and upstream's
 * SaveStore). Modes: "check &lt;dir&gt;" runs the checks; "hash &lt;folder&gt;" prints SaveMerge.hash (the runner compares it with SaveMerge.kt's rule);
 * "hold &lt;save&gt;" takes the save's lock as a game's process does and keeps it until stdin closes; "locked &lt;dir&gt;" reconciles a save another process holds.
 */
public final class SaveSyncJvmTest {
    static final String ZA = "0100F43008C44000";

    public static void main(String[] a) throws Exception {
        switch (a[0]) {
            case "check": check(new File(a[1])); break;
            case "hash": System.out.println(SaveMerge.hash(new File(a[1]))); break;
            case "hold": {
                AutoCloseable l = (AutoCloseable) SaveUnits.store("tryLock", new Class<?>[] {File.class}, new File(a[1]));
                if (l == null) throw new AssertionError("not taken");
                System.out.println("held");
                System.out.flush();
                new BufferedReader(new InputStreamReader(System.in)).readLine();
                l.close();
                break;
            }
            case "locked": locked(new File(a[1])); break;
            default: throw new IllegalArgumentException(a[0]);
        }
    }

    static void eq(Object want, Object got, String what) { if (want == null ? got != null : !want.equals(got)) throw new AssertionError(what + ": want " + want + ", got " + got); }
    static void yes(boolean b, String what) { if (!b) throw new AssertionError(what); }

    static void write(File f, String s) throws Exception { f.getParentFile().mkdirs(); Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8)); }
    static String read(File f) throws Exception { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    /** SyncState in memory, as SaveSync's SQLite keeps it */
    static final class Mem implements SaveMerge.SyncState {
        final Map<String, String> base = new HashMap<>(), state = new HashMap<>();
        @Override public String hash(String unit, String side, File f) throws java.io.IOException { return SaveMerge.hash(f); }
        @Override public String base(String unit) { return base.get(unit); }
        @Override public void synced(String unit, String hash, String s) { base.put(unit, hash); state.put(unit, s); }
        @Override public void conflict(String unit) { state.put(unit, "conflict"); }
    }

    static void check(File root) throws Exception {
        // the decision table, as SaveMerge.kt's decide
        eq(SaveMerge.Action.NONE, SaveMerge.decide("a", "a", null), "same");
        eq(SaveMerge.Action.PUSH, SaveMerge.decide("a", null, "a"), "missing on the hub");
        eq(SaveMerge.Action.PULL, SaveMerge.decide(null, "a", "a"), "missing here");
        eq(SaveMerge.Action.PULL, SaveMerge.decide("a", "b", "a"), "hub changed");
        eq(SaveMerge.Action.PUSH, SaveMerge.decide("b", "a", "a"), "this device changed");
        eq(SaveMerge.Action.CONFLICT, SaveMerge.decide("b", "c", "a"), "both changed");
        eq(SaveMerge.Action.CONFLICT, SaveMerge.decide("b", "c", null), "both, never synced");

        // ports: the release its own pair, the test app another, neither Calamansi's nor Duet Plus's
        int[] rel = SaveUnits.ports(SaveUnits.RELEASE_ID), test = SaveUnits.ports(SaveUnits.RELEASE_ID + ".test");
        eq(18400, rel[0], "release GUI port"); eq(22400, rel[1], "release listen port");
        yes(test[0] != rel[0] && test[1] != rel[1] && test[0] > 18400 && test[0] < 18448 && test[1] - test[0] == 4000, "test app ports " + test[0] + "/" + test[1]);

        // the unit mapping: library games whose save exists here or is on the hub; a gone picked folder (null) never
        File saves = new File(root, "app/saves"), hub = new File(root, "hub/switch");
        File za = new File(saves, ZA), other = new File(saves, "0100000000010000"), notHere = new File(saves, "01006F8002326000");
        write(new File(za, "main"), "peanuts save v1");
        write(new File(hub, "0100000000010000/main"), "hub only");
        write(new File(hub, "0100AAAA00000000/main"), "a game not in this library");
        Map<String, File> lib = new LinkedHashMap<>();
        lib.put(ZA, za); lib.put("0100000000010000", other); lib.put("01006F8002326000", notHere); lib.put("01002DA013484000", null);
        Map<String, File> units = SaveUnits.units(lib, SaveMerge.listUnits(hub, 1));
        eq(List.of(ZA, "0100000000010000"), new ArrayList<>(units.keySet()), "units");
        eq(za, units.get(ZA), "a unit is the game's save folder");

        // first sync: this device's save goes up as <title ID>/<the save folder's files>, Eden's layout; the hub-only save comes down
        File backups = new File(root, "app/save-sync-backups/switch"), ownBackups = new File(root, "Switch2/save-backups");
        Mem st = new Mem();
        List<String> pulledInto = new ArrayList<>();
        SaveMerge.UnitGuard locks = new SaveUnits.Locks(u -> new File(ownBackups, u)), guard = new SaveMerge.UnitGuard() {
            @Override public AutoCloseable hold(String unit, File local) throws java.io.IOException { return locks.hold(unit, local); }
            @Override public void beforePull(String unit, File local) throws java.io.IOException { pulledInto.add(unit); locks.beforePull(unit, local); }
        };
        SaveMerge.Result r = SaveMerge.reconcileUnits(units, hub, backups, st, s -> {}, guard);
        yes(r.pushed && r.conflicts.isEmpty() && r.busy.isEmpty(), "first sync");
        eq("peanuts save v1", read(new File(hub, ZA + "/main")), "pushed as switch/<id>/main");
        eq("hub only", read(new File(other, "main")), "pulled into saves/<id>/main");
        eq(SaveMerge.hash(za), SaveMerge.hash(new File(hub, ZA)), "the same files hash the same on both sides");
        yes(!new File(saves, "0100AAAA00000000").exists(), "a hub save of a game not in the library stays on the hub");
        yes(!new File(ownBackups, "0100000000010000").exists(), "nothing to back up for a save that was not here");
        pulledInto.clear();

        // Eden (Duet Plus) writes a newer save on the hub: it comes down; the replaced one is kept twice, by the engine and as a SaveStore backup
        write(new File(hub, ZA + "/main"), "eden save v2");
        write(new File(za + "_device", "device.bin"), "device save, stays");
        r = SaveMerge.reconcileUnits(units, hub, backups, st, s -> {}, guard);
        eq("eden save v2", read(new File(za, "main")), "pulled the hub's newer save");
        eq("device save, stays", read(new File(za + "_device", "device.bin")), "the device save is not a unit");
        eq(List.of(ZA), pulledInto, "the guard's backup ran before the pull");
        File[] engine = new File(backups, ZA).listFiles();
        yes(engine != null && engine.length == 1 && read(new File(engine[0], "main")).equals("peanuts save v1"), "engine backup of the replaced save");
        File[] own = new File(ownBackups, ZA).listFiles((d, n) -> n.endsWith("-before-sync"));
        yes(own != null && own.length == 1, "a SaveStore backup named <stamp>-before-sync");
        eq("peanuts save v1", read(new File(own[0], "main/main")), "it holds the replaced main save");
        eq("device save, stays", read(new File(own[0], "device/device.bin")), "and the device save");
        yes(new File(ownBackups, ZA + "/" + own[0].getName() + ".manifest.tsv").isFile(), "with its manifest (Restore saves lists it)");
        yes(!new File(za + ".old").exists() && !new File(za + ".incoming").exists(), "no staging folders left");

        // both changed: a conflict, nothing touched
        write(new File(hub, ZA + "/main"), "eden v3");
        write(new File(za, "main"), "peanuts v3");
        r = SaveMerge.reconcileUnits(units, hub, backups, st, s -> {}, guard);
        eq(List.of(ZA), r.conflicts, "conflict");
        eq("peanuts v3", read(new File(za, "main")), "conflict: this device's save untouched");
        eq("eden v3", read(new File(hub, ZA + "/main")), "conflict: the hub's untouched");
        SaveMerge.resolveConflict(ZA, za, new File(hub, ZA), backups, true, st, guard);
        eq("peanuts v3", read(new File(hub, ZA + "/main")), "keep this device's");

        // a save whose lock this process holds already (a backup or restore of it working): left alone, reported busy
        write(new File(hub, ZA + "/main"), "eden v4");
        try (AutoCloseable held = (AutoCloseable) SaveUnits.store("tryLock", new Class<?>[] {File.class}, za)) {
            yes(held != null, "lock taken");
            r = SaveMerge.reconcileUnits(units, hub, backups, st, s -> {}, guard);
            eq(List.of(ZA), r.busy, "busy");
            eq("peanuts v3", read(new File(za, "main")), "a held save is not pulled into");
            boolean refused = false;
            try { SaveMerge.resolveConflict(ZA, za, new File(hub, ZA), backups, false, st, guard); } catch (java.io.IOException e) { refused = true; }
            yes(refused, "a conflict's answer waits while the save is held");
        }
        r = SaveMerge.reconcileUnits(units, hub, backups, st, s -> {}, guard);
        eq("eden v4", read(new File(za, "main")), "pulled once the lock is free");

        // the restore journal: a swap stopped part way (.pend1 naming its .restore copy) is finished before the save is read
        // (a file of another name: Windows' rename does not replace, the journal's stage 2 relies on POSIX's that does)
        File restore = new File(za + ".restore");
        write(new File(restore, "restored.bin"), "restored v5");
        write(new File(za + ".pend1"), restore.getAbsolutePath());
        r = SaveMerge.reconcileUnits(units, hub, backups, st, s -> {}, guard);
        eq("restored v5", read(new File(za, "restored.bin")), "the restore finished first");
        yes(!new File(za, "main").exists(), "as a whole (stage 1 removed what the restored save lacks)");
        eq("restored v5", read(new File(hub, ZA + "/restored.bin")), "then the restored save went up");
        yes(!new File(hub, ZA + "/main").exists(), "replacing the hub's copy as a whole");
        yes(!new File(za + ".pend1").exists() && !restore.exists(), "journal cleared");
        System.out.println("ok");
    }

    /** Another process (a running game) holds the save: nothing is read or written, the unit is busy */
    static void locked(File root) throws Exception {
        File za = new File(root, "app/saves/" + ZA), hub = new File(root, "hub/switch");
        Map<String, File> units = new LinkedHashMap<>();
        units.put(ZA, za);
        Mem st = new Mem();
        st.base.put(ZA, SaveMerge.hash(za));   // the hub changed since the last sync: a pull, were the save free
        SaveMerge.Result r = SaveMerge.reconcileUnits(units, hub, new File(root, "app/save-sync-backups/switch"), st, s -> {}, new SaveUnits.Locks(u -> new File(root, "Switch2/save-backups/" + u)));
        eq(List.of(ZA), r.busy, "busy while the game runs");
        eq("game is writing", read(new File(za, "main")), "the running game's save untouched");
        yes(!new File(root, "Switch2/save-backups").exists() && !new File(root, "app/save-sync-backups").exists(), "no backup either");
        System.out.println("ok");
    }
}

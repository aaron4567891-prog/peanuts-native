package dev.nxnative.android;
// PEANUTS: new file. Settings › Library › Save folder (dev.peanuts.folders.FolderKinds.SAVES, PeanutsPrefs.saveDir): one folder that holds every game's save,
// <folder>/<title ID>, so a sync app such as Syncthing can reach them. It lives in this package because SaveStore is package-private.

import android.app.Activity;
import android.app.AlertDialog;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The saves when Settings › Library › Save folder changes. Each game without a save folder of its own (Folders) has its save copied from where it played
 * until now into where it plays from now on: the main save, its device save (&lt;save&gt;_device) and the other users' saves (&lt;save&gt;_user_&lt;uid&gt;).
 * <ul>
 * <li>Nothing is ever deleted, moved or overwritten: the old folder stays as it was, and a game whose new place holds a save already keeps that one (a folder a
 *     sync app filled from another device, say) and is named in the summary.</li>
 * <li>Each part is copied into a staging folder beside it, checked (every file's size), and renamed into place; the main save last, as its appearing is what
 *     makes the new place the game's save ({@link #pick}).</li>
 * <li>Under the save's lock: a game that runs (or a backup or restore of it) stops the change before anything is copied, and the setting goes back to what
 *     it was. So does a copy that fails: no game is ever left playing an empty save while its own is somewhere else.</li>
 * </ul>
 */
public final class DefaultSaves {
    private DefaultSaves() {}

    private static final Pattern TITLE_ID = Pattern.compile("[0-9A-Fa-f]{16}");
    private static final String STAGING = ".copying";

    /**
     * Which of the two plays (AppStorage.save): the save folder's, unless the app's holds a save and the save folder's does not, so a save made before the
     * folder was set (or one not copied yet) is never hidden. The save folder's counts once its main save holds a file or a swap into it is unfinished
     */
    static File pick(File app, File def) {
        if (def == null || SaveStore.same(def, app)) return app;
        if (SaveStore.hasFiles(def) || SaveStore.pending(def)) return def;
        return appHas(app) ? app : def;
    }

    private static boolean appHas(File app) {
        if (SaveMigrate.hasSave(app) || SaveStore.pending(app)) return true;
        for (File u : UserSaveDirs.others(app).values()) if (SaveStore.hasFiles(u)) return true;
        return false;
    }

    /** "Name [0100…]": the title ID in brackets at the end of a game's folder */
    private static final Pattern NAMED = Pattern.compile(".*\\[([0-9A-Fa-f]{16})\\]");

    /** The title ID a folder in a save folder belongs to (named "Name [ID]" or the ID alone), else null; a device or user save beside it is not one */
    static String idOf(String folder) {
        if (TITLE_ID.matcher(folder).matches()) return folder.toUpperCase(Locale.ROOT);
        java.util.regex.Matcher m = NAMED.matcher(folder);
        return m.matches() ? m.group(1).toUpperCase(Locale.ROOT) : null;
    }

    /**
     * A game's folder in a save folder root: one there already that belongs to it (idOf; one with a save first), so a folder renamed by hand keeps working;
     * else "&lt;name&gt; [&lt;ID&gt;]" with the name made safe for every filesystem a sync app may copy it to, or the ID alone without a name
     */
    static File folderIn(File root, String id, String name) {
        String[] l = root.list();
        File found = null;
        if (l != null) {
            java.util.Arrays.sort(l);
            for (String n : l) {
                if (!id.equals(idOf(n))) continue;
                File d = new File(root, n);
                if (!d.isDirectory()) continue;
                if (SaveStore.hasFiles(d) || SaveStore.pending(d)) return d;
                if (found == null) found = d;
            }
        }
        if (found != null) return found;
        return new File(root, folderName(id, name));
    }

    /** "&lt;name&gt; [&lt;ID&gt;]" with the name made safe (cleanName), or the ID alone without a name: a game's folder here, and its name in the system file
     *  picker (SavesProvider) */
    static String folderName(String id, String name) {
        String clean = cleanName(name);
        return clean.isEmpty() ? id : clean + " [" + id + "]";
    }

    /** A game's name as a folder name: no \ / : * ? " < > | or control characters (Windows, FAT and exFAT refuse them), no ™ ® ©, single spaces, no dot
     *  or space at the end, at most 80 characters */
    static String cleanName(String name) {
        if (name == null) return "";
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}™®©]", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > 80) s = s.substring(0, 80).trim();
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        return s;
    }

    /** Where a game's default save is with this save folder root (null: the app's storage), as AppStorage.save decides it */
    private static File placeFor(Activity a, String root, String id, String name) {
        File app = AppStorage.appSave(a, id);
        if (root == null) return app;
        return pick(app, folderIn(new File(root), id, name));
    }

    /** The target for a game in a root: the folder itself, whether or not it holds a save */
    private static File targetFor(Activity a, String root, String id, String name) {
        return root == null ? AppStorage.appSave(a, id) : folderIn(new File(root), id, name);
    }

    /** Whether a picked folder looks like one game's save rather than the folder that holds them (a title ID, or a device or user save of one) */
    public static String refuse(String path) {
        String n = new File(path).getName();
        if (idOf(n) != null || n.endsWith(SaveStore.DEVICE_SUFFIX) || n.contains(SaveStore.USER_SUFFIX))
            return "That looks like one game's save folder. Pick the folder that should hold every game's save (an empty folder such as \"Switch saves\"): "
                    + "each game gets a folder of its own inside it.";
        return null;
    }

    /** The games whose default save the change concerns, by title ID with their names: the added games, the profiles' names for the others, and every
     *  game's folder in either place, less the games with a save folder of their own */
    private static Map<String, String> games(Activity a, String from, String to) {
        Map<String, String> ids = new LinkedHashMap<>();
        for (Game g : Game.load(a)) ids.put(g.titleId.toUpperCase(Locale.ROOT), g.name);
        List<File> roots = new ArrayList<>();
        roots.add(new File(AppStorage.root(a), "saves"));
        if (from != null) roots.add(new File(from));
        if (to != null) roots.add(new File(to));
        Map<String, String> profiles = new java.util.HashMap<>();
        for (Profile p : Profile.all()) profiles.put(p.titleId.toUpperCase(Locale.ROOT), p.name);
        for (File r : roots) {
            String[] l = r.list();
            if (l != null) for (String n : l) {
                String id = idOf(n);
                if (id != null && new File(r, n).isDirectory()) ids.putIfAbsent(id, profiles.get(id));
            }
        }
        ids.keySet().removeIf(id -> Prefs.folder(a, "save_" + id) != null);
        return ids;
    }

    /** A game's name for the summary: its name, else its title ID */
    private static String label(Map.Entry<String, String> e) { return e.getValue() != null && !e.getValue().isEmpty() ? e.getValue() : e.getKey(); }

    /**
     * The save folder goes from {@code from} to {@code to} (either null: the app's storage): every game's save copied across (see the class comment), then a
     * summary. {@code after} runs on the UI thread once it is closed: true when the saves are in place (the caller keeps or makes the change), false when a
     * game ran or a copy failed (the caller keeps or puts back {@code from})
     */
    public static void changed(Activity a, String from0, String to, java.util.function.Consumer<Boolean> after) {
        // the same folder picked again (Pick another): the saves still in the app's storage are copied in, the ones there already stay
        String from = from0 != null && to != null && SaveStore.same(new File(from0), new File(to)) ? null : from0;
        AlertDialog wait = new PadFocus.Builder(a).setTitle("Save folder").setMessage("Copying the saves…").setCancelable(false).show();
        new Thread(() -> {
            Result r = copyAll(a, from, to);
            a.runOnUiThread(() -> {
                try { wait.dismiss(); } catch (RuntimeException e) { /* the activity went */ }
                boolean ok = r.stop == null;
                if (!a.isFinishing() && !a.isDestroyed()) summary(a, to, r).setPositiveButton("OK", null).setOnDismissListener(x -> after.accept(ok)).show();
                else after.accept(ok);
            });
        }, "nx-save-folder").start();
    }

    /** Title ID folders in a save folder (its Settings row's line), without looking inside them */
    public static int count(String root) {
        String[] l = root == null ? null : new File(root).list();
        int n = 0;
        if (l != null) for (String s : l) if (idOf(s) != null) n++;
        return n;
    }

    private static final class Result {
        final List<String> copied = new ArrayList<>(), kept = new ArrayList<>();
        String stop;   // why nothing was changed: a game runs, or a copy failed
    }

    private static Result copyAll(Activity a, String from, String to) {
        Result r = new Result();
        boolean access = android.os.Environment.isExternalStorageManager();
        for (String root : new String[] {from, to})
            if (root != null && !access && !SaveStore.inside(new File(root), AppStorage.root(a))) {
                r.stop = "The app needs All files access to copy the saves into " + root + " and play them from there. Allow it (Settings › Library › Allow file access), "
                        + "then pick the folder again. The save folder was not changed.";
                return r;
            }
        Map<String, String> ids = games(a, from, to);
        // a game that runs stops the change before anything is copied
        for (Map.Entry<String, String> e : ids.entrySet()) {
            File src = placeFor(a, from, e.getKey(), e.getValue());
            if (SaveStore.inUse(src)) { r.stop = label(e) + " is running, or a backup or restore of its save is: stop it first. The save folder was not changed."; return r; }
        }
        for (Map.Entry<String, String> e : ids.entrySet()) {
            File src = placeFor(a, from, e.getKey(), e.getValue()), dst = targetFor(a, to, e.getKey(), e.getValue());
            if (SaveStore.same(src, dst) || !appHas(src)) continue;   // nothing to copy
            if (SaveStore.hasFiles(dst) || SaveStore.pending(dst)) { r.kept.add(label(e)); continue; }   // never over a save: the one there plays
            try (SaveStore.Lock ls = SaveStore.lock(src); SaveStore.Lock ld = SaveStore.lock(dst)) {
                for (Map.Entry<String, File> u : UserSaveDirs.others(src).entrySet())
                    copyPart(u.getValue(), new File(dst.getPath() + SaveStore.USER_SUFFIX + u.getKey()));
                copyPart(SaveStore.device(src), SaveStore.device(dst));
                copyPart(src, dst);   // last: the main save appearing makes this the game's save
                r.copied.add(label(e));
            } catch (IOException | RuntimeException x) {
                r.stop = "Copying " + label(e) + "'s save failed (" + x.getMessage() + "). The save folder was not changed; what was copied stays in " + dst.getParent() + ".";
                return r;
            }
        }
        return r;
    }

    /** One part into place through a staging folder beside it; a part with no file is skipped, and so is a target part that holds a file already */
    private static void copyPart(File from, File to) throws IOException {
        if (!SaveStore.hasFiles(from) || SaveStore.hasFiles(to)) return;
        File parent = to.getAbsoluteFile().getParentFile();
        if (parent == null || !parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create " + parent);
        File stage = new File(parent, "." + to.getName() + STAGING);
        SaveStore.deleteTree(stage);   // this copy's own staging folder, left by one that stopped
        long[] want = new long[2], got = new long[2];
        copyTree(from, stage, want);
        count(stage, got);
        if (want[0] != got[0] || want[1] != got[1]) throw new IOException("the copy of " + from + " does not match it (" + got[0] + " of " + want[0] + " files)");
        if (to.exists() && !deleteEmpty(to)) throw new IOException(to + " is in the way");
        if (!stage.renameTo(to)) throw new IOException("cannot rename " + stage + " to " + to);
    }

    /** Copies a tree, counting files and bytes; no attributes (FUSE /sdcard has no xattrs) */
    private static void copyTree(File from, File to, long[] n) throws IOException {
        if (Files.isSymbolicLink(from.toPath())) return;
        if (from.isDirectory()) {
            if (!to.isDirectory() && !to.mkdirs()) throw new IOException("cannot create " + to);
            File[] l = from.listFiles();
            if (l != null) for (File f : l) copyTree(f, new File(to, f.getName()), n);
        } else {
            Files.copy(from.toPath(), to.toPath());
            n[0]++; n[1] += from.length();
        }
    }

    private static void count(File d, long[] n) {
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) { if (f.isDirectory()) count(f, n); else { n[0]++; n[1] += f.length(); } }
    }

    /** Removes a tree of empty folders; false when a file is anywhere in it (then nothing more is removed) */
    private static boolean deleteEmpty(File d) {
        if (!d.isDirectory()) return false;
        File[] l = d.listFiles();
        if (l != null) for (File f : l) if (!deleteEmpty(f)) return false;
        return d.delete();
    }

    private static AlertDialog.Builder summary(Activity a, String to, Result r) {
        StringBuilder s = new StringBuilder();
        if (r.stop != null) s.append(r.stop);
        else {
            String where = to != null ? to : "the app's storage";
            s.append("Each game's save is now in ").append(where).append(to != null ? ", in a folder named after the game, its title ID in brackets at the end (rename the name part if you like: the app finds it by the ID)." : ".");
            if (!r.copied.isEmpty()) s.append("\n\nCopied: ").append(String.join(", ", r.copied)).append(". The old copies stay where they were: nothing was deleted.");
            if (!r.kept.isEmpty()) s.append("\n\nThese already had a save in the new place, which they play from now on (the other one stays where it was): ")
                    .append(String.join(", ", r.kept)).append('.');
            s.append("\n\nA game with its own save folder (its Folders) keeps that one.");
        }
        return new PadFocus.Builder(a).setTitle(r.stop != null ? "Save folder not changed" : "Save folder set").setMessage(s);
    }
}

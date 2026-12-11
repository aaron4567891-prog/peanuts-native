// SPDX-FileCopyrightText: Copyright 2026 tapionallanaire
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.peanuts.sync;

import android.app.Activity;
import android.content.Context;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Peanuts' Save sync (peanuts-docs/development/SAVE-SYNC.md): its Switch saves as one more client of the "calamansi-saves" folder that Calamansi and Duet Plus share
 * through the PC. The hooks: Home's Play and a frontend's start ({@link #beforeLaunch}), the game's Stop ({@link #gameEnded}, in the game's process), Home's
 * resume ({@link #home}), Settings › Library › Save sync ({@link #settings}). The units and the save lock are SaveUnits'; upstream's game list, save folders
 * and backups folders are read through reflection, as dev.peanuts does elsewhere.
 */
public final class PeanutsSaveSync {
    static final String SWITCH = "switch";
    private static final String P = "dev.nxnative.android.";
    private static volatile SaveSync instance;

    private PeanutsSaveSync() {}

    static SaveSync get(Context context) {
        if (instance == null) synchronized (PeanutsSaveSync.class) {
            if (instance == null) {
                Context c = context.getApplicationContext();
                int[] ports = SaveUnits.ports(c.getPackageName());
                instance = new SaveSync(c, String.valueOf(c.getApplicationInfo().loadLabel(c.getPackageManager())), ports[0], ports[1],
                        List.of(new SaveSync.SyncConsole(SWITCH, "Switch", 1,
                                remote -> SaveUnits.units(saves(library(c)), remote),
                                unit -> { Game g = find(library(c), unit); return g == null ? null : g.name; },
                                new SaveUnits.Locks(unit -> { Game g = find(library(c), unit); return g == null ? null : g.backups; }))),
                        () -> null,   // each save is held under its own lock instead (SaveUnits.Locks): the other games' saves sync while one plays
                        Job.class);
            }
        }
        return instance;
    }

    /** Syncs the Switch saves, asks about conflicts, then starts the game (always, like Steam) */
    public static void beforeLaunch(Activity a, Runnable launch) {
        try { get(a).beforeLaunch(a, SWITCH, launch); }
        catch (RuntimeException e) { Log.w("SaveSync", "before launch", e); launch.run(); }
    }

    /** The game's process is about to end (Stop): its save goes to the PC once the process has let go of the save's lock (a job, retried) */
    public static void gameEnded(Context c) {
        if (dev.nxnative.android.BuildConfig.NX_EMBEDDED) return;
        try { get(c).afterExit(SWITCH); } catch (RuntimeException e) { Log.w("SaveSync", "after exit", e); }
    }

    /** Home is in front: a background sync now and then, the periodic job, and conflicts found in the background asked about */
    public static void home(Activity a) {
        try { get(a).syncAllInBackground(a); } catch (RuntimeException e) { Log.w("SaveSync", "home", e); }
    }

    /** Settings › Library › Save sync */
    public static void settings(Activity a) { get(a).showSettings(a); }

    /** The row's line */
    public static String summary(Context c) {
        try { return get(c).summary(); } catch (RuntimeException e) { return "Not available: " + e.getMessage(); }
    }

    /** Uploads after a game and the periodic sync (declared in the manifest) */
    public static final class Job extends SaveSync.SaveSyncJob {
        @Override SaveSync saveSync(Context context) { return get(context); }
    }

    // ---- upstream's game list (dev.nxnative.android.Game, Folders, SaveUi: package-private) ----

    static final class Game {
        final String titleId, name;
        final File save, backups;
        Game(String titleId, String name, File save, File backups) { this.titleId = titleId; this.name = name; this.save = save; this.backups = backups; }
    }

    /** Each game of the library once (the first entry of a title ID): its save folder (Folders.save; null when its picked folder is gone) and backups folder (SaveUi.target) */
    static List<Game> library(Context c) {
        List<Game> out = new ArrayList<>();
        try {
            Class<?> game = Class.forName(P + "Game"), folders = Class.forName(P + "Folders"), saveUi = Class.forName(P + "SaveUi");
            Method load = method(game, "load", Context.class), save = method(folders, "save", Context.class, game),
                    gone = method(folders, "goneSave", Context.class, game), target = method(saveUi, "target", Context.class, game);
            Field id = field(game, "titleId"), name = field(game, "name");
            for (Object g : (List<?>) load.invoke(null, c)) {
                String t = String.valueOf(id.get(g)).toUpperCase(Locale.ROOT);
                if (find(out, t) != null) continue;
                File s = gone.invoke(null, c, g) != null ? null : (File) save.invoke(null, c, g);
                out.add(new Game(t, String.valueOf(name.get(g)), s, (File) target.invoke(null, c, g)));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("SaveSync", "game list unreadable: " + e);
        }
        return out;
    }

    private static Map<String, File> saves(List<Game> games) {
        Map<String, File> m = new LinkedHashMap<>();
        for (Game g : games) m.put(g.titleId, g.save);
        return m;
    }

    private static Game find(List<Game> games, String titleId) {
        for (Game g : games) if (g.titleId.equals(titleId)) return g;
        return null;
    }

    private static Method method(Class<?> k, String n, Class<?>... types) throws NoSuchMethodException { Method m = k.getDeclaredMethod(n, types); m.setAccessible(true); return m; }
    private static Field field(Class<?> k, String n) throws NoSuchFieldException { Field f = k.getDeclaredField(n); f.setAccessible(true); return f; }
}

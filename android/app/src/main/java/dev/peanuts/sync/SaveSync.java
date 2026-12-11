// SPDX-FileCopyrightText: Copyright 2026 tapionallanaire
// SPDX-License-Identifier: GPL-3.0-or-later
// Save sync through Syncthing. The app runs its own Syncthing (libsyncthing.so, the binary from Syncthing-Fork,
// github.com/researchxxl/syncthing-android) so it can read its own private save folders. Each console's saves are
// copied into one synced folder, "calamansi-saves", laid out <console>/<unit> the same on every device; a hub (the
// user's PC) accepts the device and the folder once. An app that syncs only some consoles (Duet Plus, Peanuts: Switch)
// ignores the other console folders. Before a game starts and after it ends the console's saves are reconciled three
// ways (this device, the synced copy, the hash at the last sync, kept in SQLite).
// A Java port of SaveSync.kt (Calamansi org.calamansi.sync, Duet Plus org.yuzu.yuzu_emu.duo.sync, kept identical there): the same REST calls, folder,
// ignores, job ids, SQLite table and texts. Peanuts has no Kotlin, AndroidX or Material (peanuts-docs/development/SAVE-SYNC.md), so its dialogs are the platform's
// AlertDialog and its snackbars are toasts. Two Peanuts changes: Syncthing runs from inside the APK through the system linker when the APK's
// libraries are not extracted (command()), and a unit whose save is in use is left for the next sync (SaveMerge.UnitGuard); an upload then retries.

package dev.peanuts.sync;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.util.Log;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.zip.ZipFile;

final class SaveSync {
    /**
     * One console's saves. In the synced folder they are units depth levels below &lt;id&gt;/; units maps each unit this
     * device can hold (its own, plus the synced ones it has a place for) to its file or folder here.
     */
    static final class SyncConsole {
        final String id, label;
        final int depth;
        final Function<List<String>, Map<String, File>> units;
        /** The game's name for a unit, when this app knows it (shown in the conflict dialog). */
        final Function<String, String> name;
        /** Peanuts: the save lock and backup around each unit (SaveMerge.UnitGuard) */
        final SaveMerge.UnitGuard guard;

        SyncConsole(String id, String label, int depth, Function<List<String>, Map<String, File>> units, Function<String, String> name, SaveMerge.UnitGuard guard) {
            this.id = id; this.label = label; this.depth = depth; this.units = units; this.name = name; this.guard = guard;
        }
    }

    static final class Conflict {
        final SyncConsole console;
        final String unit;
        final File local, remote;
        Conflict(SyncConsole console, String unit, File local, File remote) { this.console = console; this.unit = unit; this.local = local; this.remote = remote; }
    }

    private static final String TAG = "SaveSync";
    static final String FOLDER = "calamansi-saves";
    private static final int EXIT_JOB_ID = 0x5a5e0000, PERIODIC_JOB_ID = 0x5a5effff;
    /** The "console" extra of the periodic job: every console. */
    static final String EVERY = "*";
    private static final String HUB_GUIDE = "https://github.com/tapionallanaire/save-sync-hub";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private final Context context;
    private final String appName;
    private final int guiPort, listenPort;
    final List<SyncConsole> consoles;
    /** The console whose game is running now, if any; its saves are never touched mid-game. */
    private final Supplier<String> playing;
    /** This app's SaveSyncJob subclass (declared in its manifest), which uploads a game's saves when it ends. */
    private final Class<? extends SaveSyncJob> exitJob;
    private final SharedPreferences prefs;
    private final File home, synced, backups, binary;
    private final Db db;
    private final String apiKey;
    private Boolean inApk;

    SaveSync(Context context, String appName, int guiPort, int listenPort, List<SyncConsole> consoles, Supplier<String> playing, Class<? extends SaveSyncJob> exitJob) {
        this.context = context;
        this.appName = appName;
        this.guiPort = guiPort;
        this.listenPort = listenPort;
        this.consoles = consoles;
        this.playing = playing;
        this.exitJob = exitJob;
        prefs = context.getSharedPreferences("save_sync", Context.MODE_PRIVATE);
        home = new File(context.getFilesDir(), "syncthing");
        synced = new File(context.getFilesDir(), "save-sync");
        backups = new File(context.getFilesDir(), "save-sync-backups");
        binary = new File(context.getApplicationInfo().nativeLibraryDir, "libsyncthing.so");
        db = new Db(context);
        String k = prefs.getString("api_key", null);
        if (k == null) { k = UUID.randomUUID().toString(); prefs.edit().putString("api_key", k).apply(); }
        apiKey = k;
    }

    private static final String IN_APK = "lib/arm64-v8a/libsyncthing.so";

    /** Peanuts: the binary is extracted (extractNativeLibs), or stored in the APK, where the linker runs it from (command()) */
    synchronized boolean available() {
        if (binary.exists()) return true;
        if (inApk == null) {
            try (ZipFile z = new ZipFile(context.getApplicationInfo().sourceDir)) { inApk = z.getEntry(IN_APK) != null; }
            catch (IOException e) { inApk = false; }
        }
        return inApk;
    }

    /**
     * Peanuts: how Syncthing is started. The APK keeps its libraries stored and page-aligned, not extracted (extractNativeLibs="false"), and an app may not run
     * a file it can write; the system linker runs a program straight from "&lt;apk&gt;!/lib/..." as it loads such libraries (Android 10+)
     */
    private List<String> command() {
        if (binary.exists()) return new ArrayList<>(List.of(binary.getPath()));
        return new ArrayList<>(List.of("/system/bin/linker64", context.getApplicationInfo().sourceDir + "!/" + IN_APK));
    }

    /** Device ID of the hub (the PC), once the user has picked it. */
    String hub() { return prefs.getString("hub", null); }
    String hubName() { String n = prefs.getString("hub_name", null); return n == null || n.isEmpty() ? "your PC" : n; }
    String deviceName() { return appName + " (" + Build.MODEL + ")"; }

    // ---- Syncthing process and REST API ----

    private String api(String method, String path, Object body, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + guiPort + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("X-API-Key", apiKey);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        }
        try {
            int code = c.getResponseCode();
            if (code < 200 || code > 299) throw new IOException(method + " " + path + ": HTTP " + code);
            try (InputStream in = c.getInputStream()) { return new String(dev.nxnative.android.Streams.readAll(in), StandardCharsets.UTF_8); }
        } finally {
            c.disconnect();
        }
    }

    private String api(String method, String path) throws IOException { return api(method, path, null, 5000); }

    private JSONObject json(String path) throws IOException, JSONException { return new JSONObject(api("GET", path)); }

    private boolean running() {
        try { api("GET", "/rest/system/ping", null, 1000); return true; } catch (IOException e) { return false; }
    }

    /** Starts Syncthing if it isn't running and waits for its API. Blocking; call off the main thread. */
    synchronized boolean start() {
        if (running()) return true;
        if (!available()) return false;
        home.mkdirs();
        List<String> cmd = command();
        cmd.addAll(List.of("serve", "--no-browser", "--no-restart", "--gui-address=127.0.0.1:" + guiPort, "--gui-apikey=" + apiKey));
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("HOME", home.getPath());
        pb.environment().put("STHOMEDIR", home.getPath());
        pb.environment().put("STNOUPGRADE", "1");
        // Peanuts: started through linker64, Syncthing's monitor re-runs its own executable (the linker) without the program path, and the child stops at once
        // ("error: expected absolute path: \"serve\""); STMONITORED says this process is the monitored one, so it serves itself
        if (cmd.get(0).endsWith("linker64")) pb.environment().put("STMONITORED", "1");
        pb.environment().put("SQLITE_TMPDIR", context.getCacheDir().getPath());
        pb.redirectErrorStream(true);
        pb.redirectOutput(new File(home, "syncthing.log"));
        try { pb.start(); } catch (IOException e) { Log.w(TAG, "Syncthing did not start", e); return false; }
        for (int i = 0; i < 60; i++) {
            if (running()) {
                try { configureOnce(); } catch (IOException | JSONException e) { Log.w(TAG, "configure", e); }
                return true;
            }
            sleep(500);
        }
        Log.w(TAG, "Syncthing did not start, see " + home.getPath() + "/syncthing.log");
        return false;
    }

    private interface Edit { void apply(JSONObject o) throws JSONException; }

    /** GET, change, PUT: HttpURLConnection can't send PATCH on every Android version. */
    private void change(String path, Edit edit) throws IOException, JSONException {
        JSONObject o = json(path);
        edit.apply(o);
        api("PUT", path, o, 5000);
    }

    private void configureOnce() throws IOException, JSONException {
        if (prefs.getBoolean("configured", false)) return;
        change("/rest/config/options", o -> {
            // Own ports, so Calamansi, Duet Plus and Peanuts can all run Syncthing on one device.
            o.put("listenAddresses", new JSONArray(List.of("tcp://:" + listenPort, "quic://:" + listenPort, "dynamic+https://relays.syncthing.net/endpoint")));
            o.put("urAccepted", -1);
        });
        try { api("DELETE", "/rest/config/folders/default"); } catch (IOException e) { /* none */ }
        change("/rest/config/devices/" + myId(), o -> o.put("name", deviceName()));
        prefs.edit().putBoolean("configured", true).apply();
    }

    String myId() throws IOException, JSONException { return json("/rest/system/status").getString("myID"); }

    /** Devices on the local network, and devices that already asked to connect (the PC adding this one first). */
    List<String[]> nearby() throws IOException, JSONException {
        String me = myId();
        Map<String, String> found = new LinkedHashMap<>();
        JSONObject pending = json("/rest/cluster/pending/devices");
        for (Iterator<String> i = pending.keys(); i.hasNext(); ) {
            String id = i.next();
            String n = pending.getJSONObject(id).optString("name");
            found.put(id, n.isEmpty() ? id.substring(0, Math.min(7, id.length())) : n);
        }
        JSONObject seen = json("/rest/system/discovery");
        Set<String> own = ownAddresses();
        for (Iterator<String> i = seen.keys(); i.hasNext(); ) {
            String id = i.next();
            JSONArray addresses = seen.getJSONObject(id).optJSONArray("addresses");
            List<String> hosts = new ArrayList<>();
            for (int k = 0; addresses != null && k < addresses.length(); k++) {
                String a = addresses.getString(k);
                a = a.substring(a.indexOf("://") + 3);
                int colon = a.lastIndexOf(':');
                if (colon >= 0) a = a.substring(0, colon);
                if (a.startsWith("[")) a = a.substring(1);
                if (a.endsWith("]")) a = a.substring(0, a.length() - 1);
                int pct = a.indexOf('%');
                hosts.add(pct >= 0 ? a.substring(0, pct) : a);
            }
            // The other save-sync apps on this same handheld (Calamansi, Duet Plus next to Peanuts) are not a PC.
            boolean local = false;
            for (String h : hosts) if (own.contains(h)) local = true;
            if (local) continue;
            // The LAN IPv4 address is the one people recognise; link-local IPv6 ones are noise.
            String host = hosts.isEmpty() ? "" : hosts.get(0);
            for (String h : hosts) if (h.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) { host = h; break; }
            found.putIfAbsent(id, "Syncthing at " + host);
        }
        found.remove(me);
        List<String[]> out = new ArrayList<>();
        for (Map.Entry<String, String> e : found.entrySet()) out.add(new String[] {e.getKey(), e.getValue()});
        return out;
    }

    private static Set<String> ownAddresses() {
        Set<String> out = new HashSet<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    String h = a.getHostAddress();
                    if (h != null) out.add(h.contains("%") ? h.substring(0, h.indexOf('%')) : h);
                }
        } catch (Exception e) { /* none known */ }
        return out;
    }

    /** The PC's own device name, once it has connected (Syncthing fills in a blank name from the PC's hello). */
    void refreshHubName() {
        String id = hub();
        if (id == null) return;
        try {
            String n = json("/rest/config/devices/" + id).optString("name");
            if (!n.isEmpty()) prefs.edit().putString("hub_name", n).apply();
        } catch (IOException | JSONException e) { /* not yet */ }
    }

    /** Adds the hub and offers it the saves folder; the user accepts both on the PC. */
    void connect(String id, String name) throws IOException, JSONException {
        api("PUT", "/rest/config/devices/" + id,
                new JSONObject().put("deviceID", id).put("name", name).put("addresses", new JSONArray(List.of("dynamic"))), 5000);
        new File(synced, ".stfolder").mkdirs();
        api("PUT", "/rest/config/folders/" + FOLDER,
                new JSONObject().put("id", FOLDER).put("label", "Calamansi saves").put("path", synced.getPath())
                        .put("type", "sendreceive").put("fsWatcherEnabled", true)
                        .put("devices", new JSONArray().put(new JSONObject().put("deviceID", id))), 5000);
        // Only this app's consoles: Peanuts never downloads (or uploads) another console's saves.
        JSONArray ignore = new JSONArray();
        for (SyncConsole c : consoles) ignore.put("!/" + c.id);
        ignore.put("*");
        api("POST", "/rest/db/ignores?folder=" + FOLDER, new JSONObject().put("ignore", ignore), 5000);
        prefs.edit().putString("hub", id).putString("hub_name", name).apply();
    }

    void disconnect() {
        String id = hub();
        if (id == null) return;
        context.getSystemService(JobScheduler.class).cancel(PERIODIC_JOB_ID);
        try {
            api("DELETE", "/rest/config/folders/" + FOLDER);
            api("DELETE", "/rest/config/devices/" + id);
        } catch (IOException e) { /* Syncthing not running: the next connect replaces both */ }
        prefs.edit().remove("hub").remove("hub_name").apply();
    }

    boolean hubOnline() {
        String id = hub();
        if (id == null) return false;
        try {
            JSONObject c = json("/rest/system/connections").getJSONObject("connections").optJSONObject(id);
            return c != null && c.optBoolean("connected");
        } catch (IOException | JSONException e) { return false; }
    }

    /** Whether the hub has added the saves folder. */
    boolean folderAccepted() {
        try { return "valid".equals(json("/rest/db/completion?folder=" + FOLDER + "&device=" + hub()).optString("remoteState")); }
        catch (IOException | JSONException e) { return false; }
    }

    /**
     * Rescans the synced folder and waits until it is connected to the hub and has nothing left to
     * download. False when the hub stays unreachable: the caller then leaves the synced folder alone.
     */
    boolean waitInSync(long timeoutMs, Supplier<Boolean> skip) {
        rescan();
        long begin = System.currentTimeMillis(), end = begin + timeoutMs;
        int quiet = 0;
        while (System.currentTimeMillis() < end && !skip.get()) {
            boolean online = hubOnline();
            // An unreachable PC shouldn't hold a game back: Syncthing reconnects within a second or two when it's up.
            if (!online && System.currentTimeMillis() - begin > 3000) return false;
            boolean idle = false;
            if (online) {
                try {
                    JSONObject s = json("/rest/db/status?folder=" + FOLDER);
                    idle = "idle".equals(s.optString("state")) && s.optLong("needTotalItems") == 0L;
                } catch (IOException | JSONException e) { /* not idle */ }
            }
            // ponytail: two quiet polls stand in for "the hub's latest index has arrived"; Syncthing has no
            // direct signal for that. Watch /rest/events RemoteIndexUpdated if this proves too eager.
            quiet = idle ? quiet + 1 : 0;
            if (quiet >= 2) return true;
            sleep(700);
        }
        return false;
    }

    // ---- reconciliation ----

    /** Units left alone at the last sync because their save was in use (Peanuts): an upload is not done until they have gone */
    private volatile boolean lastBusy;

    /** Reconciles console's saves. Returns the units both sides changed; those are left for the user. */
    List<Conflict> reconcile(SyncConsole console) {
        if (console.id.equals(playing.get())) return new ArrayList<>();
        File remoteRoot = new File(synced, console.id);
        Map<String, File> units = console.units.apply(SaveMerge.listUnits(remoteRoot, console.depth));
        SaveMerge.Result r = SaveMerge.reconcileUnits(units, remoteRoot, new File(backups, console.id), db.of(console.id), s -> Log.i(TAG, console.id + " " + s), console.guard);
        if (!r.busy.isEmpty()) lastBusy = true;
        if (r.pushed) rescan();
        List<Conflict> out = new ArrayList<>();
        for (String u : r.conflicts) out.add(new Conflict(console, u, units.get(u), new File(remoteRoot, u)));
        return out;
    }

    synchronized void resolve(Conflict c, boolean keepLocal) throws Exception {
        SaveMerge.resolveConflict(c.unit, c.local, c.remote, new File(backups, c.console.id), keepLocal, db.of(c.console.id), c.console.guard);
        forget(c);
        if (keepLocal) rescan();
    }

    private void rescan() { try { api("POST", "/rest/db/scan?folder=" + FOLDER); } catch (IOException e) { /* next time */ } }

    /**
     * Start, wait for the hub, reconcile. Null when the hub couldn't be reached (or skip said so). Blocking; one sync
     * at a time, so the exit job never reconciles alongside a launch or background sync.
     */
    synchronized List<Conflict> sync(List<SyncConsole> which, long timeoutMs, Supplier<Boolean> skip) {
        lastBusy = false;
        if (hub() == null || !start() || !waitInSync(timeoutMs, skip) || skip.get()) return null;
        List<Conflict> out = new ArrayList<>();
        for (SyncConsole c : which) out.addAll(reconcile(c));
        remember(out);
        return out;
    }

    private List<Conflict> sync(List<SyncConsole> which, long timeoutMs) { return sync(which, timeoutMs, () -> false); }

    // ---- UI: dialogs only for decisions and waits the user sits through; toasts for feedback ----

    /** Syncs consoleId's saves, asks about conflicts, then runs launch. Always launches, like Steam. */
    void beforeLaunch(Activity activity, String consoleId, Runnable launch) {
        SyncConsole console = null;
        for (SyncConsole c : consoles) if (c.id.equals(consoleId)) console = c;
        if (hub() == null || console == null || !available()) { launch.run(); return; }
        SyncConsole con = console;
        // "Play now" only stops the wait for the PC; a copy already under way finishes before the game starts.
        AtomicBoolean skipped = new AtomicBoolean(), finished = new AtomicBoolean();
        AlertDialog dialog = progress(activity, "Syncing saves", "Checking " + hubName() + " for newer " + con.label + " saves…")
                .setNegativeButton("Play now", (d, w) -> skipped.set(true)).create();
        // A quick sync (PC up, nothing new: about 0.8 s on the Thor) launches without a dialog flashing past.
        main.postDelayed(() -> { if (!finished.get() && !activity.isFinishing()) dialog.show(); }, 1500);
        worker.execute(() -> {
            long began = System.currentTimeMillis();
            List<Conflict> conflicts = null;
            try { conflicts = sync(List.of(con), 10_000, skipped::get); } catch (RuntimeException e) { Log.w(TAG, "sync before launch", e); }
            List<Conflict> found = conflicts;
            Log.i(TAG, "before launch " + con.id + ": " + (found != null ? found.size() + " conflicts" : "hub unreachable") + ", "
                    + (System.currentTimeMillis() - began) + " ms" + (skipped.get() ? ", skipped" : ""));
            main.post(() -> {
                finished.set(true);
                if (dialog.isShowing()) dialog.dismiss();
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (skipped.get()) { launch.run(); return; }
                if (found == null) {
                    // ponytail: a toast, not a snackbar: the game's window covers this one at once.
                    dev.peanuts.ui.Toasts.makeText(activity, "Couldn't reach " + hubName() + ". Playing with this device's saves.", Toast.LENGTH_LONG).show();
                }
                askConflicts(activity, found == null ? new ArrayList<>() : found, launch);
            });
        });
    }

    /**
     * Uploads the saves a session just wrote, like Steam on exit, through a JobScheduler job: it keeps network access
     * with the app in the background, survives the app's process going away, and retries until the PC has them.
     * Conflicts are asked about when an app screen is next in front.
     */
    void afterExit(String consoleId) {
        int index = -1;
        for (int i = 0; i < consoles.size(); i++) if (consoles.get(i).id.equals(consoleId)) index = i;
        if (index < 0 || hub() == null || !available()) return;
        if (exitJob == null) { worker.execute(() -> upload(consoleId)); return; }
        PersistableBundle extras = new PersistableBundle();
        extras.putString("console", consoleId);
        JobInfo.Builder b = new JobInfo.Builder(EXIT_JOB_ID + index, new ComponentName(context, exitJob))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .setExtras(extras);
        if (Build.VERSION.SDK_INT >= 31) b.setExpedited(true);
        context.getSystemService(JobScheduler.class).schedule(b.build());
    }

    /**
     * One upload of consoleId (EVERY for all consoles): true once the PC holds everything this device has.
     * Blocking. Peanuts: false while a save was in use (the game's process still holds its lock), so the job retries.
     */
    boolean upload(String consoleId) {
        List<SyncConsole> which = new ArrayList<>();
        for (SyncConsole c : consoles) if (consoleId.equals(EVERY) || c.id.equals(consoleId)) which.add(c);
        if (which.isEmpty() || hub() == null || !available()) return true;
        if (sync(which, 15_000) == null || lastBusy) return false;
        return waitUploaded(120_000);
    }

    /**
     * Every console every 15 minutes (Android's shortest period) while there is a network, so saves also follow the
     * user between games, not only at launch and exit. Scheduled once a hub is set; idempotent.
     */
    void schedulePeriodic() {
        if (exitJob == null || hub() == null || !available()) return;
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(PERIODIC_JOB_ID) != null) return;
        PersistableBundle extras = new PersistableBundle();
        extras.putString("console", EVERY);
        scheduler.schedule(new JobInfo.Builder(PERIODIC_JOB_ID, new ComponentName(context, exitJob))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60_000L)
                .setExtras(extras)
                .build());
    }

    /** Waits until the hub reports it has all of this device's files in the saves folder. */
    private boolean waitUploaded(long timeoutMs) {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            try {
                JSONObject c = json("/rest/db/completion?folder=" + FOLDER + "&device=" + hub());
                if (c.optDouble("completion") >= 100.0 && c.optLong("needItems") == 0L) return true;
            } catch (IOException | JSONException e) { /* again */ }
            sleep(1000);
        }
        return false;
    }

    private long lastAll;

    /**
     * Every console, at most every few minutes (Home's resume). Mismatched saves found by this or an earlier background
     * sync (after a game, say) are put to the user on activity straight away, like Steam's cloud conflict prompt.
     */
    void syncAllInBackground(Activity activity) {
        if (hub() == null || !available()) return;
        schedulePeriodic();
        long now = System.currentTimeMillis();
        if (now - lastAll >= 5 * 60_000) {
            lastAll = now;
            worker.execute(() -> { try { sync(consoles, 10_000); } catch (RuntimeException e) { Log.w(TAG, "sync all", e); } });
        }
        // Queued behind that sync, so it asks about what it found too.
        if (activity != null) worker.execute(() -> main.post(() -> askPending(activity)));
    }

    private void askPending(Activity activity) {
        if (asking || activity.isFinishing() || activity.isDestroyed()) return;
        List<Conflict> conflicts;
        synchronized (pending) { conflicts = new ArrayList<>(pending.values()); }
        if (conflicts.isEmpty()) return;
        asking = true;
        askConflicts(activity, conflicts, () -> asking = false);
    }

    private static List<File> files(File f) {
        List<File> out = new ArrayList<>();
        if (f.isFile()) { if (!SaveMerge.isSyncthingFile(f.getName())) out.add(f); return out; }
        File[] l = f.listFiles();
        if (l != null) for (File c : l) out.addAll(files(c));
        return out;
    }

    private static long newest(File f) { long n = 0; for (File x : files(f)) n = Math.max(n, x.lastModified()); return n; }

    private static String size(File f) {
        long s = 0;
        for (File x : files(f)) s += x.length();
        return s < 1024 * 1024 ? (s + 1023) / 1024 + " KB" : String.format(Locale.US, "%.1f MB", s / 1048576.0);
    }

    private void askConflicts(Activity activity, List<Conflict> conflicts, Runnable then) {
        if (conflicts.isEmpty()) { then.run(); return; }
        Conflict c = conflicts.get(0);
        Runnable next = () -> askConflicts(activity, conflicts.subList(1, conflicts.size()), then);
        DateFormat fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        long here = newest(c.local), there = newest(c.remote);
        String game = c.console.name.apply(c.unit);
        if (game == null) game = c.console.label + " " + c.unit;
        String left = conflicts.size() > 1 ? " (" + conflicts.size() + " to choose)" : "";
        new dev.peanuts.ui.Sheet(activity)
                .setTitle("Which save do you want to keep?" + left)
                .setMessage(game + " changed on this device and on " + hubName() + " since they last matched.\n\n"
                        + side("This device", here, c.local, here > there, fmt) + "\n\n"
                        + side("Synced save", there, c.remote, there > here, fmt) + "\n\n"
                        + "The save you replace is kept as a backup.")
                .setCancelable(false)
                .setPositiveButton("Use synced save", (d, w) -> resolveThen(activity, c, false, next))
                .setNegativeButton("Use this device's", (d, w) -> resolveThen(activity, c, true, next))
                .setNeutralButton("Decide later", (d, w) -> { forget(c); next.run(); })
                .show();
    }

    private static String side(String name, long at, File f, boolean newer, DateFormat fmt) {
        return name + (newer ? " (newer)" : "") + "\n" + (at > 0 ? fmt.format(new Date(at)) : "Date unknown") + ", " + size(f);
    }

    private void resolveThen(Activity activity, Conflict c, boolean keepLocal, Runnable then) {
        worker.execute(() -> {
            String error = null;
            try { resolve(c, keepLocal); } catch (Exception e) { error = String.valueOf(e.getMessage()); }
            String fe = error;
            main.post(() -> {
                if (fe != null) note(activity, "Couldn't copy the save: " + fe);
                then.run();
            });
        });
    }

    /** The settings entry: connect to the hub, or show sync state and its one next action. */
    void showSettings(Activity activity) {
        if (!available()) {
            new dev.peanuts.ui.Sheet(activity).setTitle("Save sync")
                    .setMessage("Save sync isn't included in this build (no Syncthing for this CPU).")
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        if (hub() == null) askConnect(activity); else showStatus(activity);
    }

    private void askConnect(Activity activity) {
        new dev.peanuts.ui.Sheet(activity)
                .setTitle("Connect to Syncthing?")
                .setMessage("Your saves sync with Syncthing on your PC over Wi-Fi, before and after every game. "
                        + appName + " finds the PC; you approve this device there once.")
                .setPositiveButton("Connect", (d, w) -> {
                    if (Build.VERSION.SDK_INT >= 37) activity.requestPermissions(new String[] {"android.permission.ACCESS_LOCAL_NETWORK"}, 0);
                    scan(activity);
                })
                .setNeutralButton("Set up your PC", (d, w) -> openHubGuide(activity))
                .setNegativeButton("Not now", null)
                .show();
    }

    /** The PC side: a script that installs Syncthing as the hub and starts it at sign-in. */
    private void openHubGuide(Activity activity) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(HUB_GUIDE))); }
        catch (RuntimeException e) { note(activity, "Open " + HUB_GUIDE + " on your PC to set it up."); }
    }

    private void scan(Activity activity) {
        AlertDialog dialog = progress(activity, "Looking for your PC", "Searching your Wi-Fi network…")
                .setNegativeButton(android.R.string.cancel, null).show();
        worker.execute(() -> {
            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            // Syncthing finds the PC from its local-discovery broadcasts, which Android drops without this lock.
            WifiManager.MulticastLock lock = wifi.createMulticastLock("save-sync");
            lock.acquire();
            String me = null;
            List<String[]> found = new ArrayList<>();
            try {
                if (start()) {
                    me = myId();
                    for (int second = 0; second < 15; second++) {
                        if (!dialog.isShowing()) return;
                        try { found = nearby(); } catch (IOException | JSONException e) { /* keep the last list */ }
                        // A moment more after the first hit, in case there are two PCs.
                        if (!found.isEmpty() && second >= 2) break;
                        sleep(1000);
                    }
                }
            } catch (IOException | JSONException e) {
                me = null;
            } finally {
                lock.release();
            }
            String fme = me;
            List<String[]> ffound = found;
            main.post(() -> {
                if (!dialog.isShowing()) return;
                dialog.dismiss();
                if (fme == null) {
                    new dev.peanuts.ui.Sheet(activity).setTitle("Save sync couldn't start")
                            .setMessage("Syncthing didn't start on this device. Try again, or restart " + appName + ".")
                            .setPositiveButton("Try again", (d, w) -> scan(activity))
                            .setNegativeButton(android.R.string.cancel, null).show();
                    return;
                }
                pick(activity, fme, ffound);
            });
        });
    }

    private void pick(Activity activity, String me, List<String[]> found) {
        AlertDialog.Builder b = new dev.peanuts.ui.Sheet(activity);
        if (found.isEmpty()) {
            b.setTitle("No PC found")
                    .setMessage("Check that Syncthing is running on your PC and that both are on the same Wi-Fi. Or add this "
                            + "device on the PC (Add Remote Device) with its ID:\n\n" + me)
                    .setPositiveButton("Search again", (d, w) -> scan(activity))
                    .setNeutralButton("Set up your PC", (d, w) -> openHubGuide(activity));
        } else if (found.size() == 1) {
            b.setTitle("Connect to this PC?")
                    .setMessage(found.get(0)[1] + "\n\nYou'll approve " + deviceName() + " on the PC next.")
                    .setPositiveButton("Connect", (d, w) -> choose(activity, found.get(0)))
                    .setNeutralButton("Search again", (d, w) -> scan(activity));
        } else {
            String[] names = new String[found.size()];
            for (int i = 0; i < names.length; i++) names[i] = found.get(i)[1];
            b.setTitle("Choose your PC")
                    .setItems(names, (d, i) -> choose(activity, found.get(i)))
                    .setNeutralButton("Search again", (d, w) -> scan(activity));
        }
        b.setNegativeButton(android.R.string.cancel, null).show();
    }

    private void choose(Activity activity, String[] device) {
        String id = device[0], label = device[1];
        worker.execute(() -> {
            String error = null;
            // A pending device carries the PC's name; otherwise leave it blank for the PC's hello to fill in.
            try { connect(id, label.startsWith("Syncthing at ") ? "" : label); } catch (IOException | JSONException e) { error = e.getMessage(); }
            String fe = error;
            main.post(() -> { if (fe != null) note(activity, "Couldn't add the PC: " + fe); else waitAccept(activity); });
        });
    }

    private void waitAccept(Activity activity) {
        String ask = "On your PC, open Syncthing (http://127.0.0.1:8384) and click Add device for \"" + deviceName() + "\".";
        AlertDialog dialog = progress(activity, "Approve on your PC", ask).setNegativeButton("Later", null).show();
        worker.execute(() -> {
            for (int i = 0; i < 300; i++) {
                if (!dialog.isShowing()) return;
                boolean online = hubOnline();
                if (online) refreshHubName();
                if (online && folderAccepted()) {
                    main.post(() -> { dev.peanuts.ui.Sheet.title(dialog, "Connected to " + hubName()); dev.peanuts.ui.Sheet.message(dialog, "Comparing saves…"); });
                    List<Conflict> conflicts = null;
                    try { conflicts = sync(consoles, 20_000); } catch (RuntimeException e) { /* shown as none */ }
                    List<Conflict> fc = conflicts == null ? new ArrayList<>() : conflicts;
                    main.post(() -> {
                        dialog.dismiss();
                        note(activity, "Connected to " + hubName() + ". Saves sync before and after every game.");
                        askConflicts(activity, fc, () -> {});
                    });
                    return;
                }
                // Peanuts: "online" is not approval: the PC's Syncthing completes the TLS hello with a device it does not know, then closes the connection, so a
                // poll can see it connected before anyone accepted it (the Odin 2 showed "Approved" while the PC had no such device). Only the shared folder
                // (folderAccepted, above) shows the PC took it
                main.post(() -> dev.peanuts.ui.Sheet.message(dialog, online ? "Reached your PC. If it asks to add \"" + deviceName() + "\" or the \"Calamansi saves\" folder, click Add." : ask));
                sleep(2000);
            }
        });
    }

    private void showStatus(Activity activity) {
        AlertDialog dialog = new dev.peanuts.ui.Sheet(activity).setTitle("Save sync")
                .setMessage("Checking " + hubName() + "…")
                .setPositiveButton("Sync now", null)
                .setNeutralButton("Disconnect", (d, w) -> new dev.peanuts.ui.Sheet(activity).setTitle("Stop syncing with " + hubName() + "?")
                        .setMessage("Saves stay on this device and on the PC. You can connect again later.")
                        .setPositiveButton("Disconnect", (d2, w2) -> worker.execute(() -> { disconnect(); main.post(() -> note(activity, "Save sync is off.")); }))
                        .setNegativeButton(android.R.string.cancel, null).show())
                .setNegativeButton("Close", null)
                .show();
        Button primary = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> worker.execute(() -> {
            boolean online = start() && hubOnline();
            if (online) refreshHubName();
            boolean waiting = online && !folderAccepted();
            int choices;
            synchronized (pending) { choices = pending.size(); }
            Map<String, Db.Counts> rows = db.perConsole();
            StringBuilder text = new StringBuilder();
            text.append(!online ? hubName() + " is offline. Saves sync when it's back."
                    : waiting ? "Connected. On " + hubName() + ", add the \"Calamansi saves\" folder this device offers."
                    : "Connected to " + hubName() + ".");
            long last = 0;
            for (Db.Counts c : rows.values()) last = Math.max(last, c.last);
            if (last > 0) text.append("\nLast synced ").append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(last))).append('.');
            text.append("\n\n");
            if (rows.isEmpty()) text.append("No saves synced yet.");
            for (SyncConsole c : consoles) {
                Db.Counts r = rows.get(c.id);
                if (r == null) continue;
                text.append(c.label).append(": ").append(r.synced).append(r.synced == 1 ? " save" : " saves");
                if (r.conflicts > 0) text.append(", ").append(r.conflicts).append(" to choose");
                text.append('\n');
            }
            text.append("\nThis device: ").append(deviceName());
            int fchoices = choices;
            main.post(() -> {
                if (!dialog.isShowing()) return;
                dev.peanuts.ui.Sheet.message(dialog, text.toString().trim());
                primary.setText(fchoices > 0 ? "Choose saves (" + fchoices + ")" : "Sync now");
            });
        });
        refresh[0].run();
        primary.setOnClickListener(v -> {
            List<Conflict> waitingChoices;
            synchronized (pending) { waitingChoices = new ArrayList<>(pending.values()); }
            if (!waitingChoices.isEmpty()) { askConflicts(activity, waitingChoices, refresh[0]); return; }
            dev.peanuts.ui.Sheet.message(dialog, "Syncing…");
            worker.execute(() -> {
                List<Conflict> conflicts = null;
                try { conflicts = sync(consoles, 15_000); } catch (RuntimeException e) { /* unreachable */ }
                List<Conflict> fc = conflicts;
                main.post(() -> {
                    if (!dialog.isShowing()) return;
                    if (fc == null) note(activity, "Couldn't reach " + hubName() + ".");
                    else if (fc.isEmpty()) note(activity, "Saves are in sync.");
                    askConflicts(activity, fc == null ? new ArrayList<>() : fc, refresh[0]);
                });
            });
        });
    }

    /** Peanuts: Settings › Library's line under Save sync */
    String summary() {
        if (!available()) return "Not in this build";
        if (hub() == null) return "Off. Sync saves with Syncthing on your PC, and through it with Calamansi and Duet Plus";
        long last = 0;
        for (Db.Counts c : db.perConsole().values()) last = Math.max(last, c.last);
        return "With " + hubName() + (last > 0 ? ", last synced " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(last)) : ", not synced yet");
    }

    /** A dialog with an indeterminate progress bar under its message, for waits the user sits through. */
    private static AlertDialog.Builder progress(Activity activity, String title, String message) {
        int pad = (int) (24 * activity.getResources().getDisplayMetrics().density);
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        FrameLayout box = new FrameLayout(activity);
        box.setPadding(pad, pad / 3, pad, 0);
        box.addView(bar);
        return new dev.peanuts.ui.Sheet(activity).setTitle(title).setMessage(message).setView(box).setCancelable(false);
    }

    /** Transient feedback (a toast: Peanuts has no snackbar). */
    private static void note(Activity activity, String text) { dev.peanuts.ui.Toasts.makeText(activity, text, Toast.LENGTH_LONG).show(); }

    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    // ---- SQLite: one row per save, the hash both sides agreed on at the last sync plus cached hashes ----

    private static final class Db extends SQLiteOpenHelper {
        Db(Context context) { super(context, "save_sync.db", null, 1); }

        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE saves(console TEXT NOT NULL, unit TEXT NOT NULL, base TEXT, state TEXT, synced_at INTEGER,"
                    + " local_stamp TEXT, local_hash TEXT, remote_stamp TEXT, remote_hash TEXT, PRIMARY KEY(console, unit))");
        }

        @Override public void onUpgrade(SQLiteDatabase db, int old, int now) {}

        private void ensure(String console, String unit) {
            ContentValues v = new ContentValues();
            v.put("console", console);
            v.put("unit", unit);
            getWritableDatabase().insertWithOnConflict("saves", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        }

        private void update(String console, String unit, ContentValues values) {
            ensure(console, unit);
            getWritableDatabase().update("saves", values, "console=? AND unit=?", new String[] {console, unit});
        }

        private String get(String console, String unit, String column) {
            try (Cursor c = getReadableDatabase().rawQuery("SELECT " + column + " FROM saves WHERE console=? AND unit=?", new String[] {console, unit})) {
                return c.moveToFirst() ? c.getString(0) : null;
            }
        }

        /** Hash of a save, recomputed only when its file count, size or newest mtime changed. */
        String hash(String console, String unit, String side, File file) throws IOException {
            String s = SaveMerge.stamp(file);
            if (s == null) return null;
            if (s.equals(get(console, unit, side + "_stamp"))) return get(console, unit, side + "_hash");
            String h = SaveMerge.hash(file);
            ContentValues v = new ContentValues();
            v.put(side + "_stamp", s);
            v.put(side + "_hash", h);
            update(console, unit, v);
            return h;
        }

        void synced(String console, String unit, String hash, String state) {
            ContentValues v = new ContentValues();
            v.put("base", hash);
            v.put("state", state);
            v.put("synced_at", System.currentTimeMillis());
            update(console, unit, v);
        }

        void state(String console, String unit, String state) {
            ContentValues v = new ContentValues();
            v.put("state", state);
            update(console, unit, v);
        }

        SaveMerge.SyncState of(String console) {
            return new SaveMerge.SyncState() {
                @Override public String hash(String unit, String side, File file) throws IOException { return Db.this.hash(console, unit, side, file); }
                @Override public String base(String unit) { return get(console, unit, "base"); }
                @Override public void synced(String unit, String hash, String state) { Db.this.synced(console, unit, hash, state); }
                @Override public void conflict(String unit) { state(console, unit, "conflict"); }
            };
        }

        static final class Counts {
            final int synced, conflicts;
            final long last;
            Counts(int synced, int conflicts, long last) { this.synced = synced; this.conflicts = conflicts; this.last = last; }
        }

        /** Per console: saves in sync, saves waiting for the user's choice, and the latest sync time. */
        Map<String, Counts> perConsole() {
            Map<String, Counts> out = new LinkedHashMap<>();
            try (Cursor c = getReadableDatabase().rawQuery("SELECT console, SUM(state != 'conflict'), SUM(state = 'conflict'), MAX(synced_at) FROM saves"
                    + " WHERE state IS NOT NULL GROUP BY console", null)) {
                while (c.moveToNext()) out.put(c.getString(0), new Counts(c.getInt(1), c.getInt(2), c.isNull(3) ? 0 : c.getLong(3)));
            }
            return out;
        }
    }

    /** Conflicts a background sync found, asked about as soon as an app screen is in front. */
    private final Map<String, Conflict> pending = new LinkedHashMap<>();
    private boolean asking;

    private void remember(List<Conflict> conflicts) {
        synchronized (pending) { for (Conflict c : conflicts) pending.put(c.console.id + "/" + c.unit, c); }
    }

    private void forget(Conflict c) { synchronized (pending) { pending.remove(c.console.id + "/" + c.unit); } }

    /**
     * Uploads one console's saves after a game, retried by JobScheduler until the PC has them, and runs the periodic
     * all-console sync. Each app declares a subclass in its manifest (android:permission="android.permission.BIND_JOB_SERVICE") that returns its SaveSync.
     */
    abstract static class SaveSyncJob extends JobService {
        abstract SaveSync saveSync(Context context);

        @Override public boolean onStartJob(JobParameters params) {
            String console = params.getExtras().getString("console");
            if (console == null) return false;
            new Thread(() -> {
                boolean done = false;
                try { done = saveSync(getApplicationContext()).upload(console); } catch (RuntimeException e) { Log.w(TAG, "exit upload " + console, e); }
                String what = console.equals(EVERY) ? "periodic sync" : "exit upload " + console;
                Log.i(TAG, what + ": " + (done ? "on the PC" : "not yet, will retry"));
                jobFinished(params, !done);
            }).start();
            return true;
        }

        /** Android stopped the job early (network gone, say): run it again later. */
        @Override public boolean onStopJob(JobParameters params) { return true; }
    }
}

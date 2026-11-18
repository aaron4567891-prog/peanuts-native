package dev.nxnative.android;

import android.content.Context;
import android.content.Intent;
import java.io.File;
import java.io.IOException;
import java.util.List;
import org.json.JSONObject;

/** Host admission owns the session lease; the child never accepts save paths from Intent extras. */
final class SharedSaveBinding {
    final String account, device, uid, name;
    private static final SharedSaveAdmission<SharedSaveBinding> ADMISSION = new SharedSaveAdmission<>();
    private SharedSaveBinding(JSONObject json, String program) throws Exception {
        if (json.getInt("format") != 1 || !program.equals(json.getString("program_id"))
                || !json.getBoolean("supported") || json.getJSONArray("unsupported_save_kinds").length() != 0)
            throw new IOException("Unsupported shared save binding.");
        org.json.JSONArray words = json.getJSONArray("user_uid_words");
        if (words.length() != 2) throw new IOException("Invalid shared account UID.");
        uid = words.getString(0) + words.getString(1);
        if (!uid.matches("[0-9a-f]{32}") || uid.matches("0{32}")) throw new IOException("Invalid shared account UID.");
        name = json.getString("user_name");
        account = path(json, "account_path"); device = path(json, "device_path");
        if (account == null && device == null) throw new IOException("No shared save part is declared.");
    }
    private static String path(JSONObject json, String key) throws Exception {
        if (json.isNull(key)) return null;
        String path = json.getString(key); File file = new File(path);
        if (!file.isAbsolute() || !path.equals(file.getCanonicalPath())) throw new IOException("Invalid shared save path.");
        if (file.exists() && (!file.isDirectory() || !file.canRead() || !file.canWrite()))
            throw new IOException("Shared save storage is unavailable.");
        return path;
    }
    static SharedSaveBinding attach(Context context, Intent intent, String program) throws IOException {
        return ADMISSION.attach(new String[] {intent.getStringExtra("duet_launch_token"), program,
                intent.getStringExtra("content_key"), intent.getStringExtra("duet_game_path")},
                () -> initialize(context, intent, program));
    }

    private static SharedSaveBinding initialize(Context context, Intent intent, String program) throws IOException {
        try {
            Class<?> host = Class.forName("org.yuzu.yuzu_emu.duo.nativeplay.NativeSaveSession");
            String binding = (String) host.getMethod("attachNative", Context.class, Intent.class, String.class, String.class)
                    .invoke(null, context, intent, program, intent.getStringExtra("content_key"));
            SharedSaveBinding selected = new SharedSaveBinding(new JSONObject(binding), program);
            SaveStore.recoverShared(selected.account, selected.device);
            for (String path : new String[] {selected.account, selected.device}) {
                if (path == null) continue;
                File directory = new File(path);
                if ((!directory.isDirectory() && !directory.mkdirs()) || !directory.canRead() || !directory.canWrite())
                    throw new IOException("Cannot initialize the declared shared save: " + path);
            }
            return selected;
        } catch (Exception e) { throw new IOException("Cannot attach shared native saves.", e); }
    }
    File primary() { return new File(account != null ? account : device); }
    void environment(List<String> env) {
        env.removeIf(line -> { String key = line.substring(0, line.indexOf('=')); return key.startsWith("DM_DUET_")
                || key.equals("DM_SAVE") || key.equals("DM_USERS") || key.equals("DM_USER") || key.equals("DM_SAVE_SYNC"); });
        env.add("DM_DUET_SHARED_SAVE=1"); env.add("DM_DUET_ACCOUNT_UID=" + uid);
        if (account != null) env.add("DM_DUET_ACCOUNT_SAVE=" + account);
        if (device != null) env.add("DM_DUET_DEVICE_SAVE=" + device);
        env.add("DM_USERS=" + uid + ":" + Users.pct(name)); env.add("DM_USER=" + uid);
        env.add("DM_SAVE=" + primary()); env.add("DM_SAVE_SYNC=0");
    }
}

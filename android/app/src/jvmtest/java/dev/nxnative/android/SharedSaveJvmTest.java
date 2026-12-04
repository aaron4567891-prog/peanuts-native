package dev.nxnative.android;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Real independent canonical parts and interrupted journals; only disposable caller-owned directories. */
public final class SharedSaveJvmTest {
    private static void put(File f, String s) throws IOException {
        Files.createDirectories(f.getParentFile().toPath());
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
    }
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void lifecycle(File root) throws Exception {
        File save = new File(root, "lifecycle/save");
        put(new File(save, "slot"), "committed");
        SharedSaveAdmission<File> admission = new SharedSaveAdmission<>();
        String[] identity = {"trusted-token", "program", "content", "source"};
        File first = admission.attach(identity, () -> { SaveStore.recoverShared(save.getPath(), null); return save; });
        // The native writer has staged a real commit. A recreated screen must not roll it forward or consume its journal.
        File staged = new File(save + ".new");
        put(new File(staged, "slot"), "writer still committing");
        put(new File(save + ".pend1"), staged.getAbsolutePath());
        File again = admission.attach(identity, () -> { SaveStore.recoverShared(save.getPath(), null); return save; });
        check(first == again && new File(save + ".pend1").isFile());
        check(Files.readString(new File(save, "slot").toPath()).equals("committed"));
        check(Files.readString(new File(staged, "slot").toPath()).equals("writer still committing"));
        try { admission.attach(new String[] {"another-token", "program", "content", "source"},
                () -> { SaveStore.recoverShared(save.getPath(), null); return save; });
            throw new AssertionError("changed session accepted"); }
        catch (IOException expected) { check(new File(save + ".pend1").isFile()); }
        // Only a new process/session performs the pending recovery.
        new SharedSaveAdmission<File>().attach(identity, () -> { SaveStore.recoverShared(save.getPath(), null); return save; });
        check(Files.readString(new File(save, "slot").toPath()).equals("writer still committing"));
        check(!new File(save + ".pend1").exists());
        SharedSaveAdmission<File> failed = new SharedSaveAdmission<>();
        put(new File(save + ".pend1"), save + ".new");
        try { failed.attach(identity, () -> { SaveStore.recoverShared(save.getPath(), null); return save; });
            throw new AssertionError("unresolved recovery accepted"); }
        catch (IOException expected) { /* the process remains poisoned */ }
        put(new File(staged, "slot"), "later staging");
        try { failed.attach(identity, () -> { SaveStore.recoverShared(save.getPath(), null); return save; });
            throw new AssertionError("failed admission retried"); }
        catch (IOException expected) { check(new File(save + ".pend1").isFile()); }
    }

    private static void metadataScopes(File root) throws Exception {
        for (boolean shared : new boolean[] {false, true}) {
            for (boolean replacement : new boolean[] {false, true}) {
                File save = new File(root, "metadata-" + shared + "-" + replacement + "/save");
                File staged = new File(save + ".new");
                put(new File(save, ".yuzu_save_size"), "original header");
                put(new File(save, "nested/.yuzu_save_size"), "ordinary game file");
                put(new File(staged, "slot"), "new");
                put(new File(staged, "nested/slot"), "new nested");
                if (replacement) put(new File(staged, ".yuzu_save_size"), "updated header");
                put(new File(save + ".pend1"), staged.getAbsolutePath());
                if (shared) SaveStore.recoverShared(save.getPath(), null); else SaveStore.recover(save);
                check(!new File(save, "nested/.yuzu_save_size").exists());
                File header = new File(save, ".yuzu_save_size");
                if (replacement || shared)
                    check(Files.readString(header.toPath()).equals(replacement ? "updated header" : "original header"));
                else check(!header.exists());
            }
        }
    }

    public static void main(String[] args) throws Exception {
        File root = new File(args[0]), account = new File(root, "account/user/title"), device = new File(root, "device/title");
        put(new File(account, "slot"), "old account");
        put(new File(device, "slot"), "old device");
        put(new File(device, ".yuzu_save_size"), "retained metadata");
        File a = new File(account + ".new"), d = new File(device + ".restore");
        put(new File(a, "slot"), "new account");
        put(new File(a, ".yuzu_save_size"), "metadata");
        put(new File(d, "slot"), "new device");
        put(new File(account + ".pend1"), a.getAbsolutePath());
        put(new File(device + ".restore-set"), device.getAbsolutePath() + "\t" + d.getAbsolutePath() + "\n");
        SaveStore.recoverShared(account.getPath(), device.getPath());
        check(Files.readString(new File(account, "slot").toPath()).equals("new account"));
        check(Files.readString(new File(device, "slot").toPath()).equals("new device"));
        check(Files.readString(new File(account, ".yuzu_save_size").toPath()).equals("metadata"));
        check(Files.readString(new File(device, ".yuzu_save_size").toPath()).equals("retained metadata"));
        check(!new File(account + "_device").exists());
        put(new File(account + ".pend1"), account + ".missing");
        try { SaveStore.recoverShared(account.getPath(), device.getPath()); throw new AssertionError("unresolved journal accepted"); }
        catch (IOException expected) { check(new File(account + ".pend1").isFile()); }
        check(Files.readString(new File(account, "slot").toPath()).equals("new account"));
        Files.delete(new File(account + ".pend1").toPath());
        try { SaveStore.recoverShared(account.getPath(), account.getPath()); throw new AssertionError("aliased parts accepted"); }
        catch (IOException expected) { /* no writes */ }
        File missing = new File(root, "absent/title");
        SaveStore.recoverShared(null, missing.getPath());
        check(!missing.exists());
        try (SaveStore.Lock held = SaveStore.lock(account)) {
            try { SaveStore.recoverShared(account.getPath(), device.getPath()); throw new AssertionError("busy save accepted"); }
            catch (IOException expected) { /* exclusive recovery */ }
        }
        lifecycle(root);
        metadataScopes(root);
        System.out.println("shared recovery ok");
    }
}

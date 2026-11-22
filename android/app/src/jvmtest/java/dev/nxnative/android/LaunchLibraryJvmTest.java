package dev.nxnative.android;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

/**
 * Pack.launchLibrary on the JVM, driven by dm/tools/tests/test_android_launch_library.py (a stub BuildConfig: DKB with shader inputs abcdef012345, chain c0ffee000001,
 * ABI abc123abc123, compatible older ABI def456def456): which library an embedded launch plays after an app update, and when it still has to Prepare. Argument: an empty
 * work folder. Prints "ok &lt;checks&gt;"; exits non-zero on the first failure.
 */
public final class LaunchLibraryJvmTest {
    static final String DKB = "040074A01BF12000", CHAIN = "c0ffee000001", ABI = "abc123abc123", COMPAT = "def456def456", INPUTS = "abcdef012345";
    private static int n, packs;
    private static File root;

    static void check(boolean ok, String what) {
        n++;
        if (!ok) { System.out.println("FAIL " + what); System.exit(1); }
    }

    /** A library file of version v (header: magic, format 1, vk_chain at 24, game at 40, inputs at 56, abi at 116) with inputs.tsv beside it */
    static File lib(File pack, String v, String game, String inputs, String abi, long modified) throws IOException {
        byte[] h = new byte[256];
        for (int i = 0; i < 4; i++) h[i] = (byte) (ShaderLibs.MAGIC >>> (8 * i));
        h[4] = 1;
        put(h, 24, v); put(h, 40, game); put(h, 56, inputs); put(h, 116, abi);
        for (int i = 128; i < h.length; i++) h[i] = (byte) i;
        File f = new File(pack, "shaders/v-" + v + "/dmsh_vk.lib");
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), h);
        Files.write(new File(f.getParentFile(), "inputs.tsv").toPath(), ("game\t" + game + "\ninputs\t" + inputs + "\n").getBytes(StandardCharsets.UTF_8));
        f.setLastModified(modified);
        return f;
    }

    static void put(byte[] h, int at, String s) { System.arraycopy(s.getBytes(StandardCharsets.US_ASCII), 0, h, at, s.length()); }

    static File pack() { return new File(root, "pack" + (packs++)); }

    static Pack.Launch launch(File pack) {
        try { return Pack.launchLibrary(pack, DKB); } catch (IOException e) { return null; }
    }

    static String sha(byte[] b) throws Exception { return ShaderLibs.hex(MessageDigest.getInstance("SHA-256").digest(b)); }

    public static void main(String[] args) throws Exception {
        root = new File(args[0]);

        // An update of the app whose chain did not change (any version code): this version's own library plays, no notice
        File p = pack();
        File own = lib(p, CHAIN, DKB, INPUTS, ABI, 1000);
        Pack.Launch l = launch(p);
        check(l != null && own.equals(l.library) && l.notice == null, "this version's library plays with no notice");

        // An older chain of the same ABI (Duet 1.4.2's library under 1.4.3): plays, the update is offered, not required
        p = pack();
        File older = lib(p, "a1d000000001", DKB, INPUTS, ABI, 1000);
        check(Pack.libraryProblem(p, DKB) != null, "the current-library check alone would block it");
        l = launch(p);
        check(l != null && older.equals(l.library) && l.notice != null && l.notice.contains("optional") && l.notice.contains("a1d000000001"),
                "an older same-ABI library plays with the optional update notice");
        File newer = lib(p, "a1d000000002", DKB, INPUTS, ABI, 2000);
        lib(p, "a1d000000003", DKB, INPUTS, COMPAT, 3000);
        l = launch(p);
        check(l != null && newer.equals(l.library), "the newest library of this ABI, before any compatible older ABI (vka_shader.c lib_load's order)");

        // A compatible older ABI (vka_abi_compat.h row) plays too
        p = pack();
        older = lib(p, "a1d000000001", DKB, INPUTS, COMPAT, 1000);
        l = launch(p);
        check(l != null && older.equals(l.library) && l.notice != null, "a compatible older ABI plays with a notice");

        // An ABI this host does not play: Prepare is still required
        p = pack();
        lib(p, "a1d000000001", DKB, INPUTS, "999999999999", 1000);
        check(launch(p) == null, "an incompatible ABI still requires Prepare");

        // Made before the ABI field: plays with the legacy warning, as the standalone launcher does
        p = pack();
        older = lib(p, "a1d000000001", DKB, INPUTS, "", 1000);
        l = launch(p);
        check(l != null && older.equals(l.library) && ShaderLibs.LEGACY_WARNING.equals(l.notice), "a library made before the ABI field plays with the warning");

        // Built from other shader tables, another game's, or none at all: Prepare
        p = pack();
        lib(p, "a1d000000001", DKB, "000000000000", ABI, 1000);
        check(launch(p) == null, "an older library of other shader tables requires Prepare");
        p = pack();
        lib(p, "a1d000000001", "0100ABCD00010000", INPUTS, ABI, 1000);
        check(launch(p) == null, "another game's library requires Prepare");
        p = pack();
        p.mkdirs();
        check(launch(p) == null, "no library requires Prepare");

        // This version's library from other tables beside a playable older one: the host loads this version's, so it blocks
        p = pack();
        lib(p, CHAIN, DKB, "000000000000", ABI, 2000);
        lib(p, "a1d000000001", DKB, INPUTS, ABI, 1000);
        check(launch(p) == null, "this version's library of other tables is not bypassed by an older one");

        // Restamp (the manifest's stamp row: the older library is this version's byte for byte but for its header): it becomes this version's, no notice
        p = pack();
        older = lib(p, "a1d000000001", DKB, INPUTS, "d00d0000beef", 1000);
        byte[] b = Files.readAllBytes(older.toPath()), stamped = b.clone();
        java.util.Arrays.fill(stamped, 24, 40, (byte) 0); put(stamped, 24, CHAIN);
        java.util.Arrays.fill(stamped, 116, 128, (byte) 0); put(stamped, 116, ABI);
        check(launch(p) == null, "before the restamp the old ABI cannot play");
        check("a1d000000001".equals(ShaderLibs.restamp(p, DKB, CHAIN, ABI, "a1d000000001:" + sha(b) + ":" + sha(stamped))), "restamp takes the older library over");
        l = launch(p);
        check(l != null && new File(p, "shaders/v-" + CHAIN + "/dmsh_vk.lib").equals(l.library) && l.notice == null && older.isFile(),
                "after the restamp this version's library plays with no notice, the older one kept");
        check(ShaderLibs.restamp(p, DKB, CHAIN, ABI, "a1d000000001:" + sha(b) + ":" + sha(stamped)) == null, "a second restamp changes nothing");
        p = pack();
        older = lib(p, "a1d000000001", DKB, INPUTS, "d00d0000beef", 1000);
        check(ShaderLibs.restamp(p, DKB, CHAIN, ABI, "a1d000000001:" + sha(b) + ":" + "0".repeat(64)) == null
                && !new File(p, "shaders/v-" + CHAIN).exists(), "a stamp whose result differs writes nothing (no forged library)");

        System.out.println("ok " + n);
    }
}

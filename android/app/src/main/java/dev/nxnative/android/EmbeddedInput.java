package dev.nxnative.android;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** The embedded packer accepts a collection member only from its own verified program tree. */
final class EmbeddedInput {
    static final String COLLECTION = "010090C022978000";
    private static final String KH1 = "010090C022978001", KH2 = "010090C022978003";

    private EmbeddedInput() {}

    static int memberProgram(String title) {
        return KH1.equals(title) ? 1 : KH2.equals(title) ? 3 : 0;
    }

    static void checkMember(Nup n, String title, long version) throws IOException {
        Nup.Pkg base = n.base();
        int program = memberProgram(title);
        if (program == 0 || version != 0 || base == null || base.version != 0 || base.titleId != 0x010090C022978000L
                || n.of(Nup.BASE).size() != 1 || !n.of(Nup.UPDATE).isEmpty())
            throw new IOException("The member requires the original v0 collection base package without updates.");
        // The absolute ExeFS/RomFS record pointers must also be the menu root's own children.
        Nup.Node root = n.dir(base.rootDir);
        boolean code = false, data = false;
        if (root != null && root.dir) for (Nup.Node node : n.children(root)) {
            if (node.name.equals("exefs")) {
                if (code || !node.dir || node.index != base.exefsDir) throw new IOException("Conflicting menu ExeFS record.");
                code = true;
            } else if (node.name.equals("romfs")) {
                if (data || !node.dir || node.index != base.romfsDir) throw new IOException("Conflicting menu RomFS record.");
                data = true;
            }
        }
        if (!code || !data) throw new IOException("The collection root has no menu ExeFS or RomFS.");
        checkNpdm(n, base, "exefs/main.npdm", COLLECTION);
        String tree = "program/" + program, markerName = program == 1 ? "kh1_first.pkg" : "kh2_fifth.pkg";
        checkNpdm(n, base, tree + "/exefs/main.npdm", title);
        Nup.Node menu = n.lookup(base, "romfs"), member = n.lookup(base, tree + "/romfs");
        Nup.Node marker = n.lookup(base, tree + "/romfs/" + markerName);
        if (menu == null || !menu.dir || menu.childCount == 0 || member == null || !member.dir || menu.index == member.index
                || marker == null || marker.dir || marker.size == 0 || n.lookup(base, "romfs/" + markerName) != null)
            throw new IOException("The export must contain separate collection menu and program " + program + " RomFS payloads.");
    }

    private static void checkNpdm(Nup n, Nup.Pkg base, String path, String expected) throws IOException {
        Nup.Node file = n.lookup(base, path);
        if (file == null || file.dir || file.size < 0x80 || file.size > 1 << 20) throw new IOException("Missing or invalid " + path);
        byte[] data = n.read(file, -1);
        long offset = Nup.u32(data, 0x70), size = Nup.u32(data, 0x74);
        if (size < 0x18 || offset + size > data.length || !expected.equals(Pack.programId(data, path)))
            throw new IOException("The exported " + path + " does not identify " + expected + ".");
    }

    static Map<String, String> modules(Nup n, Nup.Pkg pkg, String path) throws IOException {
        Nup.Node exefs = n.lookup(pkg, path);
        if (exefs == null || !exefs.dir) throw new IOException("The exported input has no " + path + ".");
        Map<String, String> ids = new LinkedHashMap<>();
        for (Nup.Node node : n.children(exefs)) {
            if (node.dir) continue;
            byte[] header = n.read(node, 0x60);
            boolean nso = header.length >= 4 && header[0] == 'N' && header[1] == 'S' && header[2] == 'O' && header[3] == '0';
            if (nso || node.name.equals("main") || node.name.equals("sdk") || node.name.equals("rtld") || node.name.startsWith("subsdk")) {
                if (ids.put(node.name, BuildCheck.nsoBuildId(header, node.name)) != null)
                    throw new IOException("Duplicate module in " + path + ": " + node.name);
            }
        }
        if (!ids.containsKey("main")) throw new IOException("The exported " + path + " has no main NSO.");
        return ids;
    }

    /** pack_android writes each compiled module's 16-byte prefix; the snapshot retains each full 32-byte NSO ID. */
    static void checkPack(Pack p, java.io.File input, String title, long version, Map<String, String> observed,
                          Map<String, String> required) throws IOException {
        int program = memberProgram(title);
        boolean member = program != 0;
        if (p.simulated || !title.equals(p.titleId) || !Long.toString(version).equals(p.version)
                || p.program != program || !p.application.equals(member ? COLLECTION : "") || member && p.shadersRel != null)
            throw new IOException("The completed pack is not for this exact application, program and version.");
        String root = input.getName() + ":" + Nup.versionSelector(version);
        String romfs = root + (member ? "/program/" + program + "/romfs" : "/romfs");
        if (!romfs.equals(p.romfsRel) || !p.romfsProgram.equals(member ? Map.of(0, root + "/romfs", program, romfs) : Map.of()))
            throw new IOException("The pack does not mount the selected program's exact RomFS.");
        Map<Integer, String> dlc = new LinkedHashMap<>();
        long app = Long.parseUnsignedLong(member ? COLLECTION : title, 16);
        for (Nup.Pkg addon : Nup.open(input).of(Nup.ADDON)) {
            long index = (addon.titleId & Profile.TITLE_NUMBER) - (app & Profile.TITLE_NUMBER) - 0x1000;
            if (index <= 0 || index > 2000 || addon.romfsDir == Nup.NONE ||
                    dlc.put((int)index, input.getName() + ":" + addon.selector() + "/romfs") != null)
                throw new IOException("Invalid exported add-on: " + addon.selector());
        }
        if (!p.aoc.equals(dlc)) throw new IOException("The pack's add-on mounts differ from the selected add-ons.");
        Map<String, String> builds = BuildCheck.builds(p);
        if (required == null || required.isEmpty() || !required.keySet().equals(builds.keySet())
                || p.builds.size() != builds.size() || p.modules.length != builds.size()
                || !new java.util.HashSet<>(java.util.Arrays.asList(p.modules)).equals(builds.keySet()))
            throw new IOException("The compiled module inventory does not match this registered build.");
        for (Map.Entry<String, String> e : builds.entrySet()) {
            String id = observed.get(e.getKey());
            if (id == null || e.getValue().length() != 32 || !id.startsWith(e.getValue()) || !id.startsWith(required.get(e.getKey())))
                throw new IOException("The pack's module build ID does not match the selected input: " + e.getKey() + ".");
        }
    }

    static void checkBuild(String title, long version, Map<String, String> actual, Map<String, String> required) throws IOException {
        if (required == null || !required.containsKey("main")) throw new IOException("This version has no registered code identity.");
        for (Map.Entry<String, String> e : required.entrySet()) {
            String observed = actual.get(e.getKey());
            if (observed == null || !observed.startsWith(e.getValue()))
                throw new IOException("The selected version's " + e.getKey() + " code is not supported by this app.");
        }
        for (Map.Entry<String, String> e : actual.entrySet()) {
            if (!required.containsKey(e.getKey()) && !"rtld".equals(e.getKey())
                    && !omitted(title, version, required.get("main"), e.getKey(), e.getValue()))
                throw new IOException("Unregistered extra executable module: " + e.getKey() + ".");
        }
    }

    private static boolean omitted(String title, long version, String main, String module, String id) {
        if (memberProgram(title) != 0) return version == 0 && main.equals(KH1.equals(title)
                ? "badf2faf580b712464365c4d529d92c9" : "e1bced80ffd14436980f7490b1d3c3e7") && module.equals("subsdk0")
                && id.equals("b41a99f4a432f87173f6b5be456d636f8ca3c56a000000000000000000000000");
        // These two full IDs were observed in the retail v0 ExeFS. Updates must independently match the
        // exact registered build row and these same driver bytes' IDs; a different driver is not approved.
        if (!"0100A83022A22000".equals(title) || !(version == 0 && main.equals("1d60d39fc40ec2ead6bad3bb794c1581")
                || version == 393216 && main.equals("916f5b8d61baa16d0939404ea047e129")
                || version == 458752 && main.equals("f2d7d0e177d1e60c33678a9a57ba2056"))) return false;
        return module.equals("subsdk0") && id.equals("7632db6a4aaa64adbdf8fe2866c068a27d3fcac5000000000000000000000000")
                || module.equals("subsdk1") && id.equals("1a7a921e1872ce72630d5eaa513f9ef1f585d527000000000000000000000000");
    }
}

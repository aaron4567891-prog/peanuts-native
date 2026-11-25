package dev.nxnative.android;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Map;

/** Filesystem-only boundary for an already authenticated engine/title inventory. Never follows links. */
final class CompiledFiles {
    private final Path root, original;
    private final Map<File, Boolean> trees = new LinkedHashMap<>();
    private long bytes, inputBytes;

    CompiledFiles(File root, String original) throws IOException {
        this.root = plain(root);
        File source = original != null && original.startsWith("file:") ? new File(java.net.URI.create(original)) : new File(original == null ? "" : original);
        this.original = source.isAbsolute() ? source.getCanonicalFile().toPath() : null;
    }

    static Path plain(File file) throws IOException {
        Path path = file.toPath().toAbsolutePath().normalize();
        if (!path.equals(file.getCanonicalFile().toPath())) throw new IOException("Native compiler data must not use symbolic links: " + file);
        return path;
    }

    private void owned(File file) throws IOException {
        Path path = plain(file);
        if (path.equals(root) || !path.startsWith(root)) throw new IOException("This is not engine-owned native compiler data: " + file);
        if (original != null && (original.startsWith(path) || path.startsWith(original)))
            throw new IOException("Native compiler data overlaps the original game source; nothing was deleted.");
    }

    private static byte[] digest(String text) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static String selectionKey(String contentKey) {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest(contentKey));
    }

    static String inputControlName(File input) throws IOException {
        StringBuilder name = new StringBuilder(64);
        for (byte value : digest(plain(input).toString()))
            name.append(Character.forDigit((value >>> 4) & 15, 16)).append(Character.forDigit(value & 15, 16));
        return name.toString();
    }

    /** Exactly the producer's four file names, never its entire generation or a supplied arbitrary tree. */
    File[] inputFiles(File input, String title, String contentKey) throws IOException {
        if (title == null || !title.matches("[0-9A-F]{16}") || contentKey == null || !contentKey.matches("[0-9a-f]{64}"))
            throw new IOException("The native export identity is invalid.");
        Path path = plain(input), parent = path.getParent();
        Path selection = root.resolve("inputs").resolve(title).resolve(selectionKey(contentKey));
        boolean generation = parent != null && selection.equals(parent.getParent())
                && parent.getFileName().toString().matches("generation-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
        if (!"game.nup".equals(input.getName()) || !(selection.equals(parent) || generation))
            throw new IOException("The native export is not an owned title/content generation.");
        File[] files = {path.toFile(), new File(path + ".json"), new File(path + ".part"), new File(path + ".json.part")};
        for (File file : files) {
            owned(file);
            if (Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS) && !Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("A native export filename is a directory, link or special file: " + file);
        }
        return files;
    }

    void add(File file, boolean input) throws IOException {
        owned(file);
        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return;
        if (input && !Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("A native input ownership record cannot adopt a directory or special file.");
        for (Map.Entry<File, Boolean> entry : trees.entrySet()) {
            Path old = entry.getKey().toPath(), path = file.toPath();
            if (path.equals(old) && entry.getValue() == input) return;
            if (path.startsWith(old) || old.startsWith(path)) throw new IOException("Overlapping native compiler ownership records.");
        }
        long size = scan(file, false);
        try {
            if (input) inputBytes = Math.addExact(inputBytes, size);
            else bytes = Math.addExact(bytes, size);
        } catch (ArithmeticException e) { throw new IOException("Native compiler data is too large to account for.", e); }
        trees.put(file, input);
    }

    boolean present() { return !trees.isEmpty(); }
    long bytes() { return bytes; }
    long inputBytes() { return inputBytes; }

    private long scan(File file, boolean deleting) throws IOException {
        owned(file);
        return walk(file, deleting);
    }

    /** PEANUTS: below a checked top, read without following links: a child of a canonical directory that is no link is canonical too, so only the top is
     *  canonicalized. A realpath per file (a lookup of every path component) made a stopped job's 20,000-shader folder on a microSD card slow to inspect */
    private static long walk(File file, boolean deleting) throws IOException {
        BasicFileAttributes attrs = Files.readAttributes(file.toPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (attrs.isSymbolicLink() || !attrs.isDirectory() && !attrs.isRegularFile())
            throw new IOException("Native compiler data contains a link or special file: " + file);
        long size = attrs.isRegularFile() ? attrs.size() : 0;
        if (attrs.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) throw new IOException("Cannot read native compiler data: " + file);
            for (File child : children) {
                try { size = Math.addExact(size, walk(child, deleting)); }
                catch (ArithmeticException e) { throw new IOException("Native compiler data is too large to account for.", e); }
            }
        }
        if (deleting) Files.delete(file.toPath());
        return size;
    }

    /** The caller holds prepare arbitration and every affected generation's whole-file lease. */
    void delete() throws IOException {
        for (Map.Entry<File, Boolean> entry : trees.entrySet()) {
            if (entry.getValue() && !Files.isRegularFile(entry.getKey().toPath(), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("A registered native input is no longer a regular file.");
            scan(entry.getKey(), false); // preflight every candidate before the first unlink
        }
        for (Map.Entry<File, Boolean> entry : trees.entrySet()) {
            File file = entry.getKey();
            if (entry.getValue()) {
                owned(file);
                if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("A registered native input is no longer a regular file.");
                Files.delete(file.toPath()); // never recurse through an input/sidecar/partial filename
            } else scan(file, true);
            PackZip.sync(file.getAbsoluteFile().getParentFile());
        }
    }
}

package dev.nxnative.android;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Callable;

/** Durable private identities and leases; cancellation and liveness never open the removable data volume. */
final class PrepareControl {
    private static final Object LOCK = new Object();
    // POSIX may release a process's fcntl locks when any descriptor of that inode closes.
    private static final java.util.Map<java.nio.file.Path, IdleLease> LOCAL_LEASES = new java.util.HashMap<>();
    private final File directory;

    PrepareControl(File directory) { this.directory = directory; }

    /** Derive ownership from the privately bound data root, without stat/canonicalization on that volume. */
    static PrepareControl owned(File privateRoot, File dataRoot, File jobFile) throws IOException {
        java.nio.file.Path jobs = new File(dataRoot, "jobs").toPath().toAbsolutePath().normalize();
        java.nio.file.Path path = jobFile.toPath().toAbsolutePath().normalize();
        if (!path.startsWith(jobs) || path.getNameCount() != jobs.getNameCount() + 3)
            throw new IOException("This is not an owned native preparation job.");
        String generation = path.getName(jobs.getNameCount()).toString();
        if (!generation.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                || !"ondevice".equals(path.getName(jobs.getNameCount() + 1).toString())
                || !"job.json".equals(path.getFileName().toString()))
            throw new IOException("This is not an owned native preparation generation.");
        return new PrepareControl(new File(privateRoot, generation));
    }

    String identity() throws IOException {
        File file = new File(directory, "identity.json");
        if (!file.isFile() || file.length() > (1 << 20)) throw new IOException("The owned native job identity is unavailable.");
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    boolean remembered() { return new File(directory, "identity.json").isFile(); }

    void remember(String identity) throws IOException {
        if (remembered()) throw new IOException("This native preparation generation already has an owner.");
        PackZip.writeSynced(new File(directory, "identity.json"), identity.getBytes(StandardCharsets.UTF_8));
    }

    File workerFile() throws IOException {
        if (!remembered()) throw new IOException("The owned native job identity is unavailable.");
        return new File(directory, "worker.lock");
    }

    FileChannel workerChannel() throws IOException {
        return FileChannel.open(workerFile().toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    }

    /** Exclusive whole-file acquisition covers Java's byte 0 and every inherited compiler lease on byte 1. */
    boolean alive() throws IOException {
        synchronized (LOCK) {
            File worker = workerFile();
            if (LOCAL_LEASES.containsKey(worker.getCanonicalFile().toPath())) return true;
            if (!worker.exists()) return false; // status queries must not create a lease or data directory
            try (FileChannel channel = FileChannel.open(worker.toPath(), StandardOpenOption.WRITE)) {
                try (FileLock lock = channel.tryLock()) { return lock == null; }
                catch (OverlappingFileLockException e) { return true; }
            }
        }
    }

    boolean retired() { return new File(directory, "retired").isFile(); }
    boolean cancelled() { return new File(directory, "cancelled").isFile() || retired(); }
    boolean publicationStarted() { return new File(directory, "publication").isFile(); }
    /** Permission for a newly explicit launch, not proof of pack validity or consent to return the old job result. */
    boolean artifactAllowed() { return publicationStarted() && !retired(); }

    /** Caller holds the same private commit lock as beginPublication. */
    boolean cancel() throws IOException {
        boolean committed = publicationStarted();
        PackZip.writeSynced(new File(directory, "cancelled"), new byte[] {1});
        return !committed; // publication winning keeps its artifact, never the old job's automatic launch consent
    }

    /** Irrevocable cancellation boundary, not a claim that the pack/index successfully committed. */
    void beginPublication() throws IOException {
        if (cancelled()) throw new IOException("Native preparation was cancelled. A new Prepare request is required.");
        if (publicationStarted()) throw new IOException("Native pack publication was interrupted. Prepare a new generation.");
        PackZip.writeSynced(new File(directory, "publication"), new byte[] {1});
    }

    /** Maintenance revokes even a completed generation, without erasing cancellation/publication history. */
    void retire() throws IOException { PackZip.writeSynced(new File(directory, "retired"), new byte[] {1}); }

    /** Caller holds prepare arbitration. Only fresh explicit export consent can reactivate a retired input owner. */
    IdleLease beginInput(String identity) throws IOException {
        CompiledFiles.plain(directory);
        for (String name : new String[] {"identity.json", "worker.lock", "retired"})
            CompiledFiles.plain(new File(directory, name));
        if (remembered()) {
            if (!identity().equals(identity)) throw new IOException("This native input generation belongs to another original source or content selection.");
        } else remember(identity); // durable source identity exists before the first producer byte
        IdleLease lease = tryIdle();
        if (lease == null) throw new IOException("Another native input export or maintenance operation owns this generation.");
        try {
            if (Files.deleteIfExists(new File(directory, "retired").toPath())) PackZip.sync(directory);
            return lease;
        } catch (IOException | RuntimeException e) {
            try { lease.close(); } catch (IOException close) { e.addSuppressed(close); }
            throw e;
        }
    }

    /** Queued service/status writes use the same arbitration as deletion and cannot resurrect retired work. */
    void saveJob(File file, byte[] bytes) throws IOException {
        locked(new File(directory.getParentFile().getParentFile(), "native-peanuts-prepare.lock"), () -> {
            if (retired()) throw new IOException("This native compiler generation was deleted.");
            CompiledFiles.plain(file);
            PackZip.writeSynced(file, bytes);
            return null;
        });
    }

    static final class IdleLease implements java.io.Closeable {
        private final FileChannel channel;
        private final FileLock lock;
        private final java.nio.file.Path path;
        IdleLease(FileChannel channel, FileLock lock, java.nio.file.Path path) { this.channel = channel; this.lock = lock; this.path = path; }
        @Override public void close() throws IOException {
            synchronized (LOCK) {
                try { if (lock.isValid()) lock.release(); }
                finally {
                    try { channel.close(); } finally { LOCAL_LEASES.remove(path, this); }
                }
            }
        }
    }

    /** Hold every lease byte throughout maintenance, including descendants left after a dead Java worker. */
    IdleLease tryIdle() throws IOException {
        synchronized (LOCK) {
            java.nio.file.Path path = workerFile().getCanonicalFile().toPath();
            if (LOCAL_LEASES.containsKey(path)) return null; // never open/close a second descriptor of our live lease
            FileChannel channel = workerChannel();
            try {
                FileLock lock;
                try { lock = channel.tryLock(); }
                catch (OverlappingFileLockException e) { channel.close(); return null; }
                if (lock == null) { channel.close(); return null; }
                IdleLease lease = new IdleLease(channel, lock, path);
                LOCAL_LEASES.put(path, lease);
                return lease;
            } catch (IOException | RuntimeException e) {
                channel.close();
                throw e;
            }
        }
    }

    static <T> T locked(File file, Callable<T> action) throws IOException {
        synchronized (LOCK) {
            try (FileChannel channel = FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 FileLock ignored = channel.lock()) {
                return action.call();
            } catch (IOException e) { throw e; }
            catch (Exception e) { throw new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e); }
        }
    }
}

// PEANUTS: the prepare lock's bounded wait (PrepareControl.locked with waitMs, EmbeddedGame.queryLocked) and CompiledFiles' walk on the JVM, run by
// dm/tools/tests/test_android_prepare_lock.py: an inspection behind a holder in this process or in another one says busy after its wait instead of waiting without
// end, runs once the holder is gone (a killed process's lock included), and a writer still waits; the walk below a checked top counts every file and still refuses a
// link. {@code <scratch folder>}: prints "ok <n>" and exits 0, or the first failure and exits 1
package dev.nxnative.android;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;

public final class PrepareLockJvmTest {
    private static int n;

    private static void check(boolean c, String what) {
        if (!c) throw new AssertionError(what);
        n++;
    }

    private static IOException busy(File lock, long waitMs) {
        try { PrepareControl.locked(lock, waitMs, () -> "ran"); return null; }
        catch (IOException e) { return e; }
    }

    public static void main(String[] args) throws Exception {
        if ("--hold".equals(args[0])) {   // another process holding the lock until it is killed
            try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(new File(args[1]).toPath(),
                         java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
                 java.nio.channels.FileLock ignored = channel.lock()) {
                System.out.println("held");
                System.out.flush();
                Thread.sleep(600_000);
            }
            return;
        }
        File t = new File(args[0]);
        t.mkdirs();
        File lock = new File(t, "native-peanuts-prepare.lock");

        // a holder in this process
        CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            try { PrepareControl.locked(lock, () -> { held.countDown(); release.await(); return null; }); }
            catch (IOException e) { throw new RuntimeException(e); }
        });
        holder.start();
        held.await();
        long t0 = System.nanoTime();
        IOException e = busy(lock, 300);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check(e != null && PrepareControl.BUSY.equals(e.getMessage()), "an inspection behind a holder in this process says busy: " + e);
        check(ms >= 250 && ms < 10_000, "after its wait, not without end: " + ms + " ms");
        release.countDown();
        holder.join();
        check(busy(lock, 300) == null, "and runs once the holder is gone");
        check("writer".equals(PrepareControl.locked(lock, () -> "writer")), "a writer takes it as before");

        // a holder in another process, then that process killed
        String java = new File(System.getProperty("java.home"), "bin/java").getPath();
        Process child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), PrepareLockJvmTest.class.getName(), "--hold", lock.getPath())
                .redirectErrorStream(true).start();
        try {
            String line = new java.io.BufferedReader(new java.io.InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8)).readLine();
            check("held".equals(line), "the other process holds the lock: " + line);
            e = busy(lock, 300);
            check(e != null && PrepareControl.BUSY.equals(e.getMessage()), "an inspection behind another process says busy: " + e);
        } finally {
            child.destroyForcibly();
            child.waitFor();
        }
        check(busy(lock, 5_000) == null, "a killed process's lock never blocks it");

        // CompiledFiles: only the top is canonicalized; every file below is counted, a link below is still refused
        File root = new File(t, "owned"), job = new File(root, "jobs/g/ondevice/xlate");
        job.mkdirs();
        for (int i = 0; i < 50; i++) Files.write(new File(job, i + ".r").toPath(), new byte[3]);
        Files.write(new File(root, "jobs/g/ondevice/job.json").toPath(), new byte[5]);
        CompiledFiles files = new CompiledFiles(root, new File(t, "original.nsp").getPath());
        files.add(new File(root, "jobs/g"), false);
        check(files.bytes() == 155, "every file below the top is counted: " + files.bytes());
        File link = new File(job, "link");
        boolean linked;
        try { Files.createSymbolicLink(link.toPath(), t.toPath().toAbsolutePath()); linked = true; }
        catch (IOException | UnsupportedOperationException ex) { linked = false; }   // Windows without the right to make links
        if (linked) {
            IOException refused = null;
            try { new CompiledFiles(root, null).add(new File(root, "jobs/g"), false); } catch (IOException ex) { refused = ex; }
            check(refused != null, "a link below the top is refused");
        }
        System.out.println("ok " + n);
    }
}

package dev.nxnative.android;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Places the embedded host's Vulkan hooks under the names its driver loader expects. */
final class EmbeddedHooks {
    private EmbeddedHooks() {}

    static File directory(Context context) throws IOException {
        Path hooks = context.getCodeCacheDir().toPath().resolve("peanuts-vulkan");
        Files.createDirectories(hooks);
        Path libraries = new File(context.getApplicationInfo().nativeLibraryDir).toPath();
        for (String hook : new String[]{"hook_impl", "main_hook"}) {
            Path source = libraries.resolve("libpeanuts_" + hook + ".so");
            Path temporary = Files.createTempFile(hooks, hook, ".tmp");
            try {
                Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
                Files.move(temporary, hooks.resolve("lib" + hook + ".so"),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
        return hooks.toFile();
    }
}

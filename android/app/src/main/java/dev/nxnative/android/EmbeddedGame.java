package dev.nxnative.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.util.function.BiConsumer;

/** Entry point for a prepared game launched by the app that embeds this host. */
public final class EmbeddedGame {
    private EmbeddedGame() {}

    /** Watch while the embedding activity is resumed; failures arrive once, after the game process ends. */
    public static void watchExits(Activity activity, BiConsumer<String, String> onFailure) {
        java.util.Objects.requireNonNull(onFailure);
        if (BuildConfig.NX_EMBEDDED) ExitWatch.resume(activity, onFailure);
    }

    public static void stopWatchingExits() {
        if (BuildConfig.NX_EMBEDDED) ExitWatch.pause();
    }

    public static Intent prepare(Context context, String path, String titleId, long version)
            throws IOException {
        if (!BuildConfig.NX_EMBEDDED || !titleId.matches("[0-9A-F]{16}") || Profile.of(titleId) == null) {
            throw new IOException("The embedded Peanuts host does not support this game.");
        }
        if (android.os.Build.VERSION.SDK_INT < 33) {
            throw new IOException("Native play requires Android 13 or later.");
        }
        File external = context.getExternalFilesDir(null);
        if (external == null) throw new IOException("App storage is unavailable.");
        PickedNup.install(context);
        Uri uri = Uri.parse(path);
        boolean document = "content".equals(uri.getScheme());
        File game = document ? PickedNup.existingDocument(context, uri) : new File(path);
        if ((!document && !game.isFile()) || !Nup.isNup(game)) {
            throw new IOException("This native test requires a prepared NUP on the device.");
        }
        File directory = new File(external, "native/peanuts/packs/" + titleId);
        Pack pack = Pack.read(directory);
        if (pack.simulated || pack.program != 0 || !titleId.equals(pack.titleId) ||
                !Long.toString(version).equals(pack.version)) {
            throw new IOException("The prepared pack does not match this game version.");
        }
        String problem = PackCheck.blocking(context, pack, game);
        if (problem == null) problem = PackCheck.shaders(directory, titleId);
        if (problem != null) throw new IOException(problem);
        if (!Boolean.TRUE.equals(PackCheck.code(context, pack, game))) {
            throw new IOException("The prepared game code could not be verified for this Peanuts build.");
        }
        return new Intent(context, GameActivity.class)
                .putExtra("title_id", titleId)
                .putExtra("name", pack.name)
                .putExtra("game", game.getPath())
                .putExtra("duet_game_path", path)
                .putExtra("pack", directory.getPath());
    }
}

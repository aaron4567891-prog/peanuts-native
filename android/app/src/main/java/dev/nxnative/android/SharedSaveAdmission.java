package dev.nxnative.android;

import java.io.IOException;
import java.util.Arrays;

/** A native process owns one immutable session, including failed initialization. Never replay recovery beside a live writer. */
final class SharedSaveAdmission<T> {
    interface Initialize<T> { T run() throws IOException; }
    private String[] identity;
    private T admitted;
    private IOException failure;

    synchronized T attach(String[] requested, Initialize<T> initialize) throws IOException {
        for (String field : requested) if (field == null || field.isEmpty()) throw new IOException("Missing native save-session identity.");
        if (identity != null) {
            if (!Arrays.equals(identity, requested)) throw new IOException("This native process already belongs to another save session.");
            if (failure != null) throw new IOException("Native save-session initialization previously failed.", failure);
            return admitted;
        }
        identity = requested.clone();
        try { admitted = initialize.run(); return admitted; }
        catch (IOException e) { failure = e; throw e; }
        catch (RuntimeException e) { failure = new IOException("Native save-session initialization failed.", e); throw failure; }
    }
}

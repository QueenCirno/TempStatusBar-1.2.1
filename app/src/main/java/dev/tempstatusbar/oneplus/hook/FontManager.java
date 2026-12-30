package dev.tempstatusbar.oneplus.hook;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import dev.tempstatusbar.oneplus.core.FontFingerprint;
import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Resolves the typeface used in SystemUI:
 * imported font cache → LSPosed remote file → module provider → system Consolas → bundled
 * Inconsolata → Typeface.MONOSPACE.
 * Runs on the settings worker thread only.
 */
final class FontManager {
    private static final String CACHE_IMPORTED = "temp_sb_imported.ttf";
    private static final String CACHE_BUILTIN = "temp_sb_builtin.ttf";

    private static final String[] SYSTEM_CONSOLAS = {
            "/system/fonts/Consolas.ttf",
            "/system/fonts/Consolas-Regular.ttf",
            "/system/fonts/consola.ttf",
            "/system/fonts/Consolas.ttc"
    };

    private final Context context;
    private final RemoteFileSource remoteFileSource;
    private final File dir;
    private Typeface builtin;
    private boolean builtinLogged;
    private boolean importedLogged;
    private boolean importedFetchFailureLogged;
    private boolean staleCacheLogged;

    FontManager(Context context, RemoteFileSource remoteFileSource) {
        Context base = context.getApplicationContext();
        if (base == null) {
            base = context;
        }
        Context device;
        try {
            device = base.createDeviceProtectedStorageContext();
        } catch (RuntimeException unsupported) {
            device = base;
        }
        this.context = device == null ? base : device;
        this.remoteFileSource = remoteFileSource;
        this.dir = this.context.getFilesDir();
        if (this.dir != null && !this.dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            this.dir.mkdirs();
        }
    }

    Typeface load(TempSettings settings, boolean providerReachable) {
        Typeface imported = loadImported(settings, providerReachable);
        if (imported != null) {
            return imported;
        }
        Typeface system = loadSystem();
        if (system != null) {
            return system;
        }
        return loadBuiltin(providerReachable);
    }

    private Typeface loadImported(TempSettings settings, boolean providerReachable) {
        String revision = settings.fontRev == null ? "" : settings.fontRev;
        if (revision.isEmpty()) {
            return null;
        }
        File cache = new File(dir, CACHE_IMPORTED);
        if (FontFingerprint.matches(cache, revision)) {
            Typeface typeface = create(cache);
            if (typeface != null) {
                if (!importedLogged) {
                    importedLogged = true;
                    Log.i(TempStatusBarContract.LOG_TAG, "Using imported font: " + revision);
                }
                return typeface;
            }
            // A file with the right fingerprint but unreadable content is corrupt; refetch below.
            //noinspection ResultOfMethodCallIgnored
            cache.delete();
        }
        // LSPosed remote files do not depend on the settings app process being alive. This is the
        // primary transport, especially after SystemUI is restarted. The provider is a fallback.
        File temp = new File(dir, CACHE_IMPORTED + ".part");
        Typeface fetched = fetchAndInstallImported(temp, cache, revision, true);
        if (fetched != null) {
            return fetched;
        }
        if (providerReachable) {
            fetched = fetchAndInstallImported(temp, cache, revision, false);
            if (fetched != null) {
                return fetched;
            }
        }
        // If no transport is currently reachable, an older imported font cache is a better match
        // for the user's intent than dropping to a different family.
        if (cache.isFile() && cache.length() > 0) {
            Typeface stale = create(cache);
            if (stale != null) {
                if (!staleCacheLogged) {
                    staleCacheLogged = true;
                    Log.w(TempStatusBarContract.LOG_TAG,
                            "Using cached imported font while the requested revision is unavailable");
                }
                return stale;
            }
        }
        if (!importedFetchFailureLogged) {
            importedFetchFailureLogged = true;
            Log.w(TempStatusBarContract.LOG_TAG,
                    "Imported font unavailable via LSPosed remote file/provider; using fallback font");
        }
        return null;
    }

    private Typeface fetchAndInstallImported(File temp, File cache, String revision,
                                             boolean useRemoteFile) {
        String source = useRemoteFile ? "LSPosed remote file" : "module provider";
        boolean fetched = useRemoteFile
                ? fetchRemote(TempStatusBarContract.REMOTE_FONT_IMPORTED, temp)
                : fetchProvider(TempStatusBarContract.FONT_URI, temp);
        if (!fetched) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return null;
        }
        if (!FontFingerprint.matches(temp, revision)) {
            Log.w(TempStatusBarContract.LOG_TAG,
                    "Imported font fingerprint from " + source + " does not match revision; trying next transport");
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return null;
        }
        if (!replace(temp, cache)) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
            return null;
        }
        Typeface typeface = create(cache);
        if (typeface == null) {
            //noinspection ResultOfMethodCallIgnored
            cache.delete();
            return null;
        }
        importedLogged = true;
        importedFetchFailureLogged = false;
        staleCacheLogged = false;
        Log.i(TempStatusBarContract.LOG_TAG,
                "Imported font ready via " + source + ": " + revision);
        return typeface;
    }

    private Typeface loadSystem() {
        for (String path : SYSTEM_CONSOLAS) {
            File file = new File(path);
            if (!file.isFile()) {
                continue;
            }
            Typeface typeface = create(file);
            if (typeface != null) {
                return typeface;
            }
        }
        return null;
    }

    private Typeface loadBuiltin(boolean providerReachable) {
        if (builtin != null) {
            return builtin;
        }
        File cache = new File(dir, CACHE_BUILTIN);
        if (!cache.isFile() || cache.length() == 0) {
            File temp = new File(dir, CACHE_BUILTIN + ".part");
            boolean fetched = fetchRemote(TempStatusBarContract.REMOTE_FONT_BUILTIN, temp);
            if (!fetched && providerReachable) {
                fetched = fetchProvider(TempStatusBarContract.BUILTIN_FONT_URI, temp);
            }
            if (fetched) {
                if (!replace(temp, cache)) {
                    //noinspection ResultOfMethodCallIgnored
                    temp.delete();
                }
            } else {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
        }
        if (cache.isFile() && cache.length() > 0) {
            Typeface typeface = create(cache);
            if (typeface != null) {
                builtin = typeface;
                if (!builtinLogged) {
                    builtinLogged = true;
                    Log.i(TempStatusBarContract.LOG_TAG, "Using bundled fallback font (Inconsolata)");
                }
                return builtin;
            }
            // Corrupt cache: drop it so a later refresh can fetch the bundled font again.
            //noinspection ResultOfMethodCallIgnored
            cache.delete();
        }
        if (!builtinLogged) {
            builtinLogged = true;
            Log.w(TempStatusBarContract.LOG_TAG,
                    "No bundled font cache yet; falling back to system monospace");
        }
        return Typeface.MONOSPACE;
    }

    private Typeface create(File file) {
        try {
            return Typeface.createFromFile(file);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private boolean fetchProvider(String uri, File target) {
        InputStream in = null;
        OutputStream out = null;
        try {
            in = context.getContentResolver().openInputStream(Uri.parse(uri));
            if (in == null) {
                return false;
            }
            out = new FileOutputStream(target);
            long total = copyLimited(in, out);
            out.flush();
            return total > 0;
        } catch (IOException | RuntimeException failed) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
        }
    }

    private boolean fetchRemote(String name, File target) {
        if (remoteFileSource == null) {
            return false;
        }
        ParcelFileDescriptor pfd = null;
        InputStream in = null;
        OutputStream out = null;
        try {
            pfd = remoteFileSource.open(name);
            if (pfd == null) {
                return false;
            }
            in = new ParcelFileDescriptor.AutoCloseInputStream(pfd);
            pfd = null; // the stream now owns the descriptor
            out = new FileOutputStream(target);
            long total = copyLimited(in, out);
            out.flush();
            return total > 0;
        } catch (Throwable failed) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (Throwable ignored) {
                    // Nothing could read from it.
                }
            }
        }
    }

    private static long copyLimited(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) >= 0) {
            if (read <= 0) {
                continue;
            }
            total += read;
            if (total > 16L * 1024 * 1024) {
                throw new IOException("font file too large");
            }
            out.write(buffer, 0, read);
        }
        return total;
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private static boolean replace(File source, File target) {
        if (source.renameTo(target)) {
            return true;
        }
        if (target.exists() && target.delete()) {
            return source.renameTo(target);
        }
        return false;
    }
}

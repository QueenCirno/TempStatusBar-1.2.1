package dev.tempstatusbar.oneplus.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Publishes the authoritative app preferences into libxposed remote preferences. SystemUI can read
 * that copy before the provider process is reachable (for example right after a reboot) and still
 * falls back to the module provider when the framework service is unavailable.
 */
public final class RemoteSettingsSync {
    private RemoteSettingsSync() {
    }

    public interface Listener {
        void onStatus(String summary, boolean serviceConnected, boolean remoteReady);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArraySet<Listener> LISTENERS = new CopyOnWriteArraySet<>();
    private static final Object LOCK = new Object();

    private static Context appContext;
    private static ExecutorService worker;
    private static volatile XposedService service;
    private static volatile SharedPreferences remote;
    private static volatile boolean serviceConnected;
    private static volatile boolean serviceBound;
    private static volatile boolean remoteReady;
    private static volatile String summary = "LSPosed 服务：正在连接…";

    public static void start(Context context) {
        synchronized (LOCK) {
            if (worker != null) {
                return;
            }
            Context app = context.getApplicationContext();
            appContext = app == null ? context : app;
            worker = Executors.newSingleThreadExecutor(r -> {
                Thread thread = new Thread(r, "TempStatusBar-settings-sync");
                thread.setDaemon(true);
                return thread;
            });
        }
        try {
            // libxposed permits exactly one process-wide listener; install it once.
            XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
                @Override
                public void onServiceBind(XposedService bound) {
                    handleBind(bound);
                }

                @Override
                public void onServiceDied(XposedService dead) {
                    handleDeath(dead);
                }
            });
        } catch (Throwable unavailable) {
            updateState("LSPosed 服务：不可用（消息通道回退到配置提供器）", false, false);
            return;
        }
        // XposedServiceHelper has no "bind failed" callback. Without a manager service the bind
        // simply never happens, so stop showing "connecting" after a short grace period.
        MAIN.postDelayed(() -> {
            if (!serviceBound) {
                updateState("LSPosed 服务：未连接（未检测到 LSPosed；请确认模块已启用并重启系统界面）",
                        false, false);
            }
        }, 4000L);
    }

    public static void addListener(Listener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
            MAIN.post(() -> listener.onStatus(summary, serviceConnected, remoteReady));
        }
    }

    public static void removeListener(Listener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static String getSummary() {
        return summary;
    }

    public static boolean isServiceConnected() {
        return serviceConnected;
    }

    public static boolean isRemoteReady() {
        return remoteReady;
    }

    /** Called after a local commit. The write itself runs on a background thread. */
    public static void publish(Context context, TempSettings settings) {
        if (settings == null) {
            return;
        }
        TempSettings snapshot = settings.copy();
        ExecutorService executor = worker;
        if (executor == null) {
            return;
        }
        try {
            executor.execute(() -> writeRemote(snapshot));
        } catch (RuntimeException rejected) {
            // The process is going away; the provider channel still has the authoritative data.
        }
    }

    /**
     * Pushes the current font files to LSPosed remote files. Call this before
     * {@link #publish(Context, TempSettings)} when the imported font changed: both operations use
     * the same single-thread worker, so the font arrives before SystemUI sees the new revision.
     */
    public static void publishFonts(Context context) {
        ExecutorService executor = worker;
        XposedService svc;
        SharedPreferences prefs;
        Context ctx;
        synchronized (LOCK) {
            svc = service;
            prefs = remote;
            ctx = appContext;
            if (ctx == null && context != null) {
                Context app = context.getApplicationContext();
                ctx = app == null ? context : app;
            }
        }
        if (executor == null || svc == null || prefs == null || ctx == null) {
            return;
        }
        final XposedService bound = svc;
        final Context app = ctx;
        try {
            executor.execute(() -> syncFontsNow(bound, app));
        } catch (RuntimeException rejected) {
            // Process is stopping; the provider channel remains available.
        }
    }

    private static void handleBind(XposedService bound) {
        if (bound == null) {
            return;
        }
        serviceBound = true;
        updateState("LSPosed 服务：正在读取框架能力…", true, false);
        ExecutorService executor = worker;
        if (executor == null) {
            return;
        }
        executor.execute(() -> {
            try {
                int api = bound.getApiVersion();
                String name = safe(bound.getFrameworkName(), "Xposed");
                String version = safe(bound.getFrameworkVersion(), "");
                long capabilities = bound.getFrameworkProperties();
                boolean supportsRemote = api >= 101
                        && (capabilities & XposedService.PROP_CAP_REMOTE) != 0;
                SharedPreferences prefs = supportsRemote
                        ? bound.getRemotePreferences(TempStatusBarContract.REMOTE_PREFS_GROUP) : null;
                synchronized (LOCK) {
                    service = bound;
                    remote = prefs;
                }
                String label = "LSPosed 服务：已连接 · " + name + " " + version + " (API " + api + ")";
                if (!supportsRemote) {
                    label = "LSPosed 服务：已连接，但此框架不支持远程偏好，仅使用配置提供器";
                }
                updateState(label, true, prefs != null);
                if (prefs != null) {
                    Context context = appContext;
                    if (context != null) {
                        // Font files first, then the preference snapshot that names them. SystemUI
                        // can then read the font through LSPosed even if the app process is not
                        // reachable after a SystemUI restart.
                        syncFontsNow(bound, context);
                        writeRemote(SettingsStore.read(context));
                    }
                }
            } catch (Throwable failed) {
                synchronized (LOCK) {
                    remote = null;
                }
                updateState("LSPosed 服务：连接失败，配置提供器仍可用", false, false);
            }
        });
    }

    private static void handleDeath(XposedService dead) {
        synchronized (LOCK) {
            if (dead != null && service != null && dead != service) {
                return;
            }
            service = null;
            remote = null;
        }
        updateState("LSPosed 服务：未连接（仍可通过配置提供器生效）", false, false);
    }

    private static boolean writeRemote(TempSettings snapshot) {
        SharedPreferences target;
        synchronized (LOCK) {
            target = remote;
        }
        if (target == null || snapshot == null) {
            return false;
        }
        try {
            SharedPreferences.Editor editor = target.edit();
            editor.clear();
            snapshot.copy().writeTo(editor);
            return editor.commit();
        } catch (Throwable failed) {
            return false;
        }
    }

    private static void syncFontsNow(XposedService svc, Context context) {
        try {
            File imported = FontStore.importedFile(context);
            if (imported.isFile() && imported.length() > 0) {
                if (writeRemoteFile(svc, TempStatusBarContract.REMOTE_FONT_IMPORTED, imported)) {
                    Log.i(TempStatusBarContract.LOG_TAG, "Imported font synced to LSPosed remote file");
                } else {
                    Log.w(TempStatusBarContract.LOG_TAG,
                            "Could not write imported font to LSPosed remote file; provider fallback remains");
                }
            } else {
                deleteRemoteFile(svc, TempStatusBarContract.REMOTE_FONT_IMPORTED);
            }
            if (FontStore.ensureBuiltinFile(context)) {
                File builtin = FontStore.builtinFile(context);
                if (builtin.isFile() && builtin.length() > 0) {
                    if (writeRemoteFile(svc, TempStatusBarContract.REMOTE_FONT_BUILTIN, builtin)) {
                        Log.i(TempStatusBarContract.LOG_TAG, "Built-in font synced to LSPosed remote file");
                    } else {
                        Log.w(TempStatusBarContract.LOG_TAG,
                                "Could not write built-in font to LSPosed remote file");
                    }
                }
            }
        } catch (Throwable failed) {
            Log.w(TempStatusBarContract.LOG_TAG,
                    "Could not sync fonts to LSPosed remote files; provider fallback remains", failed);
        }
    }

    private static boolean writeRemoteFile(XposedService svc, String name, File source) {
        if (svc == null || source == null || !source.isFile()) {
            return false;
        }
        ParcelFileDescriptor pfd = null;
        try {
            // openRemoteFile may keep existing bytes; remove first so a smaller replacement font
            // can never be followed by stale trailing data.
            try {
                svc.deleteRemoteFile(name);
            } catch (Throwable ignored) {
                // Missing files are normal on first sync.
            }
            pfd = svc.openRemoteFile(name);
            if (pfd == null) {
                return false;
            }
            try (InputStream in = new FileInputStream(source);
                 ParcelFileDescriptor.AutoCloseOutputStream out =
                         new ParcelFileDescriptor.AutoCloseOutputStream(pfd)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    if (read > 0) {
                        out.write(buffer, 0, read);
                    }
                }
                out.flush();
            }
            return true;
        } catch (Throwable failed) {
            return false;
        } finally {
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (Throwable ignored) {
                    // Already closed by AutoCloseOutputStream on success.
                }
            }
        }
    }

    private static void deleteRemoteFile(XposedService svc, String name) {
        if (svc == null) {
            return;
        }
        try {
            svc.deleteRemoteFile(name);
        } catch (Throwable ignored) {
            // Missing file or older framework; provider fallback still applies.
        }
    }

    private static void updateState(String nextSummary, boolean connected, boolean remoteAvailable) {
        summary = nextSummary;
        serviceConnected = connected;
        remoteReady = remoteAvailable;
        MAIN.post(() -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.onStatus(nextSummary, connected, remoteAvailable);
                } catch (RuntimeException ignored) {
                    // A UI callback must never break the settings pipeline.
                }
            }
        });
    }

    private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}

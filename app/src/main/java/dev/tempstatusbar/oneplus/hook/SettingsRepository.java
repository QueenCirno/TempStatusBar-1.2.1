package dev.tempstatusbar.oneplus.hook;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;

import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Aggregates settings from two independent channels:
 *  1. libxposed remote preferences (written by the settings app through LSPosed, good at boot)
 *  2. the module's ContentProvider (authoritative, available whenever the app process starts)
 * The higher revision wins. A ContentObserver makes live edits appear immediately.
 */
final class SettingsRepository {
    interface Listener {
        void onSettings(TempSettings settings, Typeface baseTypeface);
    }

    private final ContentResolver resolver;
    private final Supplier<SharedPreferences> remoteSource;
    private final Handler mainHandler;
    private final Listener listener;
    private final FontManager fontManager;
    private final ExecutorService worker;
    private final AtomicBoolean refreshScheduled = new AtomicBoolean(false);

    private volatile SharedPreferences remotePrefs;
    private volatile boolean started;
    private boolean providerObserverRegistered;
    private boolean remoteObserved;
    private boolean providerFailureLogged;
    private boolean noSourceLogged;
    private String lastDeliveredKey;

    private final SharedPreferences.OnSharedPreferenceChangeListener remoteListener =
            (prefs, key) -> {
                if (key == null || TempStatusBarContract.KEY_REVISION.equals(key)
                        || TempStatusBarContract.KEY_FONT_REV.equals(key)) {
                    requestRefresh();
                }
            };

    private final ContentObserver providerObserver;

    SettingsRepository(Context context, Supplier<SharedPreferences> remoteSource,
                       RemoteFileSource remoteFileSource, Handler mainHandler, Listener listener) {
        Context base = context.getApplicationContext();
        if (base == null) {
            base = context;
        }
        this.resolver = base.getContentResolver();
        this.remoteSource = remoteSource;
        this.mainHandler = mainHandler;
        this.listener = listener;
        this.fontManager = new FontManager(base, remoteFileSource);
        this.providerObserver = new ContentObserver(mainHandler) {
            @Override
            public void onChange(boolean selfChange) {
                requestRefresh();
            }

            @Override
            public void onChange(boolean selfChange, Uri uri) {
                requestRefresh();
            }
        };
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TempStatusBar-settings");
            thread.setDaemon(true);
            return thread;
        });
    }

    void start() {
        if (started) {
            return;
        }
        started = true;
        worker.execute(() -> {
            ensureRemoteRegistered();
            registerProviderObserver();
            requestRefresh();
        });
    }

    private void requestRefresh() {
        if (refreshScheduled.compareAndSet(false, true)) {
            try {
                worker.execute(() -> {
                    refreshScheduled.set(false);
                    performRefresh();
                });
            } catch (RuntimeException rejected) {
                refreshScheduled.set(false);
            }
        }
    }

    private void ensureRemoteRegistered() {
        if (remotePrefs != null || remoteSource == null) {
            return;
        }
        try {
            SharedPreferences prefs = remoteSource.get();
            if (prefs == null) {
                return;
            }
            if (!remoteObserved) {
                prefs.registerOnSharedPreferenceChangeListener(remoteListener);
                remoteObserved = true;
            }
            remotePrefs = prefs;
        } catch (Throwable unavailable) {
            // Older frameworks or a temporarily unavailable daemon: provider remains active.
            remotePrefs = null;
        }
    }

    private void registerProviderObserver() {
        if (providerObserverRegistered) {
            return;
        }
        try {
            resolver.registerContentObserver(Uri.parse(TempStatusBarContract.CONTENT_URI),
                    false, providerObserver);
            providerObserverRegistered = true;
        } catch (RuntimeException unavailable) {
            if (!providerFailureLogged) {
                providerFailureLogged = true;
                log("Could not register settings observer", unavailable);
            }
        }
    }

    private void performRefresh() {
        ensureRemoteRegistered();

        boolean hasRemote = false;
        TempSettings remote = null;
        try {
            SharedPreferences prefs = remotePrefs;
            if (prefs != null) {
                Map<String, ?> all = prefs.getAll();
                if (all != null && !all.isEmpty()) {
                    remote = TempSettings.from(prefs);
                    hasRemote = all.containsKey(TempStatusBarContract.KEY_REVISION);
                }
            }
        } catch (Throwable unavailable) {
            hasRemote = false;
            remote = null;
        }

        boolean hasProvider = false;
        TempSettings provider = null;
        try {
            Bundle bundle = resolver.call(Uri.parse(TempStatusBarContract.CONTENT_URI),
                    TempStatusBarContract.METHOD_GET_SETTINGS, null, null);
            if (bundle != null && bundle.containsKey(TempStatusBarContract.KEY_REVISION)) {
                provider = TempSettings.fromBundle(bundle);
                hasProvider = true;
            }
        } catch (Throwable unavailable) {
            if (!providerFailureLogged) {
                providerFailureLogged = true;
                log("Settings provider unavailable; remote preferences remain in use", unavailable);
            }
        }

        if (!hasRemote && !hasProvider) {
            if (!noSourceLogged) {
                noSourceLogged = true;
                Log.w(TempStatusBarContract.LOG_TAG,
                        "No settings source available yet; keeping current configuration");
            }
            return;
        }
        if (hasProvider) {
            // Provider reaching the app is normal after the first successful call.
            noSourceLogged = false;
        }

        TempSettings chosen;
        String source;
        if (hasProvider && (!hasRemote || provider.revision >= remote.revision)) {
            chosen = provider;
            source = "provider";
        } else {
            chosen = remote;
            source = "remote-prefs";
        }
        chosen = chosen.copy();
        chosen.normalize();

        Typeface baseTypeface;
        try {
            baseTypeface = fontManager.load(chosen, hasProvider);
        } catch (Throwable failed) {
            baseTypeface = Typeface.MONOSPACE;
            log("Could not resolve the configured font", failed);
        }
        if (baseTypeface == null) {
            baseTypeface = Typeface.MONOSPACE;
        }

        String key = chosen.toString() + "|" + System.identityHashCode(baseTypeface);
        if (key.equals(lastDeliveredKey)) {
            return;
        }
        lastDeliveredKey = key;
        Log.i(TempStatusBarContract.LOG_TAG,
                "Settings update: source=" + source + ", revision=" + chosen.revision
                        + ", layout=" + chosen.layout + ", placement=" + chosen.placement
                        + ", font=" + (chosen.fontRev == null || chosen.fontRev.isEmpty()
                        ? "default" : "imported"));
        final TempSettings delivered = chosen;
        final Typeface deliveredTypeface = baseTypeface;
        mainHandler.post(() -> {
            try {
                listener.onSettings(delivered.copy(), deliveredTypeface);
            } catch (RuntimeException failed) {
                log("Settings listener failed", failed);
            }
        });
    }

    private static void log(String message, Throwable error) {
        Log.w(TempStatusBarContract.LOG_TAG, message, error);
    }
}

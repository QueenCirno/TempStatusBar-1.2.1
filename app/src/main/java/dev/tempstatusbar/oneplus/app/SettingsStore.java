package dev.tempstatusbar.oneplus.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

/** App-side durable settings storage (device-protected so boot-time readers can use it). */
public final class SettingsStore {
    private SettingsStore() {
    }

    public static SharedPreferences prefs(Context context) {
        return FontStore.protectedContext(context)
                .getSharedPreferences(TempStatusBarContract.LOCAL_PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static TempSettings read(Context context) {
        TempSettings settings = TempSettings.from(prefs(context));
        if (settings.revision == 0L) {
            settings.revision = System.currentTimeMillis();
        }
        return settings;
    }

    /** Ensures that the provider can always serve a complete snapshot. */
    public static synchronized TempSettings ensureInitialized(Context context) {
        SharedPreferences prefs = prefs(context);
        if (!prefs.contains(TempStatusBarContract.KEY_REVISION)) {
            TempSettings defaults = new TempSettings();
            defaults.revision = System.currentTimeMillis();
            prefs.edit().putLong(TempStatusBarContract.KEY_REVISION, defaults.revision)
                    .commit();
        }
        return read(context);
    }

    public static long nextRevision(long previous) {
        return Math.max(System.currentTimeMillis(), previous + 1L);
    }

    /** Writes the complete snapshot and advances its revision. */
    public static TempSettings commit(Context context, TempSettings settings) {
        TempSettings next = settings.copy();
        next.revision = nextRevision(Math.max(next.revision, prefs(context)
                .getLong(TempStatusBarContract.KEY_REVISION, 0L)));
        next.normalize();
        SharedPreferences.Editor editor = prefs(context).edit();
        next.writeTo(editor);
        editor.commit();
        return next;
    }

    /**
     * Commits locally, then wakes SystemUI through both channels: the provider ContentObserver
     * and (when LSPosed's service is available) the remote preferences change listener.
     */
    public static TempSettings publish(Context context, TempSettings settings) {
        TempSettings committed = commit(context, settings);
        try {
            context.getContentResolver().notifyChange(
                    Uri.parse(TempStatusBarContract.CONTENT_URI), null);
        } catch (RuntimeException failed) {
            Log.w(TempStatusBarContract.LOG_TAG, "Could not notify the settings provider", failed);
        }
        RemoteSettingsSync.publish(context, committed);
        return committed;
    }
}

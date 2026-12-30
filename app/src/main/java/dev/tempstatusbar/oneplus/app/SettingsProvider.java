package dev.tempstatusbar.oneplus.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;

import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Small read-only bridge for SystemUI: a settings snapshot Bundle and the current font file.
 * Writes never go through this provider, so exposing it does not expose a mutation surface.
 */
public final class SettingsProvider extends ContentProvider {
    @Override
    public boolean onCreate() {
        Context context = getContext();
        if (context != null) {
            SettingsStore.ensureInitialized(context);
        }
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (TempStatusBarContract.METHOD_GET_SETTINGS.equals(method)) {
            enforceAllowedReader();
            Context context = getContext();
            if (context == null) {
                return null;
            }
            TempSettings settings = SettingsStore.read(context);
            return settings.toBundle();
        }
        return super.call(method, arg, extras);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        // Fonts are not sensitive, and a cross-process SystemUI client may reach this endpoint with
        // an unexpected calling identity after an OEM SystemUI restart. Keep the font bridge
        // readable regardless of caller UID so imported fonts never depend on a UID check.
        if (mode != null && !"r".equals(mode)) {
            throw new SecurityException("read-only provider");
        }
        Context context = getContext();
        if (context == null) {
            throw new FileNotFoundException("no context");
        }
        String path = uri == null ? "" : uri.getPath();
        File file;
        if ("/builtin-font".equals(path)) {
            if (!FontStore.ensureBuiltinFile(context)) {
                throw new FileNotFoundException("builtin font unavailable");
            }
            file = FontStore.builtinFile(context);
        } else if ("/font".equals(path)) {
            File imported = FontStore.importedFile(context);
            if (imported.isFile()) {
                file = imported;
            } else {
                if (!FontStore.ensureBuiltinFile(context)) {
                    throw new FileNotFoundException("font unavailable");
                }
                file = FontStore.builtinFile(context);
            }
        } else {
            throw new FileNotFoundException("unknown path");
        }
        if (!file.isFile()) {
            throw new FileNotFoundException("font file missing");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "font/ttf";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
                        String sortOrder) {
        return null;
    }

    @Override
    public String[] getStreamTypes(Uri uri, String mimeTypeFilter) {
        return new String[]{"font/ttf", "font/otf", "application/octet-stream"};
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only provider");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only provider");
    }

    private void enforceAllowedReader() {
        int uid = Binder.getCallingUid();
        if (uid == Process.SYSTEM_UID || uid == Process.ROOT_UID || uid == Process.myUid()) {
            return;
        }
        // Allow the shell UID for adb-based diagnostics only. Reading settings and fonts is not
        // privileged data, but arbitrary third-party apps are still rejected.
        if (uid == 2000) {
            return;
        }
        throw new SecurityException("caller uid " + uid + " is not allowed");
    }
}

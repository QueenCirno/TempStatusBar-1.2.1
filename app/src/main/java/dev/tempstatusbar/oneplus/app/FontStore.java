package dev.tempstatusbar.oneplus.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.net.Uri;

import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * App-side font storage. Consolas itself is proprietary and is never redistributed; the user can
 * import their own licensed .ttf/.otf. A Consolas-style open font (Inconsolata, SIL OFL 1.1) is
 * bundled as a fallback so the module looks right before any import.
 */
public final class FontStore {
    private FontStore() {
    }

    private static final String ASSET_FONT = "fonts/Inconsolata.ttf";
    private static final String IMPORTED_FILE = "imported_font.ttf";
    private static final String BUILTIN_FILE = "builtin_font.ttf";

    private static final String[] SYSTEM_CONSOLAS = {
            "/system/fonts/Consolas.ttf",
            "/system/fonts/Consolas-Regular.ttf",
            "/system/fonts/consola.ttf",
            "/system/fonts/Consolas.ttc"
    };

    public static final String LABEL_IMPORTED = "已导入字体";
    public static final String LABEL_SYSTEM = "系统 Consolas";
    public static final String LABEL_BUILTIN = "内置 Inconsolata";

    public static final class BaseFont {
        public final Typeface typeface;
        public final String label;

        BaseFont(Typeface typeface, String label) {
            this.typeface = typeface;
            this.label = label;
        }
    }

    public static final class ImportResult {
        public final boolean ok;
        public final String revision;
        public final String name;
        public final String message;

        ImportResult(boolean ok, String revision, String name, String message) {
            this.ok = ok;
            this.revision = revision;
            this.name = name;
            this.message = message;
        }
    }

    public static Context protectedContext(Context context) {
        Context app = context.getApplicationContext();
        return (app == null ? context : app).createDeviceProtectedStorageContext();
    }

    public static File filesDir(Context context) {
        return protectedContext(context).getFilesDir();
    }

    public static File importedFile(Context context) {
        return new File(filesDir(context), IMPORTED_FILE);
    }

    public static File builtinFile(Context context) {
        return new File(filesDir(context), BUILTIN_FILE);
    }

    /** Copies the bundled Inconsolata file out of the APK so the provider can serve a plain file. */
    public static synchronized boolean ensureBuiltinFile(Context context) {
        File target = builtinFile(context);
        try {
            AssetManager assets = protectedContext(context).getAssets();
            long assetLength = -1;
            try (android.content.res.AssetFileDescriptor fd = assets.openFd(ASSET_FONT)) {
                assetLength = fd.getLength();
            } catch (IOException ignored) {
                // Compressed assets have no length; fall back to copying whenever the target is absent.
            }
            if (target.isFile() && target.length() > 0 && (assetLength < 0 || target.length() == assetLength)) {
                return true;
            }
            File temp = new File(filesDir(context), BUILTIN_FILE + ".part");
            try (InputStream in = assets.open(ASSET_FONT);
                 OutputStream out = new FileOutputStream(temp)) {
                copy(in, out);
            }
            if (!temp.renameTo(target)) {
                // Some filesystems refuse to replace an existing file in one step.
                if (target.exists() && !target.delete()) {
                    temp.delete();
                    return false;
                }
                if (!temp.renameTo(target)) {
                    temp.delete();
                    return false;
                }
            }
            return true;
        } catch (IOException | RuntimeException failed) {
            return false;
        }
    }

    public static boolean hasSystemConsolas() {
        for (String path : SYSTEM_CONSOLAS) {
            if (new File(path).isFile()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Order: imported font (if its fingerprint is still set) → system Consolas → bundled
     * Inconsolata. This method is also used by the preview, but never by SystemUI code.
     */
    public static BaseFont loadBaseFont(Context context, TempSettings settings) {
        if (settings != null && settings.fontRev != null && !settings.fontRev.isEmpty()) {
            File imported = importedFile(context);
            if (imported.isFile()) {
                Typeface typeface = createFromFile(imported);
                if (typeface != null) {
                    String name = settings.fontName == null || settings.fontName.isEmpty()
                            ? "已导入字体" : settings.fontName;
                    return new BaseFont(typeface, LABEL_IMPORTED + " · " + name);
                }
            }
        }
        Typeface system = loadSystemConsolas();
        if (system != null) {
            return new BaseFont(system, LABEL_SYSTEM);
        }
        if (ensureBuiltinFile(context)) {
            Typeface builtin = createFromFile(builtinFile(context));
            if (builtin != null) {
                return new BaseFont(builtin, LABEL_BUILTIN);
            }
        }
        return new BaseFont(Typeface.MONOSPACE, "系统等宽字体");
    }

    public static Typeface loadSystemConsolas() {
        for (String path : SYSTEM_CONSOLAS) {
            File file = new File(path);
            if (file.isFile()) {
                Typeface typeface = createFromFile(file);
                if (typeface != null) {
                    return typeface;
                }
            }
        }
        return null;
    }

    public static Typeface createFromFile(File file) {
        try {
            // Typeface.createFromFile can return null or throw for malformed fonts.
            return Typeface.createFromFile(file);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    /** Copies the picked document into private, device-protected storage and validates it. */
    public static ImportResult importFont(Context context, Uri uri, String displayName) {
        if (uri == null) {
            return new ImportResult(false, "", "", "没有选择文件");
        }
        File temp = new File(filesDir(context), IMPORTED_FILE + ".part");
        try {
            try (InputStream in = protectedContext(context).getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(temp)) {
                if (in == null) {
                    return new ImportResult(false, "", "", "无法读取所选文件");
                }
                long copied = copyLimited(in, out, 16L * 1024 * 1024);
                if (copied <= 0) {
                    return new ImportResult(false, "", "", "字体文件为空");
                }
            }
            Typeface probe = createFromFile(temp);
            if (probe == null) {
                temp.delete();
                return new ImportResult(false, "", "", "不是有效的 TTF / OTF 字体");
            }
            String revision = fingerprint(temp);
            File target = importedFile(context);
            if (!temp.renameTo(target)) {
                if (target.exists() && !target.delete()) {
                    temp.delete();
                    return new ImportResult(false, "", "", "无法保存字体文件");
                }
                if (!temp.renameTo(target)) {
                    temp.delete();
                    return new ImportResult(false, "", "", "无法保存字体文件");
                }
            }
            String cleanName = cleanName(displayName, uri);
            return new ImportResult(true, revision, cleanName, "字体已导入");
        } catch (IOException | RuntimeException failed) {
            temp.delete();
            return new ImportResult(false, "", "", "导入失败：" + safeMessage(failed));
        }
    }

    public static void removeImported(Context context) {
        File file = importedFile(context);
        if (file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
        File temp = new File(filesDir(context), IMPORTED_FILE + ".part");
        if (temp.exists()) {
            //noinspection ResultOfMethodCallIgnored
            temp.delete();
        }
    }

    public static String fingerprint(File file) throws IOException {
        return dev.tempstatusbar.oneplus.core.FontFingerprint.of(file);
    }

    private static String cleanName(String displayName, Uri uri) {
        String name = displayName;
        if (name == null || name.trim().isEmpty()) {
            name = uri.getLastPathSegment();
        }
        if (name == null) {
            name = "字体";
        }
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.trim();
        if (name.length() > 48) {
            name = name.substring(0, 48);
        }
        return name;
    }

    private static String safeMessage(Throwable failed) {
        String message = failed.getMessage();
        return message == null || message.trim().isEmpty()
                ? failed.getClass().getSimpleName() : message;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            if (read > 0) {
                out.write(buffer, 0, read);
            }
        }
    }

    private static long copyLimited(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) >= 0) {
            if (read <= 0) {
                continue;
            }
            total += read;
            if (total > limit) {
                throw new IOException("字体文件超过 16 MB");
            }
            out.write(buffer, 0, read);
        }
        return total;
    }
}

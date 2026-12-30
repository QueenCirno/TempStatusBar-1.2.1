package dev.tempstatusbar.oneplus.app;

import android.app.Application;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class TempStatusBarApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        SettingsStore.ensureInitialized(this);
        RemoteSettingsSync.start(this);
        // Materialise the bundled fallback font once; the provider can then serve a plain file.
        ExecutorService boot = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "TempStatusBar-font-boot");
            thread.setDaemon(true);
            return thread;
        });
        boot.execute(() -> FontStore.ensureBuiltinFile(this));
        boot.shutdown();
    }
}

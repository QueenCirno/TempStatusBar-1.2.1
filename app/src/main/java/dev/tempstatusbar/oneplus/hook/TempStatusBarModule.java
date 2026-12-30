package dev.tempstatusbar.oneplus.hook;

import android.util.Log;

import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * libxposed (API 101+) module entry. LSPosed only needs to scope this module to
 * {@code com.android.systemui}; the settings app is never hooked.
 */
public final class TempStatusBarModule extends XposedModule {
    private boolean installed;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        try {
            log(Log.INFO, TempStatusBarContract.LOG_TAG,
                    "Module loaded · " + getFrameworkName() + " " + getFrameworkVersion()
                            + " · API " + getApiVersion());
        } catch (Throwable ignored) {
            // Some LSPosed builds drop logs emitted before package loading; logcat is authoritative.
        }
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        installIfTarget(param.getPackageName(), param.getDefaultClassLoader());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        installIfTarget(param.getPackageName(), param.getClassLoader());
    }

    private synchronized void installIfTarget(String packageName, ClassLoader classLoader) {
        if (installed || classLoader == null
                || !TempStatusBarContract.SYSTEM_UI_PACKAGE.equals(packageName)) {
            return;
        }
        try {
            installed = StatusBarHooks.install(this, classLoader);
        } catch (Throwable failed) {
            Log.e(TempStatusBarContract.LOG_TAG, "SystemUI hook installation failed", failed);
            try {
                log(Log.ERROR, TempStatusBarContract.LOG_TAG, "SystemUI hook installation failed", failed);
            } catch (Throwable ignored) {
                // logged to logcat above
            }
        }
    }
}

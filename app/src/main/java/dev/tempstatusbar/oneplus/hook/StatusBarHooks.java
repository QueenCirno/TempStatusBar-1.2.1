package dev.tempstatusbar.oneplus.hook;

import android.util.Log;
import android.view.View;

import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Constructor;

/** Installs lightweight constructor observers; anchors are resolved later from the live view tree. */
final class StatusBarHooks {
    private StatusBarHooks() {
    }

    static boolean install(XposedModule module, ClassLoader loader) {
        StatusBarInjector.setRemoteSource(
                () -> module.getRemotePreferences(TempStatusBarContract.REMOTE_PREFS_GROUP),
                name -> module.openRemoteFile(name));
        int hooked = hookConstructors(module, loader,
                "com.android.systemui.statusbar.phone.PhoneStatusBarView");
        if (hooked > 0) {
            // The real collapsed bar is reachable through PhoneStatusBarView. Do not also track
            // StatusBarWindowView: its tree contains the quick-settings "fake" bars with similar
            // ids, and a window-root fallback would risk injecting into that mirror copy.
            Log.i(TempStatusBarContract.LOG_TAG,
                    "Installed " + hooked + " PhoneStatusBarView constructor hook(s)");
            moduleLog(module, Log.INFO,
                    "Installed " + hooked + " PhoneStatusBarView constructor hook(s)");
            return true;
        }
        // Only when the canonical class is absent (an unknown future ROM) fall back to the
        // status-bar window.
        hooked += hookConstructors(module, loader,
                "com.android.systemui.statusbar.window.StatusBarWindowView");
        hooked += hookConstructors(module, loader,
                "com.android.systemui.statusbar.phone.StatusBarWindowView");
        if (hooked == 0) {
            Log.e(TempStatusBarContract.LOG_TAG,
                    "No known status bar root class was found in SystemUI; module inactive");
            moduleLog(module, Log.ERROR, "No known status bar root class found");
            return false;
        }
        Log.i(TempStatusBarContract.LOG_TAG,
                "PhoneStatusBarView missing; installed " + hooked + " window-root fallback hook(s)");
        moduleLog(module, Log.INFO,
                "PhoneStatusBarView missing; installed " + hooked + " window-root fallback hook(s)");
        return true;
    }

    private static int hookConstructors(XposedModule module, ClassLoader loader, String className) {
        Class<?> type;
        try {
            type = Class.forName(className, false, loader);
        } catch (ClassNotFoundException | LinkageError absent) {
            return 0;
        }
        int count = 0;
        Constructor<?>[] constructors;
        try {
            constructors = type.getDeclaredConstructors();
        } catch (RuntimeException | LinkageError unavailable) {
            Log.w(TempStatusBarContract.LOG_TAG, "Could not inspect constructors of " + className,
                    unavailable);
            return 0;
        }
        for (Constructor<?> constructor : constructors) {
            try {
                module.hook(constructor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            try {
                                Object self = chain.getThisObject();
                                if (self instanceof View) {
                                    StatusBarInjector.onPotentialRoot((View) self);
                                }
                            } catch (Throwable failed) {
                                Log.w(TempStatusBarContract.LOG_TAG,
                                        "Status bar constructor observer failed", failed);
                            }
                            return result;
                        });
                count++;
            } catch (Throwable failed) {
                Log.w(TempStatusBarContract.LOG_TAG,
                        "Could not hook a constructor of " + className, failed);
            }
        }
        return count;
    }

    private static void moduleLog(XposedModule module, int priority, String message) {
        try {
            module.log(priority, TempStatusBarContract.LOG_TAG, message);
        } catch (Throwable ignored) {
            // Framework logs are best-effort; logcat already has the message.
        }
    }
}

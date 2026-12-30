package dev.tempstatusbar.oneplus.hook;

import android.os.ParcelFileDescriptor;

import java.io.FileNotFoundException;

/**
 * Opens a libxposed remote file. Implemented by the module entry with XposedModule.openRemoteFile;
 * kept as an interface so nothing below the entry point needs a compile-time libxposed dependency.
 */
interface RemoteFileSource {
    ParcelFileDescriptor open(String name) throws FileNotFoundException;
}

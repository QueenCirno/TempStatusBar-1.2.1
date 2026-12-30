package dev.tempstatusbar.oneplus.hook;

import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import dev.tempstatusbar.oneplus.R;
import dev.tempstatusbar.oneplus.app.FontStore;
import dev.tempstatusbar.oneplus.app.SettingsStore;
import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Debug-only harness that calls the production injection code with a synthetic status bar whose
 * view ids match the real SystemUI layout. It lets us verify anchoring, view physics, color
 * following and provider-driven live updates without needing LSPosed inside the emulator.
 */
public final class InjectionHarnessActivity extends AppCompatActivity {
    private View mockBar;
    private TextView clock;
    private TextView signal;
    private TextView battery;
    private boolean light;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_injection_harness);
        mockBar = findViewById(R.id.harness_status_bar);
        clock = findViewById(R.id.clock);
        signal = findViewById(R.id.harness_signal);
        battery = findViewById(R.id.harness_battery);
        MaterialButton toggle = findViewById(R.id.btnToggleHarnessColors);
        toggle.setOnClickListener(v -> toggleColors());
        MaterialButton togglePlacement = findViewById(R.id.btnHarnessTogglePlacement);
        togglePlacement.setOnClickListener(v -> togglePlacement());
        MaterialButton toggleAlignment = findViewById(R.id.btnHarnessToggleAlignment);
        toggleAlignment.setOnClickListener(v -> toggleAlignment());

        // No XposedModule is present in this process; the provider channel alone drives settings.
        boolean fakeRemoteFonts = getIntent() != null
                && getIntent().getBooleanExtra("fake_remote_font", false);
        RemoteFileSource fakeRemote = null;
        if (fakeRemoteFonts) {
            // Debug-only simulation of XposedModule.openRemoteFile using the app's own files, so
            // FontManager's remote-file transport can be exercised without installing LSPosed.
            fakeRemote = name -> {
                File source;
                if (TempStatusBarContract.REMOTE_FONT_IMPORTED.equals(name)) {
                    source = FontStore.importedFile(InjectionHarnessActivity.this);
                } else if (TempStatusBarContract.REMOTE_FONT_BUILTIN.equals(name)) {
                    if (!FontStore.ensureBuiltinFile(InjectionHarnessActivity.this)) {
                        throw new FileNotFoundException(name);
                    }
                    source = FontStore.builtinFile(InjectionHarnessActivity.this);
                } else {
                    throw new FileNotFoundException(name);
                }
                if (!source.isFile()) {
                    throw new FileNotFoundException(name);
                }
                return ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY);
            };
        }
        StatusBarInjector.setRemoteSource(null, fakeRemote);
        StatusBarInjector.onPotentialRoot(mockBar);
    }

    private void togglePlacement() {
        TempSettings next = SettingsStore.read(this);
        next.placement = next.placement == TempSettings.Placement.LEFT
                ? TempSettings.Placement.RIGHT : TempSettings.Placement.LEFT;
        SettingsStore.publish(this, next);
    }

    private void toggleAlignment() {
        TempSettings next = SettingsStore.read(this);
        next.alignment = next.alignment == TempSettings.Alignment.LEFT
                ? TempSettings.Alignment.RIGHT : TempSettings.Alignment.LEFT;
        SettingsStore.publish(this, next);
    }

    private void toggleColors() {
        light = !light;
        int bar = light ? 0xFFF2F4F8 : 0xFF15171C;
        int foreground = light ? 0xFF15171C : 0xFFFFFFFF;
        mockBar.setBackground(new ColorDrawable(bar));
        clock.setTextColor(foreground);
        signal.setTextColor(foreground);
        battery.setTextColor(foreground);
    }
}

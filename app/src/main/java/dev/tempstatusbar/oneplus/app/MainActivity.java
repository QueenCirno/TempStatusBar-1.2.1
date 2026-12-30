package dev.tempstatusbar.oneplus.app;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;

import dev.tempstatusbar.oneplus.R;
import dev.tempstatusbar.oneplus.core.TempBlockView;
import dev.tempstatusbar.oneplus.core.TempSettings;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

public final class MainActivity extends AppCompatActivity {
    private static final float PREVIEW_CPU_C = 45.0f;
    private static final float PREVIEW_BATTERY_C = 37.0f;
    private static final long COMMIT_DEBOUNCE_MS = 110L;

    private MaterialSwitch switchEnabled;
    private MaterialSwitch switchShowUnit;
    private MaterialSwitch switchShowLabels;
    private MaterialButtonToggleGroup groupLayout;
    private MaterialButtonToggleGroup groupOrder;
    private MaterialButtonToggleGroup groupUnit;
    private MaterialButtonToggleGroup groupPosition;
    private MaterialButtonToggleGroup groupAlignment;
    private MaterialButton btnSingle;
    private MaterialButton btnDouble;
    private MaterialButton btnOrderFirst;
    private MaterialButton btnOrderSecond;
    private MaterialButton btnImportFont;
    private MaterialButton btnResetFont;
    private MaterialButton btnResetAll;
    private Slider sliderWidth;
    private Slider sliderSize;
    private Slider sliderWeight;
    private Slider sliderLineSpacing;
    private TextView widthValue;
    private TextView sizeValue;
    private TextView weightValue;
    private TextView lineSpacingLabel;
    private TextView lineSpacingValue;
    private TextView lineSpacingHint;
    private TextView fontSummary;
    private TextView orderLabel;
    private TextView serviceStatus;
    private TextView footer;
    private LinearLayout previewContainer;

    private TempSettings settings;
    private Typeface baseTypeface = Typeface.MONOSPACE;
    private String baseFontLabel = "";
    private boolean updatingUi;
    private boolean dirty;
    private boolean importing;

    private PreviewStrip darkPreview;
    private PreviewStrip lightPreview;
    private TempSettings.Placement previewPlacement;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "TempStatusBar-ui-io");
        thread.setDaemon(true);
        return thread;
    });
    private final Runnable commitRunnable = this::commitNow;
    private RemoteSettingsSync.Listener serviceListener;
    private ActivityResultLauncher<Intent> fontPicker;

    private static final class PreviewStrip {
        LinearLayout row;
        TempBlockView block;
        TextView disabled;
        ImageView signal;
        ImageView battery;
        int textColor;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bindViews();
        registerFontPicker();
        setupListeners();

        settings = SettingsStore.read(this);
        FontStore.BaseFont base = FontStore.loadBaseFont(this, settings);
        baseTypeface = base.typeface;
        baseFontLabel = base.label;

        serviceListener = (summary, connected, remoteReady) -> {
            if (!isFinishing() && !isDestroyed()) {
                serviceStatus.setText(summary);
            }
        };
        serviceStatus.setText(RemoteSettingsSync.getSummary());
        footer.setText(getString(R.string.footer_format, "1.2.1"));

        syncControlsFromSettings();
        rebuildPreview();
    }

    @Override
    protected void onStart() {
        super.onStart();
        RemoteSettingsSync.addListener(serviceListener);
    }

    @Override
    protected void onStop() {
        RemoteSettingsSync.removeListener(serviceListener);
        commitNow();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(commitRunnable);
        io.shutdown();
        super.onDestroy();
    }

    private void bindViews() {
        switchEnabled = findViewById(R.id.switchEnabled);
        switchShowUnit = findViewById(R.id.switchShowUnit);
        switchShowLabels = findViewById(R.id.switchShowLabels);
        groupLayout = findViewById(R.id.groupLayout);
        groupOrder = findViewById(R.id.groupOrder);
        groupUnit = findViewById(R.id.groupUnit);
        groupPosition = findViewById(R.id.groupPosition);
        groupAlignment = findViewById(R.id.groupAlignment);
        btnSingle = findViewById(R.id.btnSingle);
        btnDouble = findViewById(R.id.btnDouble);
        btnOrderFirst = findViewById(R.id.btnOrderFirst);
        btnOrderSecond = findViewById(R.id.btnOrderSecond);
        btnImportFont = findViewById(R.id.btnImportFont);
        btnResetFont = findViewById(R.id.btnResetFont);
        btnResetAll = findViewById(R.id.btnResetAll);
        sliderWidth = findViewById(R.id.sliderWidth);
        sliderSize = findViewById(R.id.sliderSize);
        sliderWeight = findViewById(R.id.sliderWeight);
        sliderLineSpacing = findViewById(R.id.sliderLineSpacing);
        widthValue = findViewById(R.id.widthValue);
        sizeValue = findViewById(R.id.sizeValue);
        weightValue = findViewById(R.id.weightValue);
        lineSpacingLabel = findViewById(R.id.lineSpacingLabel);
        lineSpacingValue = findViewById(R.id.lineSpacingValue);
        lineSpacingHint = findViewById(R.id.lineSpacingHint);
        fontSummary = findViewById(R.id.fontSummary);
        orderLabel = findViewById(R.id.orderLabel);
        serviceStatus = findViewById(R.id.serviceStatus);
        footer = findViewById(R.id.footer);
        previewContainer = findViewById(R.id.previewContainer);
    }

    private void registerFontPicker() {
        fontPicker = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        beginFontImport(uri);
                    }
                });
    }

    private void setupListeners() {
        switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            settings.enabled = isChecked;
            onEdited();
        });
        switchShowUnit.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            settings.showUnit = isChecked;
            onEdited();
        });
        switchShowLabels.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            settings.showLabels = isChecked;
            onEdited();
        });

        bindGroup(groupLayout, checkedId -> {
            settings.layout = checkedId == R.id.btnSingle
                    ? TempSettings.LayoutMode.SINGLE : TempSettings.LayoutMode.DOUBLE;
            updateOrderTexts();
        });
        bindGroup(groupOrder, checkedId ->
                settings.cpuFirst = checkedId == R.id.btnOrderFirst);
        bindGroup(groupUnit, checkedId -> {
            if (checkedId == R.id.btnUnitF) {
                settings.unit = TempSettings.TemperatureUnit.FAHRENHEIT;
            } else if (checkedId == R.id.btnUnitK) {
                settings.unit = TempSettings.TemperatureUnit.KELVIN;
            } else {
                settings.unit = TempSettings.TemperatureUnit.CELSIUS;
            }
        });
        bindGroup(groupPosition, checkedId ->
                settings.placement = checkedId == R.id.btnPositionLeft
                        ? TempSettings.Placement.LEFT : TempSettings.Placement.RIGHT);
        bindGroup(groupAlignment, checkedId ->
                settings.alignment = checkedId == R.id.btnAlignLeft
                        ? TempSettings.Alignment.LEFT : TempSettings.Alignment.RIGHT);

        bindSlider(sliderWidth, value -> settings.boxWidthDp = value);
        bindSlider(sliderSize, value -> settings.fontSizeDp = value);
        bindSlider(sliderWeight, value -> settings.fontWeight = Math.round(value));
        bindSlider(sliderLineSpacing, value -> settings.lineSpacingDp = value);

        btnImportFont.setOnClickListener(v -> launchFontPicker());
        btnResetFont.setOnClickListener(v -> resetFont());
        btnResetAll.setOnClickListener(v -> confirmResetAll());
    }

    private void bindGroup(MaterialButtonToggleGroup group, IntConsumer action) {
        group.addOnButtonCheckedListener((toggleGroup, checkedId, isChecked) -> {
            if (!isChecked || updatingUi) {
                return;
            }
            action.accept(checkedId);
            onEdited();
        });
    }

    private void bindSlider(Slider slider, java.util.function.Consumer<Float> setter) {
        slider.addOnChangeListener((s, value, fromUser) -> {
            if (!fromUser || updatingUi) {
                return;
            }
            setter.accept(value);
            onEdited();
        });
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(Slider s) {
                // Changes are previewed live; persistence is debounced until the drag settles.
            }

            @Override
            public void onStopTrackingTouch(Slider s) {
                commitNow();
            }
        });
    }

    /** Called for every control edit, including each step of a slider drag. */
    private void onEdited() {
        settings.normalize();
        updateValueLabels();
        updateLineSpacingState();
        updatePreview();
        dirty = true;
        handler.removeCallbacks(commitRunnable);
        handler.postDelayed(commitRunnable, COMMIT_DEBOUNCE_MS);
    }

    private void commitNow() {
        handler.removeCallbacks(commitRunnable);
        if (!dirty) {
            return;
        }
        dirty = false;
        settings = SettingsStore.publish(this, settings);
    }

    private void syncControlsFromSettings() {
        updatingUi = true;
        try {
            switchEnabled.setChecked(settings.enabled);
            switchShowUnit.setChecked(settings.showUnit);
            switchShowLabels.setChecked(settings.showLabels);
            groupLayout.check(settings.layout == TempSettings.LayoutMode.SINGLE
                    ? R.id.btnSingle : R.id.btnDouble);
            groupOrder.check(settings.cpuFirst ? R.id.btnOrderFirst : R.id.btnOrderSecond);
            groupUnit.check(unitButtonId(settings.unit));
            groupPosition.check(settings.placement == TempSettings.Placement.LEFT
                    ? R.id.btnPositionLeft : R.id.btnPositionRight);
            groupAlignment.check(settings.alignment == TempSettings.Alignment.LEFT
                    ? R.id.btnAlignLeft : R.id.btnAlignRight);
            sliderWidth.setValue(settings.boxWidthDp);
            sliderSize.setValue(settings.fontSizeDp);
            sliderWeight.setValue(settings.fontWeight);
            sliderLineSpacing.setValue(settings.lineSpacingDp);
        } finally {
            updatingUi = false;
        }
        updateOrderTexts();
        updateValueLabels();
        updateLineSpacingState();
        updateFontUi();
    }

    private static int unitButtonId(TempSettings.TemperatureUnit unit) {
        switch (unit) {
            case FAHRENHEIT:
                return R.id.btnUnitF;
            case KELVIN:
                return R.id.btnUnitK;
            case CELSIUS:
            default:
                return R.id.btnUnitC;
        }
    }

    private void updateOrderTexts() {
        if (settings == null || groupOrder == null) {
            return;
        }
        boolean single = settings.layout == TempSettings.LayoutMode.SINGLE;
        btnOrderFirst.setText(single ? R.string.order_cpu_prefix : R.string.order_cpu_top);
        btnOrderSecond.setText(single ? R.string.order_battery_prefix : R.string.order_cpu_bottom);
        orderLabel.setText(single ? R.string.label_order_prefix : R.string.label_order_vertical);
        boolean previous = updatingUi;
        updatingUi = true;
        try {
            groupOrder.check(settings.cpuFirst ? R.id.btnOrderFirst : R.id.btnOrderSecond);
        } finally {
            updatingUi = previous;
        }
    }

    private void updateValueLabels() {
        widthValue.setText(getString(R.string.width_value_format, Math.round(settings.boxWidthDp)));
        sizeValue.setText(getString(R.string.size_value_format, settings.fontSizeDp));
        weightValue.setText(getString(R.string.weight_value_format,
                weightName(settings.fontWeight), settings.fontWeight));
        lineSpacingValue.setText(getString(R.string.spacing_value_format, settings.lineSpacingDp));
    }

    /** The line-spacing control only applies to double-line mode; dim it in single-line mode. */
    private void updateLineSpacingState() {
        boolean doubleMode = settings.layout == TempSettings.LayoutMode.DOUBLE;
        sliderLineSpacing.setEnabled(doubleMode);
        float controlAlpha = doubleMode ? 1f : 0.45f;
        lineSpacingLabel.setAlpha(controlAlpha);
        lineSpacingValue.setAlpha(controlAlpha);
        lineSpacingHint.setAlpha(doubleMode ? 1f : 0.55f);
    }

    private static String weightName(int weight) {
        switch (weight) {
            case 300:
                return "偏细";
            case 400:
                return "常规";
            case 500:
                return "中等";
            case 600:
                return "半粗";
            case 700:
                return "粗体";
            case 800:
                return "特粗";
            case 900:
                return "黑体";
            default:
                return "自定义";
        }
    }

    private void updateFontUi() {
        fontSummary.setText(getString(R.string.font_summary_format, baseFontLabel));
        btnImportFont.setEnabled(!importing);
        btnResetFont.setEnabled(!importing && settings.fontRev != null && !settings.fontRev.isEmpty());
        btnImportFont.setText(importing ? R.string.font_importing : R.string.btn_import_font);
        btnResetAll.setEnabled(!importing);
    }

    // ------------------------------------------------------------------------------------
    // Preview
    // ------------------------------------------------------------------------------------

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int themeColor(int attr) {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(attr, value, true)) {
            return value.data;
        }
        return 0xFF1B1B1F;
    }

    private void rebuildPreview() {
        previewPlacement = settings.placement;
        previewContainer.removeAllViews();
        darkPreview = addPreviewStrip(true);
        lightPreview = addPreviewStrip(false);
    }

    private PreviewStrip addPreviewStrip(boolean dark) {
        Context context = this;
        int textColor = dark ? 0xFFFFFFFF : 0xFF15171C;

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(10), 0);
        GradientDrawable background = new GradientDrawable();
        background.setColor(dark ? 0xFF15171C : 0xFFF2F4F8);
        background.setCornerRadius(dp(14));
        background.setStroke(Math.max(1, dp(1)), dark ? 0x24FFFFFF : 0x1A000000);
        row.setBackground(background);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        rowParams.topMargin = dp(5);
        row.setLayoutParams(rowParams);

        TextView clock = new TextView(context);
        clock.setText("9:41");
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        clock.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        clock.setTextColor(textColor);
        clock.setIncludeFontPadding(false);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TempBlockView block = new TempBlockView(context);
        block.setPreviewFrame(true);
        LinearLayout.LayoutParams blockParams = new LinearLayout.LayoutParams(
                dp(settings.boxWidthDp), ViewGroup.LayoutParams.MATCH_PARENT);
        blockParams.gravity = Gravity.CENTER_VERTICAL;
        blockParams.setMarginStart(dp(6));
        blockParams.setMarginEnd(dp(6));

        TextView disabled = new TextView(context);
        disabled.setText(R.string.preview_disabled);
        disabled.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        disabled.setTextColor(textColor);
        disabled.setAlpha(0.64f);
        disabled.setIncludeFontPadding(false);
        disabled.setGravity(Gravity.CENTER_VERTICAL);
        disabled.setVisibility(View.GONE);
        LinearLayout.LayoutParams disabledParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        disabledParams.setMarginStart(dp(6));
        disabledParams.setMarginEnd(dp(6));

        View spacer = new View(context);
        LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(0, 1, 1f);

        ImageView signal = new ImageView(context);
        signal.setImageResource(R.drawable.ic_preview_signal);
        signal.setAlpha(0.82f);
        LinearLayout.LayoutParams signalParams = new LinearLayout.LayoutParams(dp(18), dp(18));
        signalParams.gravity = Gravity.CENTER_VERTICAL;

        ImageView battery = new ImageView(context);
        battery.setImageResource(R.drawable.ic_preview_battery);
        battery.setAlpha(0.82f);
        LinearLayout.LayoutParams batteryParams = new LinearLayout.LayoutParams(dp(18), dp(18));
        batteryParams.gravity = Gravity.CENTER_VERTICAL;
        batteryParams.setMarginStart(dp(3));

        row.addView(clock);
        if (settings.placement == TempSettings.Placement.LEFT) {
            row.addView(block, blockParams);
            row.addView(disabled, disabledParams);
        }
        row.addView(spacer, spacerParams);
        if (settings.placement == TempSettings.Placement.RIGHT) {
            row.addView(block, blockParams);
            row.addView(disabled, disabledParams);
        }
        row.addView(signal, signalParams);
        row.addView(battery, batteryParams);

        PreviewStrip holder = new PreviewStrip();
        holder.row = row;
        holder.block = block;
        holder.disabled = disabled;
        holder.signal = signal;
        holder.battery = battery;
        holder.textColor = textColor;
        row.setTag(holder);

        TextView caption = new TextView(context);
        caption.setText(dark ? R.string.preview_dark : R.string.preview_light);
        caption.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        caption.setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
        caption.setIncludeFontPadding(false);
        LinearLayout.LayoutParams captionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        captionParams.topMargin = dp(10);
        previewContainer.addView(caption, captionParams);
        previewContainer.addView(row);
        updatePreviewStrip(holder);
        return holder;
    }

    private void updatePreview() {
        if (settings == null) {
            return;
        }
        if (previewPlacement != settings.placement || previewContainer.getChildCount() == 0) {
            rebuildPreview();
            return;
        }
        updatePreviewStrip(darkPreview);
        updatePreviewStrip(lightPreview);
    }

    private void updatePreviewStrip(PreviewStrip holder) {
        if (holder == null) {
            return;
        }
        TempBlockView block = holder.block;
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) block.getLayoutParams();
        int width = dp(settings.boxWidthDp);
        if (params.width != width) {
            params.width = width;
            block.setLayoutParams(params);
        }
        block.setBaseTypeface(baseTypeface);
        block.applyConfig(settings);
        block.setTemperatures(PREVIEW_CPU_C, PREVIEW_BATTERY_C);
        block.setTextColor(holder.textColor);
        boolean showBlock = settings.enabled && width > 0;
        block.setVisibility(showBlock ? View.VISIBLE : View.GONE);
        holder.disabled.setVisibility(settings.enabled ? View.GONE : View.VISIBLE);
        ColorStateList tint = ColorStateList.valueOf(holder.textColor);
        holder.signal.setImageTintList(tint);
        holder.battery.setImageTintList(tint);
    }

    // ------------------------------------------------------------------------------------
    // Fonts
    // ------------------------------------------------------------------------------------

    private void launchFontPicker() {
        if (importing) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            fontPicker.launch(intent);
        } catch (ActivityNotFoundException noPicker) {
            Toast.makeText(this, R.string.toast_font_pick_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void beginFontImport(Uri uri) {
        if (importing || uri == null) {
            return;
        }
        importing = true;
        updateFontUi();
        Toast.makeText(this, R.string.toast_font_import_started, Toast.LENGTH_SHORT).show();
        Context appContext = getApplicationContext();
        io.execute(() -> {
            String displayName = queryDisplayName(appContext, uri);
            FontStore.ImportResult result = FontStore.importFont(appContext, uri, displayName);
            runOnUiThread(() -> finishFontImport(result));
        });
    }

    private void finishFontImport(FontStore.ImportResult result) {
        importing = false;
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (!result.ok) {
            updateFontUi();
            updatePreview();
            Toast.makeText(this, result.message, Toast.LENGTH_LONG).show();
            return;
        }
        handler.removeCallbacks(commitRunnable);
        dirty = false;
        settings.fontRev = result.revision;
        settings.fontName = result.name;
        // Queue the remote-font write before the preference update; both use the same worker.
        RemoteSettingsSync.publishFonts(this);
        settings = SettingsStore.publish(this, settings);
        FontStore.BaseFont base = FontStore.loadBaseFont(this, settings);
        baseTypeface = base.typeface;
        baseFontLabel = base.label;
        updateFontUi();
        updatePreview();
        Toast.makeText(this, getString(R.string.toast_font_import_ok, result.name),
                Toast.LENGTH_SHORT).show();
    }

    private void resetFont() {
        if (importing) {
            return;
        }
        handler.removeCallbacks(commitRunnable);
        dirty = false;
        FontStore.removeImported(this);
        settings.fontRev = "";
        settings.fontName = "";
        RemoteSettingsSync.publishFonts(this);
        settings = SettingsStore.publish(this, settings);
        FontStore.BaseFont base = FontStore.loadBaseFont(this, settings);
        baseTypeface = base.typeface;
        baseFontLabel = base.label;
        updateFontUi();
        updatePreview();
        Toast.makeText(this, R.string.toast_font_reset, Toast.LENGTH_SHORT).show();
    }

    private static String queryDisplayName(Context context, Uri uri) {
        ContentResolver resolver = context.getContentResolver();
        try (Cursor cursor = resolver.query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String name = cursor.getString(index);
                    if (name != null && !name.trim().isEmpty()) {
                        return name;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Fall back to the last path segment below.
        }
        String last = uri.getLastPathSegment();
        return last == null ? "字体" : last;
    }

    // ------------------------------------------------------------------------------------
    // Reset
    // ------------------------------------------------------------------------------------

    private void confirmResetAll() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reset_dialog_title)
                .setMessage(R.string.reset_dialog_message)
                .setNegativeButton(R.string.reset_dialog_cancel, null)
                .setPositiveButton(R.string.reset_dialog_confirm, (dialog, which) -> resetAll())
                .show();
    }

    private void resetAll() {
        handler.removeCallbacks(commitRunnable);
        dirty = false;
        FontStore.removeImported(this);
        settings = new TempSettings();
        RemoteSettingsSync.publishFonts(this);
        settings = SettingsStore.publish(this, settings);
        FontStore.BaseFont base = FontStore.loadBaseFont(this, settings);
        baseTypeface = base.typeface;
        baseFontLabel = base.label;
        syncControlsFromSettings();
        rebuildPreview();
        Toast.makeText(this, R.string.toast_reset_done, Toast.LENGTH_SHORT).show();
    }
}

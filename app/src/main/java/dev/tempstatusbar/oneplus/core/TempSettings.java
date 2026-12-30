package dev.tempstatusbar.oneplus.core;

import android.content.SharedPreferences;
import android.os.Bundle;

/**
 * Immutable-by-convention snapshot of every user-facing option.
 *
 * <p>The same keys are written to the app's SharedPreferences, the provider Bundle and the
 * libxposed remote preferences, so all three channels always describe a complete snapshot.</p>
 */
public final class TempSettings {
    public enum LayoutMode {
        SINGLE("single"), DOUBLE("double");

        public final String wire;

        LayoutMode(String wire) {
            this.wire = wire;
        }

        public static LayoutMode parse(String value, LayoutMode fallback) {
            for (LayoutMode mode : values()) {
                if (mode.wire.equals(value)) {
                    return mode;
                }
            }
            return fallback;
        }
    }

    public enum TemperatureUnit {
        CELSIUS("c", "℃", "摄氏度"),
        FAHRENHEIT("f", "℉", "华氏度"),
        KELVIN("k", "K", "开尔文");

        public final String wire;
        public final String symbol;
        public final String spokenName;

        TemperatureUnit(String wire, String symbol, String spokenName) {
            this.wire = wire;
            this.symbol = symbol;
            this.spokenName = spokenName;
        }

        public static TemperatureUnit parse(String value, TemperatureUnit fallback) {
            for (TemperatureUnit unit : values()) {
                if (unit.wire.equals(value)) {
                    return unit;
                }
            }
            return fallback;
        }
    }

    public enum Alignment {
        LEFT("left"), RIGHT("right");

        public final String wire;

        Alignment(String wire) {
            this.wire = wire;
        }

        public static Alignment parse(String value, Alignment fallback) {
            for (Alignment alignment : values()) {
                if (alignment.wire.equals(value)) {
                    return alignment;
                }
            }
            return fallback;
        }
    }

    public enum Placement {
        LEFT("left"), RIGHT("right");

        public final String wire;

        Placement(String wire) {
            this.wire = wire;
        }

        public static Placement parse(String value, Placement fallback) {
            for (Placement placement : values()) {
                if (placement.wire.equals(value)) {
                    return placement;
                }
            }
            return fallback;
        }
    }

    public static final boolean DEFAULT_ENABLED = true;
    public static final LayoutMode DEFAULT_LAYOUT = LayoutMode.SINGLE;
    public static final boolean DEFAULT_CPU_FIRST = true;
    public static final TemperatureUnit DEFAULT_UNIT = TemperatureUnit.CELSIUS;
    public static final boolean DEFAULT_SHOW_UNIT = true;
    public static final boolean DEFAULT_SHOW_LABELS = false;
    public static final float DEFAULT_FONT_SIZE_DP = 12f;
    public static final int DEFAULT_FONT_WEIGHT = 500;
    public static final float DEFAULT_LINE_SPACING_DP = 0f;
    public static final Alignment DEFAULT_ALIGNMENT = Alignment.LEFT;
    public static final float DEFAULT_BOX_WIDTH_DP = 64f;
    // The end-side row (system icons) is a plain horizontal row on every known ColorOS version.
    // ColorOS 17's start side overlays clock and notification branches, so the right side is the
    // safer default; users who prefer the clock side can switch to LEFT in the app.
    public static final Placement DEFAULT_PLACEMENT = Placement.RIGHT;

    public static final float MIN_FONT_SIZE_DP = 5f;
    public static final float MAX_FONT_SIZE_DP = 18f;
    public static final int MIN_FONT_WEIGHT = 300;
    public static final int MAX_FONT_WEIGHT = 900;
    /** Extra two-line spacing relative to the original layout; negative tightens the gap. */
    public static final float MIN_LINE_SPACING_DP = -10f;
    public static final float MAX_LINE_SPACING_DP = 8f;
    public static final float LINE_SPACING_STEP_DP = 0.5f;
    public static final float MIN_BOX_WIDTH_DP = 0f;
    public static final float MAX_BOX_WIDTH_DP = 160f;

    public boolean enabled = DEFAULT_ENABLED;
    public LayoutMode layout = DEFAULT_LAYOUT;
    /** True: CPU is first in single-line mode and on top in two-line mode. */
    public boolean cpuFirst = DEFAULT_CPU_FIRST;
    public TemperatureUnit unit = DEFAULT_UNIT;
    public boolean showUnit = DEFAULT_SHOW_UNIT;
    public boolean showLabels = DEFAULT_SHOW_LABELS;
    public float fontSizeDp = DEFAULT_FONT_SIZE_DP;
    public int fontWeight = DEFAULT_FONT_WEIGHT;
    /** Only used in double-line mode. Added to the built-in two-line gap. */
    public float lineSpacingDp = DEFAULT_LINE_SPACING_DP;
    public Alignment alignment = DEFAULT_ALIGNMENT;
    public float boxWidthDp = DEFAULT_BOX_WIDTH_DP;
    public Placement placement = DEFAULT_PLACEMENT;

    /** Monotonically increasing application-side revision; used to arbitrate sync channels. */
    public long revision;
    /** Fingerprint of the imported font. Empty means "use system Consolas or the bundled fallback". */
    public String fontRev = "";
    public String fontName = "";

    public TempSettings copy() {
        TempSettings out = new TempSettings();
        copyInto(out);
        return out;
    }

    public void copyInto(TempSettings out) {
        out.enabled = enabled;
        out.layout = layout;
        out.cpuFirst = cpuFirst;
        out.unit = unit;
        out.showUnit = showUnit;
        out.showLabels = showLabels;
        out.fontSizeDp = fontSizeDp;
        out.fontWeight = fontWeight;
        out.lineSpacingDp = lineSpacingDp;
        out.alignment = alignment;
        out.boxWidthDp = boxWidthDp;
        out.placement = placement;
        out.revision = revision;
        out.fontRev = fontRev == null ? "" : fontRev;
        out.fontName = fontName == null ? "" : fontName;
    }

    /** Clamp values coming from preferences, the provider or remote preferences. */
    public void normalize() {
        if (layout == null) {
            layout = DEFAULT_LAYOUT;
        }
        if (unit == null) {
            unit = DEFAULT_UNIT;
        }
        if (alignment == null) {
            alignment = DEFAULT_ALIGNMENT;
        }
        if (placement == null) {
            placement = DEFAULT_PLACEMENT;
        }
        fontSizeDp = clamp(fontSizeDp, MIN_FONT_SIZE_DP, MAX_FONT_SIZE_DP, DEFAULT_FONT_SIZE_DP);
        boxWidthDp = clamp(boxWidthDp, MIN_BOX_WIDTH_DP, MAX_BOX_WIDTH_DP, DEFAULT_BOX_WIDTH_DP);
        lineSpacingDp = clamp(lineSpacingDp, MIN_LINE_SPACING_DP, MAX_LINE_SPACING_DP,
                DEFAULT_LINE_SPACING_DP);
        // Slider steps: font size in 0.5 dp, spacing in 0.5 dp, width in whole dp. Normalising
        // here keeps Slider.setValue() valid even for older or hand-edited off-step values.
        fontSizeDp = clamp(Math.round(fontSizeDp * 2f) / 2f,
                MIN_FONT_SIZE_DP, MAX_FONT_SIZE_DP, DEFAULT_FONT_SIZE_DP);
        lineSpacingDp = clamp(Math.round(lineSpacingDp / LINE_SPACING_STEP_DP) * LINE_SPACING_STEP_DP,
                MIN_LINE_SPACING_DP, MAX_LINE_SPACING_DP, DEFAULT_LINE_SPACING_DP);
        boxWidthDp = clamp(Math.round(boxWidthDp),
                MIN_BOX_WIDTH_DP, MAX_BOX_WIDTH_DP, DEFAULT_BOX_WIDTH_DP);
        // The UI steps in hundreds; clamp and round arbitrary imported values to the nearest step.
        fontWeight = clamp(Math.round(fontWeight / 100f) * 100,
                MIN_FONT_WEIGHT, MAX_FONT_WEIGHT);
        if (revision < 0) {
            revision = 0;
        }
        if (fontRev == null) {
            fontRev = "";
        }
        if (fontName == null) {
            fontName = "";
        }
    }

    private static float clamp(float value, float min, float max, float fallback) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** Writes every key so a remote snapshot is always complete and self-describing. */
    public void writeTo(SharedPreferences.Editor editor) {
        TempSettings clean = copy();
        clean.normalize();
        editor.putBoolean(TempStatusBarContract.KEY_ENABLED, clean.enabled);
        editor.putString(TempStatusBarContract.KEY_LAYOUT, clean.layout.wire);
        editor.putBoolean(TempStatusBarContract.KEY_CPU_FIRST, clean.cpuFirst);
        editor.putString(TempStatusBarContract.KEY_UNIT, clean.unit.wire);
        editor.putBoolean(TempStatusBarContract.KEY_SHOW_UNIT, clean.showUnit);
        editor.putBoolean(TempStatusBarContract.KEY_SHOW_LABELS, clean.showLabels);
        editor.putFloat(TempStatusBarContract.KEY_FONT_SIZE, clean.fontSizeDp);
        editor.putInt(TempStatusBarContract.KEY_FONT_WEIGHT, clean.fontWeight);
        editor.putFloat(TempStatusBarContract.KEY_LINE_SPACING, clean.lineSpacingDp);
        editor.putString(TempStatusBarContract.KEY_ALIGNMENT, clean.alignment.wire);
        editor.putFloat(TempStatusBarContract.KEY_BOX_WIDTH, clean.boxWidthDp);
        editor.putString(TempStatusBarContract.KEY_PLACEMENT, clean.placement.wire);
        editor.putLong(TempStatusBarContract.KEY_REVISION, clean.revision);
        editor.putString(TempStatusBarContract.KEY_FONT_REV, clean.fontRev);
        editor.putString(TempStatusBarContract.KEY_FONT_NAME, clean.fontName);
    }

    public static TempSettings from(SharedPreferences prefs) {
        TempSettings out = new TempSettings();
        try {
            out.enabled = prefs.getBoolean(TempStatusBarContract.KEY_ENABLED, DEFAULT_ENABLED);
            out.layout = LayoutMode.parse(prefs.getString(TempStatusBarContract.KEY_LAYOUT, null), DEFAULT_LAYOUT);
            out.cpuFirst = prefs.getBoolean(TempStatusBarContract.KEY_CPU_FIRST, DEFAULT_CPU_FIRST);
            out.unit = TemperatureUnit.parse(prefs.getString(TempStatusBarContract.KEY_UNIT, null), DEFAULT_UNIT);
            out.showUnit = prefs.getBoolean(TempStatusBarContract.KEY_SHOW_UNIT, DEFAULT_SHOW_UNIT);
            out.showLabels = prefs.getBoolean(TempStatusBarContract.KEY_SHOW_LABELS, DEFAULT_SHOW_LABELS);
            out.fontSizeDp = prefs.getFloat(TempStatusBarContract.KEY_FONT_SIZE, DEFAULT_FONT_SIZE_DP);
            out.fontWeight = prefs.getInt(TempStatusBarContract.KEY_FONT_WEIGHT, DEFAULT_FONT_WEIGHT);
            out.lineSpacingDp = prefs.getFloat(TempStatusBarContract.KEY_LINE_SPACING,
                    DEFAULT_LINE_SPACING_DP);
            out.alignment = Alignment.parse(prefs.getString(TempStatusBarContract.KEY_ALIGNMENT, null), DEFAULT_ALIGNMENT);
            out.boxWidthDp = prefs.getFloat(TempStatusBarContract.KEY_BOX_WIDTH, DEFAULT_BOX_WIDTH_DP);
            out.placement = Placement.parse(prefs.getString(TempStatusBarContract.KEY_PLACEMENT, null), DEFAULT_PLACEMENT);
            out.revision = prefs.getLong(TempStatusBarContract.KEY_REVISION, 0L);
            out.fontRev = prefs.getString(TempStatusBarContract.KEY_FONT_REV, "");
            out.fontName = prefs.getString(TempStatusBarContract.KEY_FONT_NAME, "");
        } catch (RuntimeException malformed) {
            return defaultsWithRevision();
        }
        out.normalize();
        return out;
    }

    public Bundle toBundle() {
        TempSettings clean = copy();
        clean.normalize();
        Bundle bundle = new Bundle();
        bundle.putBoolean(TempStatusBarContract.KEY_ENABLED, clean.enabled);
        bundle.putString(TempStatusBarContract.KEY_LAYOUT, clean.layout.wire);
        bundle.putBoolean(TempStatusBarContract.KEY_CPU_FIRST, clean.cpuFirst);
        bundle.putString(TempStatusBarContract.KEY_UNIT, clean.unit.wire);
        bundle.putBoolean(TempStatusBarContract.KEY_SHOW_UNIT, clean.showUnit);
        bundle.putBoolean(TempStatusBarContract.KEY_SHOW_LABELS, clean.showLabels);
        bundle.putFloat(TempStatusBarContract.KEY_FONT_SIZE, clean.fontSizeDp);
        bundle.putInt(TempStatusBarContract.KEY_FONT_WEIGHT, clean.fontWeight);
        bundle.putFloat(TempStatusBarContract.KEY_LINE_SPACING, clean.lineSpacingDp);
        bundle.putString(TempStatusBarContract.KEY_ALIGNMENT, clean.alignment.wire);
        bundle.putFloat(TempStatusBarContract.KEY_BOX_WIDTH, clean.boxWidthDp);
        bundle.putString(TempStatusBarContract.KEY_PLACEMENT, clean.placement.wire);
        bundle.putLong(TempStatusBarContract.KEY_REVISION, clean.revision);
        bundle.putString(TempStatusBarContract.KEY_FONT_REV, clean.fontRev);
        bundle.putString(TempStatusBarContract.KEY_FONT_NAME, clean.fontName);
        return bundle;
    }

    public static TempSettings fromBundle(Bundle bundle) {
        TempSettings out = new TempSettings();
        if (bundle == null) {
            return out;
        }
        try {
            out.enabled = bundle.getBoolean(TempStatusBarContract.KEY_ENABLED, DEFAULT_ENABLED);
            out.layout = LayoutMode.parse(bundle.getString(TempStatusBarContract.KEY_LAYOUT), DEFAULT_LAYOUT);
            out.cpuFirst = bundle.getBoolean(TempStatusBarContract.KEY_CPU_FIRST, DEFAULT_CPU_FIRST);
            out.unit = TemperatureUnit.parse(bundle.getString(TempStatusBarContract.KEY_UNIT), DEFAULT_UNIT);
            out.showUnit = bundle.getBoolean(TempStatusBarContract.KEY_SHOW_UNIT, DEFAULT_SHOW_UNIT);
            out.showLabels = bundle.getBoolean(TempStatusBarContract.KEY_SHOW_LABELS, DEFAULT_SHOW_LABELS);
            out.fontSizeDp = bundle.getFloat(TempStatusBarContract.KEY_FONT_SIZE, DEFAULT_FONT_SIZE_DP);
            out.fontWeight = bundle.getInt(TempStatusBarContract.KEY_FONT_WEIGHT, DEFAULT_FONT_WEIGHT);
            out.lineSpacingDp = bundle.getFloat(TempStatusBarContract.KEY_LINE_SPACING,
                    DEFAULT_LINE_SPACING_DP);
            out.alignment = Alignment.parse(bundle.getString(TempStatusBarContract.KEY_ALIGNMENT), DEFAULT_ALIGNMENT);
            out.boxWidthDp = bundle.getFloat(TempStatusBarContract.KEY_BOX_WIDTH, DEFAULT_BOX_WIDTH_DP);
            out.placement = Placement.parse(bundle.getString(TempStatusBarContract.KEY_PLACEMENT), DEFAULT_PLACEMENT);
            out.revision = bundle.getLong(TempStatusBarContract.KEY_REVISION, 0L);
            out.fontRev = bundle.getString(TempStatusBarContract.KEY_FONT_REV, "");
            out.fontName = bundle.getString(TempStatusBarContract.KEY_FONT_NAME, "");
        } catch (RuntimeException malformed) {
            return defaultsWithRevision();
        }
        out.normalize();
        return out;
    }

    public static TempSettings defaultsWithRevision() {
        TempSettings out = new TempSettings();
        out.revision = System.currentTimeMillis();
        return out;
    }

    @Override
    public String toString() {
        return "TempSettings{enabled=" + enabled + ", layout=" + layout + ", cpuFirst=" + cpuFirst
                + ", unit=" + unit + ", showUnit=" + showUnit + ", showLabels=" + showLabels
                + ", fontSizeDp=" + fontSizeDp + ", fontWeight=" + fontWeight
                + ", lineSpacingDp=" + lineSpacingDp
                + ", alignment=" + alignment + ", boxWidthDp=" + boxWidthDp
                + ", placement=" + placement + ", revision=" + revision
                + ", fontRev='" + fontRev + "'}";
    }
}

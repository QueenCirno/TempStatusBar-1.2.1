package dev.tempstatusbar.oneplus.core;

/**
 * Constants shared by the settings app, its ContentProvider and the code injected into SystemUI.
 * This file deliberately depends on nothing but the JDK and Android framework classes.
 */
public final class TempStatusBarContract {
    private TempStatusBarContract() {
    }

    public static final String MODULE_PACKAGE = "dev.tempstatusbar.oneplus";
    public static final String MODULE_LABEL = "状态栏温度";
    public static final String SYSTEM_UI_PACKAGE = "com.android.systemui";

    /** Authority of the module's read-only settings/font provider. */
    public static final String AUTHORITY = MODULE_PACKAGE + ".settings";
    public static final String CONTENT_URI = "content://" + AUTHORITY + "/settings";
    public static final String FONT_URI = "content://" + AUTHORITY + "/font";
    public static final String BUILTIN_FONT_URI = "content://" + AUTHORITY + "/builtin-font";

    /** Group used by libxposed remote preferences. Kept stable across releases. */
    public static final String REMOTE_PREFS_GROUP = "temp_statusbar_settings_v1";
    /** LSPosed remote files used to move fonts out of the settings app process. */
    public static final String REMOTE_FONT_IMPORTED = "tempstatusbar-imported-font.ttf";
    public static final String REMOTE_FONT_BUILTIN = "tempstatusbar-builtin-font.ttf";
    public static final String LOCAL_PREFS_NAME = "temp_statusbar";

    public static final String METHOD_GET_SETTINGS = "get_settings";

    public static final String KEY_ENABLED = "enabled";
    public static final String KEY_LAYOUT = "layout";
    public static final String KEY_CPU_FIRST = "cpu_first";
    public static final String KEY_UNIT = "unit";
    public static final String KEY_SHOW_UNIT = "show_unit";
    public static final String KEY_SHOW_LABELS = "show_labels";
    public static final String KEY_FONT_SIZE = "font_size";
    public static final String KEY_FONT_WEIGHT = "font_weight";
    public static final String KEY_LINE_SPACING = "line_spacing";
    public static final String KEY_ALIGNMENT = "alignment";
    public static final String KEY_BOX_WIDTH = "box_width";
    public static final String KEY_PLACEMENT = "placement";
    public static final String KEY_REVISION = "_revision";
    public static final String KEY_FONT_REV = "font_rev";
    public static final String KEY_FONT_NAME = "font_name";

    public static final String LOG_TAG = "TempStatusBar";
    public static final String VIEW_TAG = "dev.tempstatusbar.oneplus.temperature_block";
}

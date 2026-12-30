package dev.tempstatusbar.oneplus.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure formatting logic shared by the status-bar view, the live preview and unit tests.
 * No Android classes are referenced here.
 */
public final class TempFormatter {
    private TempFormatter() {
    }

    public static final String LABEL_CPU = "CPU";
    public static final String LABEL_BATTERY = "BAT";
    public static final String NO_VALUE = "--";

    public enum Kind {
        CPU(LABEL_CPU, "CPU"),
        BATTERY(LABEL_BATTERY, "电池");

        public final String shortLabel;
        public final String spokenLabel;

        Kind(String shortLabel, String spokenLabel) {
            this.shortLabel = shortLabel;
            this.spokenLabel = spokenLabel;
        }
    }

    protected static final class RenderPart {
        public final String text;
        /** True for the unit suffix; the renderer may substitute a font that has ℃ / ℉. */
        public final boolean unit;

        RenderPart(String text, boolean unit) {
            this.text = text;
            this.unit = unit;
        }
    }

    protected static final class RenderLine {
        public final List<RenderPart> parts;
        public final String plainText;

        RenderLine(List<RenderPart> parts) {
            this.parts = Collections.unmodifiableList(parts);
            StringBuilder sb = new StringBuilder();
            for (RenderPart part : parts) {
                sb.append(part.text);
            }
            this.plainText = sb.toString();
        }
    }

    public static final class RenderPlan {
        public final List<RenderLine> lines;
        public final String plainText;
        public final String accessibilityText;

        RenderPlan(List<RenderLine> lines, String accessibilityText) {
            this.lines = Collections.unmodifiableList(lines);
            StringBuilder sb = new StringBuilder();
            for (RenderLine line : lines) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(line.plainText);
            }
            this.plainText = sb.toString();
            this.accessibilityText = accessibilityText;
        }

        public int lineCount() {
            return lines.size();
        }
    }

    /**
     * @param celsius temperature in degrees Celsius, or null when the sensor is unavailable
     */
    public static String formatValue(Float celsius, TempSettings.TemperatureUnit unit) {
        if (celsius == null || celsius.isNaN() || celsius.isInfinite()) {
            return NO_VALUE;
        }
        double value;
        switch (unit) {
            case FAHRENHEIT:
                value = celsius * 9.0 / 5.0 + 32.0;
                break;
            case KELVIN:
                value = celsius + 273.15;
                break;
            case CELSIUS:
            default:
                value = celsius;
                break;
        }
        return Long.toString(Math.round(value));
    }

    public static RenderPlan buildPlan(TempSettings settings, Float cpuCelsius, Float batteryCelsius) {
        List<Kind> order = new ArrayList<>(2);
        if (settings.cpuFirst) {
            order.add(Kind.CPU);
            order.add(Kind.BATTERY);
        } else {
            order.add(Kind.BATTERY);
            order.add(Kind.CPU);
        }

        List<RenderLine> lines = new ArrayList<>(settings.layout == TempSettings.LayoutMode.DOUBLE ? 2 : 1);
        if (settings.layout == TempSettings.LayoutMode.DOUBLE) {
            for (Kind kind : order) {
                lines.add(buildOneLine(settings, kind, kind == Kind.CPU ? cpuCelsius : batteryCelsius));
            }
        } else {
            List<RenderPart> parts = new ArrayList<>();
            for (int i = 0; i < order.size(); i++) {
                if (i > 0) {
                    parts.add(new RenderPart(" ", false));
                }
                Kind kind = order.get(i);
                appendKind(parts, settings, kind, kind == Kind.CPU ? cpuCelsius : batteryCelsius);
            }
            lines.add(new RenderLine(parts));
        }

        return new RenderPlan(lines, buildAccessibilityText(settings, order, cpuCelsius, batteryCelsius));
    }

    private static RenderLine buildOneLine(TempSettings settings, Kind kind, Float celsius) {
        List<RenderPart> parts = new ArrayList<>(3);
        appendKind(parts, settings, kind, celsius);
        return new RenderLine(parts);
    }

    private static void appendKind(List<RenderPart> parts, TempSettings settings, Kind kind, Float celsius) {
        if (settings.showLabels) {
            parts.add(new RenderPart(kind.shortLabel + " ", false));
        }
        parts.add(new RenderPart(formatValue(celsius, settings.unit), false));
        if (settings.showUnit) {
            parts.add(new RenderPart(settings.unit.symbol, true));
        }
    }

    private static String buildAccessibilityText(TempSettings settings, List<Kind> order,
                                                 Float cpuCelsius, Float batteryCelsius) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) {
                sb.append("，");
            }
            Kind kind = order.get(i);
            Float celsius = kind == Kind.CPU ? cpuCelsius : batteryCelsius;
            sb.append(kind.spokenLabel);
            if (celsius == null || celsius.isNaN() || celsius.isInfinite()) {
                sb.append("温度不可用");
                continue;
            }
            sb.append(' ').append(formatValue(celsius, settings.unit));
            if (settings.showUnit) {
                sb.append(' ').append(settings.unit.spokenName);
            }
        }
        return sb.toString();
    }
}

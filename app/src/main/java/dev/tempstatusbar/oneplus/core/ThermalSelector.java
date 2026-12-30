package dev.tempstatusbar.oneplus.core;

import java.util.List;
import java.util.Locale;

/**
 * Pure selection logic for CPU thermal zones. Kept free of Android imports for unit testing.
 */
public final class ThermalSelector {
    private ThermalSelector() {
    }

    public static final float MIN_VALID_C = 1.0f;
    public static final float MAX_VALID_C = 150.0f;

    public static final class Zone {
        public final String type;
        public final float celsius;

        public Zone(String type, float celsius) {
            this.type = type == null ? "" : type;
            this.celsius = celsius;
        }
    }

    /**
     * Computes a single "CPU temperature" from all readable thermal zones.
     *
     * <p>Zones are grouped by confidence. CPU-labelled zones win over cluster/SoC zones, which win
     * over generic thermal sensors. Within the winning group the hottest valid zone is returned,
     * which matches how users read a thermal throttling value on a multi-cluster SoC.</p>
     */
    public static Float selectCpuTemperature(List<Zone> zones) {
        if (zones == null || zones.isEmpty()) {
            return null;
        }
        int bestTier = Integer.MIN_VALUE;
        float best = Float.NaN;
        for (Zone zone : zones) {
            if (zone == null || !isValidCpuTemperature(zone.celsius)) {
                continue;
            }
            int tier = confidence(zone.type);
            if (tier < 0) {
                continue;
            }
            if (tier > bestTier) {
                bestTier = tier;
                best = zone.celsius;
            } else if (tier == bestTier && zone.celsius > best) {
                best = zone.celsius;
            }
        }
        return Float.isNaN(best) ? null : best;
    }

    public static boolean isValidCpuTemperature(float celsius) {
        return !Float.isNaN(celsius) && !Float.isInfinite(celsius)
                && celsius >= MIN_VALID_C && celsius <= MAX_VALID_C;
    }

    /**
     * Lower-confidence thermal zone types can still be used when no CPU-specific zone exists.
     *
     * @return 3 = explicitly CPU, 2 = cluster/SoC/AP, 1 = generic tsens/thermal, 0 = other
     *         non-excluded sensor, -1 = known non-CPU sensor (battery, GPU, charger, ...)
     */
    public static int confidence(String rawType) {
        if (rawType == null) {
            return -1;
        }
        String type = rawType.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        if (type.isEmpty()) {
            return -1;
        }
        if (isExcluded(type)) {
            return -1;
        }
        if (type.contains("cpu")) {
            return 3;
        }
        if (type.contains("cluster") || type.contains("core") || type.contains("cpuss")
                || type.contains("mtktsap") || type.contains("soc_therm") || type.contains("soc_thermal")
                || type.equals("ap") || type.startsWith("ap_") || type.endsWith("_ap")
                || type.contains("ap_therm") || type.contains("ap_thermal")) {
            return 2;
        }
        if (type.contains("tsens") || type.contains("soc")) {
            return 1;
        }
        if (type.contains("therm")) {
            return 1;
        }
        return 0;
    }

    private static boolean isExcluded(String type) {
        // Check these before the "cpu" match: "gpu" does not contain "cpu", but vendor names can
        // be surprising, so explicit exclusions are evaluated first.
        String[] blocked = {
                "gpu", "batt", "battery", "skin", "quiet", "pmic", "charger", "charging", "usb",
                "vbus", "modem", "ambient", "display", "camera", "flash", "wlan", "wifi", "speaker",
                "mic", "npu", "ddr", "memory", "mem_", "xo_", "_xo", "pa_", "_pa", "pm_", "pm8",
                "back", "front", "board", "wireless", "wire_", "ibat", "vph", "chg"
        };
        for (String token : blocked) {
            if (type.contains(token)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Parses a sysfs thermal value. The kernel ABI specifies millidegrees Celsius; a few vendor
     * kernels expose whole degrees instead, which the magnitude check handles.
     */
    public static Float parseThermalValue(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            long value = Long.parseLong(text);
            float celsius;
            if (Math.abs(value) <= 250) {
                // Some downstream kernels write "45" rather than "45000".
                celsius = value;
            } else {
                celsius = value / 1000f;
            }
            if (celsius < -40f || celsius > 200f) {
                return null;
            }
            return celsius;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}

package dev.tempstatusbar.oneplus.hook;

import android.os.SystemClock;
import android.util.Log;

import dev.tempstatusbar.oneplus.core.TempStatusBarContract;
import dev.tempstatusbar.oneplus.core.ThermalSelector;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Reads CPU temperature from sysfs thermal zones when the framework HardwarePropertiesManager
 * has no usable CPU reading (which is common on some vendor kernels).
 */
final class ThermalZoneReader {
    private static final String[] ROOTS = {
            "/sys/class/thermal",
            "/sys/devices/virtual/thermal"
    };
    private static final long CACHE_MS = 30_000L;
    private static final long RETRY_MS = 15_000L;

    private static final class ZoneFile {
        final File tempFile;
        final String type;

        ZoneFile(File tempFile, String type) {
            this.tempFile = tempFile;
            this.type = type;
        }
    }

    private final List<ZoneFile> zones = new ArrayList<>();
    private long nextScanAt;
    private boolean failureLogged;
    private String lastSourceType;

    Float readCpu() {
        long now = SystemClock.elapsedRealtime();
        if (zones.isEmpty() && now < nextScanAt) {
            return null;
        }
        if (zones.isEmpty() || now >= nextScanAt) {
            scan();
            nextScanAt = now + (zones.isEmpty() ? RETRY_MS : CACHE_MS);
        }
        if (zones.isEmpty()) {
            return null;
        }

        List<ThermalSelector.Zone> readings = new ArrayList<>(zones.size());
        for (ZoneFile zone : zones) {
            String raw = readSmall(zone.tempFile);
            if (raw == null) {
                continue;
            }
            Float celsius = ThermalSelector.parseThermalValue(raw);
            if (celsius != null) {
                readings.add(new ThermalSelector.Zone(zone.type, celsius));
            }
        }
        Float result = ThermalSelector.selectCpuTemperature(readings);
        if (result != null) {
            String type = bestType(readings);
            if (type != null && !type.equals(lastSourceType)) {
                lastSourceType = type;
                Log.i(TempStatusBarContract.LOG_TAG,
                        "CPU temperature source: thermal zone '" + type + "' = " + result + "C");
            }
        }
        return result;
    }

    private static String bestType(List<ThermalSelector.Zone> readings) {
        if (readings == null) {
            return null;
        }
        int bestTier = Integer.MIN_VALUE;
        float best = Float.NaN;
        String bestType = null;
        for (ThermalSelector.Zone zone : readings) {
            if (!ThermalSelector.isValidCpuTemperature(zone.celsius)) {
                continue;
            }
            int tier = ThermalSelector.confidence(zone.type);
            if (tier < 0) {
                continue;
            }
            if (tier > bestTier || (tier == bestTier && zone.celsius > best)) {
                bestTier = tier;
                best = zone.celsius;
                bestType = zone.type;
            }
        }
        return bestType;
    }

    private void scan() {
        zones.clear();
        for (String rootPath : ROOTS) {
            File root = new File(rootPath);
            File[] children = root.listFiles();
            if (children == null || children.length == 0) {
                continue;
            }
            List<File> candidates = new ArrayList<>();
            for (File child : children) {
                String name = child.getName();
                if (name.startsWith("thermal_zone") && child.isDirectory()) {
                    candidates.add(child);
                }
            }
            Collections.sort(candidates, Comparator.comparingInt(ThermalZoneReader::zoneIndex));
            for (File zone : candidates) {
                File typeFile = new File(zone, "type");
                File tempFile = new File(zone, "temp");
                String type = readSmall(typeFile);
                if (type == null || type.isEmpty() || !tempFile.isFile()) {
                    continue;
                }
                zones.add(new ZoneFile(tempFile, type.trim()));
            }
            if (!zones.isEmpty()) {
                return;
            }
        }
        if (!failureLogged) {
            failureLogged = true;
            Log.w(TempStatusBarContract.LOG_TAG,
                    "No readable thermal zones; CPU temperature will use framework/empty fallback");
        }
    }

    private static int zoneIndex(File zone) {
        String name = zone.getName();
        int start = name.length();
        while (start > 0 && Character.isDigit(name.charAt(start - 1))) {
            start--;
        }
        if (start == name.length()) {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(name.substring(start));
        } catch (NumberFormatException ignored) {
            return Integer.MAX_VALUE;
        }
    }

    private static String readSmall(File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        byte[] buffer = new byte[128];
        try (FileInputStream in = new FileInputStream(file)) {
            int read = in.read(buffer);
            if (read <= 0) {
                return null;
            }
            int end = read;
            while (end > 0 && (buffer[end - 1] == '\n' || buffer[end - 1] == '\r'
                    || buffer[end - 1] == ' ' || buffer[end - 1] == '\t')) {
                end--;
            }
            return new String(buffer, 0, end, StandardCharsets.UTF_8).trim();
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }
}

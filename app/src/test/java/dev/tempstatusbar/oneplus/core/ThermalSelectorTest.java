package dev.tempstatusbar.oneplus.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ThermalSelectorTest {
    @Test
    public void parsesMillidegreesAndWholeDegrees() {
        assertEquals(45.0f, ThermalSelector.parseThermalValue("45000"), 0.001f);
        assertEquals(45.0f, ThermalSelector.parseThermalValue(" 45000\n"), 0.001f);
        assertEquals(45.0f, ThermalSelector.parseThermalValue("45"), 0.001f);
        assertEquals(-5.0f, ThermalSelector.parseThermalValue("-5000"), 0.001f);
        assertEquals(0.5f, ThermalSelector.parseThermalValue("500"), 0.001f);
        assertNull(ThermalSelector.parseThermalValue(""));
        assertNull(ThermalSelector.parseThermalValue("not-a-number"));
        assertNull(ThermalSelector.parseThermalValue(null));
        assertNull(ThermalSelector.parseThermalValue("999999"));
    }

    @Test
    public void cpuZonesWinOverHotterGpuAndBattery() {
        Float value = ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("gpu-0-0", 82.0f),
                new ThermalSelector.Zone("battery", 44.0f),
                new ThermalSelector.Zone("cpu-0-0", 51.0f),
                new ThermalSelector.Zone("cpu-1-0", 55.0f)));
        assertEquals(55.0f, value, 0.001f);
    }

    @Test
    public void hottestCpuZoneIsReported() {
        assertEquals(63.0f, ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("cpu0", 60.0f),
                new ThermalSelector.Zone("cpu6", 63.0f),
                new ThermalSelector.Zone("cpu7", 59.0f))), 0.001f);
    }

    @Test
    public void fallbackTiersWhenNoCpuNamedZoneExists() {
        assertEquals(57.0f, ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("tsens_tz_sensor3", 57.0f),
                new ThermalSelector.Zone("quiet_therm", 40.0f))), 0.001f);

        assertEquals(61.0f, ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("soc_thermal", 61.0f),
                new ThermalSelector.Zone("tsens_tz_sensor3", 70.0f))), 0.001f);

        // A CPU zone wins over a higher SoC zone, even though its value is lower.
        assertEquals(55.0f, ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("soc_thermal", 71.0f),
                new ThermalSelector.Zone("cpu-0-0", 55.0f))), 0.001f);
    }

    @Test
    public void batteryGpuAndChargerZonesAreIgnored() {
        assertNull(ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("battery", 36.0f),
                new ThermalSelector.Zone("gpu-0-0", 70.0f),
                new ThermalSelector.Zone("pmic", 48.0f),
                new ThermalSelector.Zone("charger", 43.0f),
                new ThermalSelector.Zone("quiet_therm", 40.0f),
                new ThermalSelector.Zone("skin-therm", 41.0f))));
    }

    @Test
    public void invalidReadingsAreFiltered() {
        assertNull(ThermalSelector.selectCpuTemperature(Collections.singletonList(
                new ThermalSelector.Zone("cpu-0-0", 0.0f))));
        assertNull(ThermalSelector.selectCpuTemperature(Collections.singletonList(
                new ThermalSelector.Zone("cpu-0-0", Float.NaN))));
        assertEquals(45.0f, ThermalSelector.selectCpuTemperature(Arrays.asList(
                new ThermalSelector.Zone("cpu-0-0", -5.0f),
                new ThermalSelector.Zone("cpu-0-1", 45.0f),
                new ThermalSelector.Zone("cpu-0-2", 300.0f))), 0.001f);
    }

    @Test
    public void emptyOrNullInputHasNoValue() {
        assertNull(ThermalSelector.selectCpuTemperature(null));
        assertNull(ThermalSelector.selectCpuTemperature(Collections.emptyList()));
    }

    @Test
    public void confidenceClassification() {
        assertEquals(3, ThermalSelector.confidence("cpu-0-0"));
        assertEquals(3, ThermalSelector.confidence("mtktscpu"));
        assertEquals(3, ThermalSelector.confidence("CPU_THERM"));
        assertEquals(2, ThermalSelector.confidence("cluster0"));
        assertEquals(2, ThermalSelector.confidence("soc_thermal"));
        assertEquals(2, ThermalSelector.confidence("mtktsAP"));
        assertEquals(2, ThermalSelector.confidence("ap_therm"));
        assertEquals(1, ThermalSelector.confidence("tsens_tz_sensor0"));
        assertEquals(1, ThermalSelector.confidence("sys_therm"));
        assertEquals(-1, ThermalSelector.confidence("gpu-0-0"));
        assertEquals(-1, ThermalSelector.confidence("battery"));
        assertEquals(-1, ThermalSelector.confidence("quiet_therm"));
        assertEquals(-1, ThermalSelector.confidence("pa_therm0"));
        assertEquals(-1, ThermalSelector.confidence(null));
    }

    @Test
    public void validRange() {
        assertTrue(ThermalSelector.isValidCpuTemperature(1.0f));
        assertTrue(ThermalSelector.isValidCpuTemperature(150.0f));
        assertFalse(ThermalSelector.isValidCpuTemperature(0.9f));
        assertFalse(ThermalSelector.isValidCpuTemperature(150.1f));
        assertFalse(ThermalSelector.isValidCpuTemperature(Float.POSITIVE_INFINITY));
    }
}

package dev.tempstatusbar.oneplus.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TempFormatterTest {
    private static TempSettings defaults() {
        TempSettings settings = new TempSettings();
        settings.normalize();
        return settings;
    }

    @Test
    public void celsiusSingleLineCpuFirstWithoutLabels() {
        TempFormatter.RenderPlan plan = TempFormatter.buildPlan(defaults(), 45.0f, 37.0f);
        assertEquals(1, plan.lineCount());
        assertEquals("45℃ 37℃", plan.plainText);
        assertEquals("45℃ 37℃", plan.lines.get(0).plainText);
        assertEquals("CPU 45 摄氏度，电池 37 摄氏度", plan.accessibilityText);
    }

    @Test
    public void celsiusSingleLineBatteryFirstWithoutLabels() {
        TempSettings settings = defaults();
        settings.cpuFirst = false;
        TempFormatter.RenderPlan plan = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        assertEquals("37℃ 45℃", plan.plainText);
        assertEquals("电池 37 摄氏度，CPU 45 摄氏度", plan.accessibilityText);
    }

    @Test
    public void labelsAndUnitToggle() {
        TempSettings settings = defaults();
        settings.showLabels = true;
        assertEquals("CPU 45℃ BAT 37℃",
                TempFormatter.buildPlan(settings, 45.0f, 37.0f).plainText);

        settings.showUnit = false;
        assertEquals("CPU 45 BAT 37",
                TempFormatter.buildPlan(settings, 45.0f, 37.0f).plainText);
    }

    @Test
    public void fahrenheitConversionAndUnitToggle() {
        TempSettings settings = defaults();
        settings.unit = TempSettings.TemperatureUnit.FAHRENHEIT;
        TempFormatter.RenderPlan plan = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        assertEquals("113℉ 99℉", plan.plainText);
        settings.showUnit = false;
        assertEquals("113 99", TempFormatter.buildPlan(settings, 45.0f, 37.0f).plainText);
    }

    @Test
    public void kelvinConversion() {
        TempSettings settings = defaults();
        settings.unit = TempSettings.TemperatureUnit.KELVIN;
        TempFormatter.RenderPlan plan = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        assertEquals("318K 310K", plan.plainText);
        assertEquals("CPU 318 开尔文，电池 310 开尔文", plan.accessibilityText);
    }

    @Test
    public void doubleLineOrderTopAndBottom() {
        TempSettings settings = defaults();
        settings.layout = TempSettings.LayoutMode.DOUBLE;
        TempFormatter.RenderPlan cpuTop = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        assertEquals(2, cpuTop.lineCount());
        assertEquals("45℃", cpuTop.lines.get(0).plainText);
        assertEquals("37℃", cpuTop.lines.get(1).plainText);
        assertEquals("45℃\n37℃", cpuTop.plainText);

        settings.cpuFirst = false;
        TempFormatter.RenderPlan batteryTop = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        assertEquals("37℃", batteryTop.lines.get(0).plainText);
        assertEquals("45℃", batteryTop.lines.get(1).plainText);

        settings.showLabels = true;
        settings.cpuFirst = true;
        TempFormatter.RenderPlan labelled = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        assertEquals("CPU 45℃", labelled.lines.get(0).plainText);
        assertEquals("BAT 37℃", labelled.lines.get(1).plainText);
    }

    @Test
    public void unavailableSensorUsesPlaceholders() {
        TempSettings settings = defaults();
        TempFormatter.RenderPlan plan = TempFormatter.buildPlan(settings, null, 37.0f);
        assertEquals("--℃ 37℃", plan.plainText);

        settings.showLabels = true;
        settings.showUnit = false;
        TempFormatter.RenderPlan noUnit = TempFormatter.buildPlan(settings, Float.NaN, null);
        assertEquals("CPU -- BAT --", noUnit.plainText);
    }

    @Test
    public void unitPartsAreMarkedForFallbackFont() {
        TempSettings settings = defaults();
        TempFormatter.RenderPlan plan = TempFormatter.buildPlan(settings, 45.0f, 37.0f);
        boolean unitPart = false;
        for (TempFormatter.RenderPart part : plan.lines.get(0).parts) {
            if (part.unit) {
                unitPart = true;
                assertEquals("℃", part.text);
            }
        }
        assertTrue(unitPart);

        settings.showUnit = false;
        for (TempFormatter.RenderPart part :
                TempFormatter.buildPlan(settings, 45.0f, 37.0f).lines.get(0).parts) {
            assertFalse(part.unit);
        }
    }

    @Test
    public void halfDegreeCelsiusRoundsAwayFromZero() {
        assertEquals("46", TempFormatter.formatValue(45.5f, TempSettings.TemperatureUnit.CELSIUS));
        assertEquals("0", TempFormatter.formatValue(-0.4f, TempSettings.TemperatureUnit.CELSIUS));
        assertEquals("-10", TempFormatter.formatValue(-9.6f, TempSettings.TemperatureUnit.CELSIUS));
    }
}

package dev.tempstatusbar.oneplus.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TempSettingsTest {
    @Test
    public void defaultsMatchProductDecision() {
        TempSettings settings = new TempSettings();
        assertTrue(settings.enabled);
        assertEquals(TempSettings.LayoutMode.SINGLE, settings.layout);
        assertTrue(settings.cpuFirst);
        assertEquals(TempSettings.TemperatureUnit.CELSIUS, settings.unit);
        assertTrue(settings.showUnit);
        assertEquals(TempSettings.Alignment.LEFT, settings.alignment);
        assertEquals(TempSettings.Placement.RIGHT, settings.placement);
        assertEquals(12f, settings.fontSizeDp, 0.001f);
        assertEquals(500, settings.fontWeight);
        assertEquals(0f, settings.lineSpacingDp, 0.001f);
        assertEquals(64f, settings.boxWidthDp, 0.001f);
    }

    @Test
    public void lineSpacingIsClampedAndSnappedToHalfDpSteps() {
        TempSettings settings = new TempSettings();
        settings.lineSpacingDp = 99f;
        settings.normalize();
        assertEquals(8f, settings.lineSpacingDp, 0.001f);

        settings.lineSpacingDp = -99f;
        settings.normalize();
        assertEquals(-10f, settings.lineSpacingDp, 0.001f);

        settings.lineSpacingDp = 1.3f;
        settings.normalize();
        assertEquals(1.5f, settings.lineSpacingDp, 0.001f);

        settings.lineSpacingDp = -1.3f;
        settings.normalize();
        assertEquals(-1.5f, settings.lineSpacingDp, 0.001f);

        settings.lineSpacingDp = Float.NaN;
        settings.normalize();
        assertEquals(0f, settings.lineSpacingDp, 0.001f);
    }

    @Test
    public void normalizeClampsAndStepsValues() {
        TempSettings settings = new TempSettings();
        settings.fontSizeDp = 99f;
        settings.fontWeight = 550;
        settings.boxWidthDp = -5f;
        settings.revision = -5L;
        settings.fontRev = null;
        settings.fontName = null;
        settings.normalize();
        assertEquals(18f, settings.fontSizeDp, 0.001f);
        assertEquals(600, settings.fontWeight);
        assertEquals(0f, settings.boxWidthDp, 0.001f);
        assertEquals(0L, settings.revision);
        assertEquals("", settings.fontRev);
        assertEquals("", settings.fontName);

        settings.fontSizeDp = 12.3f;
        settings.boxWidthDp = 64.6f;
        settings.fontWeight = 3000;
        settings.normalize();
        assertEquals(12.5f, settings.fontSizeDp, 0.001f);
        assertEquals(65f, settings.boxWidthDp, 0.001f);
        assertEquals(900, settings.fontWeight);

        settings.fontSizeDp = 2f;
        settings.boxWidthDp = 0f;
        settings.normalize();
        assertEquals(5f, settings.fontSizeDp, 0.001f);
        assertEquals(0f, settings.boxWidthDp, 0.001f);

        settings.fontWeight = 10;
        settings.normalize();
        assertEquals(300, settings.fontWeight);

        settings.fontSizeDp = Float.NaN;
        settings.boxWidthDp = Float.POSITIVE_INFINITY;
        settings.normalize();
        assertEquals(12f, settings.fontSizeDp, 0.001f);
        assertEquals(64f, settings.boxWidthDp, 0.001f);
    }

    @Test
    public void copyIsIndependent() {
        TempSettings original = new TempSettings();
        original.fontName = "consola.ttf";
        original.revision = 42L;
        original.lineSpacingDp = 2.5f;
        TempSettings copy = original.copy();
        copy.enabled = false;
        copy.boxWidthDp = 100f;
        copy.fontName = "other.ttf";
        copy.lineSpacingDp = -1f;
        assertTrue(original.enabled);
        assertEquals(64f, original.boxWidthDp, 0.001f);
        assertEquals(2.5f, original.lineSpacingDp, 0.001f);
        assertEquals("consola.ttf", original.fontName);
        assertEquals(42L, copy.revision);
    }

    @Test
    public void enumParsingFallsBackSafely() {
        assertEquals(TempSettings.LayoutMode.SINGLE,
                TempSettings.LayoutMode.parse("bad", TempSettings.LayoutMode.SINGLE));
        assertEquals(TempSettings.TemperatureUnit.FAHRENHEIT,
                TempSettings.TemperatureUnit.parse("f", TempSettings.TemperatureUnit.CELSIUS));
        assertEquals(TempSettings.Alignment.RIGHT,
                TempSettings.Alignment.parse("right", TempSettings.Alignment.LEFT));
        assertEquals(TempSettings.Placement.LEFT,
                TempSettings.Placement.parse(null, TempSettings.Placement.LEFT));
    }
}

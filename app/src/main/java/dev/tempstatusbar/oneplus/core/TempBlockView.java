package dev.tempstatusbar.oneplus.core;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/**
 * Draws the temperature readout in a fixed-width box. The same view is used in the real status bar
 * and in the settings preview, so spacing and alignment match exactly.
 */
public final class TempBlockView extends View {
    private TempSettings settings = new TempSettings();
    private Float cpuCelsius;
    private Float batteryCelsius;
    private TempFormatter.RenderPlan plan;

    private Typeface baseTypeface = Typeface.MONOSPACE;
    private final Paint textPaint;
    private final Paint unitPaint;
    private final Paint framePaint;

    private int textColor = Color.WHITE;
    private boolean previewFrame;
    private WeakReference<TextView> colorSource;
    private boolean colorWatcherAttached;

    private final ViewTreeObserver.OnPreDrawListener colorPreDraw = new ViewTreeObserver.OnPreDrawListener() {
        @Override
        public boolean onPreDraw() {
            updateColorFromSource();
            return true;
        }
    };

    public TempBlockView(Context context) {
        this(context, null);
    }

    public TempBlockView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        textPaint.setStyle(Paint.Style.FILL);
        textPaint.setTypeface(Typeface.MONOSPACE);

        unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        unitPaint.setStyle(Paint.Style.FILL);
        unitPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

        framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setStrokeWidth(dp(1f));
        framePaint.setPathEffect(new DashPathEffect(new float[]{dp(3f), dp(2.5f)}, 0f));

        rebuildTypography();
        rebuildPlan();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** Replaces the base font (Consolas, a system font, or the bundled monospaced fallback). */
    public void setBaseTypeface(Typeface typeface) {
        Typeface next = typeface == null ? Typeface.MONOSPACE : typeface;
        if (next == baseTypeface) {
            return;
        }
        baseTypeface = next;
        rebuildTypography();
        invalidate();
    }

    public Typeface getBaseTypeface() {
        return baseTypeface;
    }

    public void applyConfig(TempSettings next) {
        TempSettings clean = next == null ? new TempSettings() : next.copy();
        clean.normalize();
        settings = clean;
        // A zero-width placeholder is effectively hidden and should not be announced.
        setImportantForAccessibility(settings.boxWidthDp > 0f
                ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
        rebuildTypography();
        rebuildPlan();
        requestLayout();
        invalidate();
    }

    public TempSettings getConfig() {
        return settings.copy();
    }

    public void setTemperatures(Float cpuCelsius, Float batteryCelsius) {
        this.cpuCelsius = cpuCelsius;
        this.batteryCelsius = batteryCelsius;
        rebuildPlan();
    }

    public void setTextColor(int color) {
        if (textColor == color) {
            return;
        }
        applyTextColor(color);
    }

    private void applyTextColor(int color) {
        textColor = color;
        if (textPaint != null) {
            textPaint.setColor(color);
            unitPaint.setColor(color);
        }
        invalidate();
    }

    public int getTextColor() {
        return textColor;
    }

    /** Shows a dashed outline around the occupied box (preview only). */
    public void setPreviewFrame(boolean show) {
        if (previewFrame == show) {
            return;
        }
        previewFrame = show;
        invalidate();
    }

    /**
     * Makes the text color follow a native status-bar view (the real clock). This keeps the
     * readout readable when the wallpaper or the bar appearance switches between light and dark.
     */
    public void setColorSource(TextView source) {
        if (source == null) {
            colorSource = null;
            detachColorWatcher();
            return;
        }
        TextView current = colorSource == null ? null : colorSource.get();
        if (current == source) {
            return;
        }
        colorSource = new WeakReference<>(source);
        updateColorFromSource();
        if (isAttachedToWindow()) {
            attachColorWatcher();
        }
        invalidate();
    }

    private void updateColorFromSource() {
        TextView source = colorSource == null ? null : colorSource.get();
        if (source == null) {
            return;
        }
        int color = source.getCurrentTextColor();
        if (color != textColor) {
            applyTextColor(color);
        }
    }

    private void attachColorWatcher() {
        if (colorWatcherAttached || colorSource == null) {
            return;
        }
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer.isAlive()) {
            observer.addOnPreDrawListener(colorPreDraw);
            colorWatcherAttached = true;
        }
    }

    private void detachColorWatcher() {
        if (!colorWatcherAttached) {
            return;
        }
        ViewTreeObserver observer = getViewTreeObserver();
        if (observer.isAlive()) {
            observer.removeOnPreDrawListener(colorPreDraw);
        }
        colorWatcherAttached = false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (colorSource != null) {
            attachColorWatcher();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        detachColorWatcher();
        super.onDetachedFromWindow();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        rebuildTypography();
        requestLayout();
        invalidate();
    }

    private void rebuildTypography() {
        int weight = settings.fontWeight;
        Typeface base = baseTypeface == null ? Typeface.MONOSPACE : baseTypeface;
        Typeface weighted;
        try {
            weighted = Typeface.create(base, weight, false);
        } catch (RuntimeException unsupported) {
            weighted = base;
        }
        if (weighted == null) {
            weighted = base;
        }
        textPaint.setTypeface(weighted);
        textPaint.setTextSize(dp(settings.fontSizeDp));
        // Android has no true variable weight for static fonts such as Consolas. Synthetic bold
        // above medium weight keeps the weight slider meaningful for imported fonts too.
        textPaint.setFakeBoldText(weight >= 600);
        textPaint.setColor(textColor);

        unitPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        unitPaint.setTextSize(dp(settings.fontSizeDp));
        unitPaint.setFakeBoldText(weight >= 600);
        unitPaint.setColor(textColor);

        framePaint.setStrokeWidth(dp(1f));
        framePaint.setPathEffect(new DashPathEffect(new float[]{dp(3f), dp(2.5f)}, 0f));
    }

    private void rebuildPlan() {
        plan = TempFormatter.buildPlan(settings, cpuCelsius, batteryCelsius);
        setContentDescription(plan.accessibilityText);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredWidth = Math.round(dp(settings.boxWidthDp));
        float fontPx = dp(settings.fontSizeDp);
        int lines = settings.layout == TempSettings.LayoutMode.DOUBLE ? 2 : 1;
        float extraSpacing = lines == 2 ? Math.max(0f, dp(settings.lineSpacingDp)) : 0f;
        int desiredHeight = Math.max(Math.round(dp(24f)),
                (int) Math.ceil(lines * fontPx * 1.10f + dp(2f) + extraSpacing));

        int width = resolveSize(desiredWidth, widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);
        int height;
        if (heightMode == MeasureSpec.EXACTLY) {
            height = heightSize;
        } else if (heightMode == MeasureSpec.AT_MOST) {
            height = Math.min(desiredHeight, heightSize);
        } else {
            height = desiredHeight;
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (plan == null) {
            return;
        }
        final int width = getWidth();
        final int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        Paint.FontMetrics fm = textPaint.getFontMetrics();
        float textHeight = fm.descent - fm.ascent;
        int lineCount = plan.lines.size();
        float slotHeight = height / (float) lineCount;
        // Extra two-line spacing grows symmetrically around the centre of the view. With the
        // default 0 dp this produces exactly the original two-slot layout.
        float halfSpacingShift = lineCount == 2 ? dp(settings.lineSpacingDp) / 2f : 0f;

        for (int lineIndex = 0; lineIndex < lineCount; lineIndex++) {
            TempFormatter.RenderLine line = plan.lines.get(lineIndex);
            float lineWidth = measureLine(line);
            float x = settings.alignment == TempSettings.Alignment.LEFT
                    ? 0f : (width - lineWidth);
            float baseline = lineIndex * slotHeight
                    + (slotHeight - textHeight) / 2f - fm.ascent;
            if (lineCount == 2) {
                baseline += lineIndex == 0 ? -halfSpacingShift : halfSpacingShift;
            }
            drawLine(canvas, line, x, baseline);
        }

        if (previewFrame) {
            float inset = framePaint.getStrokeWidth() / 2f;
            framePaint.setColor(Color.argb(150, Color.red(textColor), Color.green(textColor), Color.blue(textColor)));
            canvas.drawRect(inset, inset, width - inset, height - inset, framePaint);
        }
    }

    private float measureLine(TempFormatter.RenderLine line) {
        float total = 0f;
        for (TempFormatter.RenderPart part : line.parts) {
            total += paintFor(part).measureText(part.text);
        }
        return total;
    }

    private void drawLine(Canvas canvas, TempFormatter.RenderLine line, float startX, float baseline) {
        float x = startX;
        for (TempFormatter.RenderPart part : line.parts) {
            Paint paint = paintFor(part);
            canvas.drawText(part.text, x, baseline, paint);
            x += paint.measureText(part.text);
        }
    }

    private Paint paintFor(TempFormatter.RenderPart part) {
        if (part.unit) {
            // Consolas (and many Latin monospace fonts) have ° but not the precomposed ℃ / ℉.
            // Draw those glyphs with the platform's fallback-capable sans-serif family.
            boolean mainHasGlyph;
            try {
                mainHasGlyph = textPaint.hasGlyph(part.text);
            } catch (RuntimeException ignored) {
                mainHasGlyph = false;
            }
            return mainHasGlyph ? textPaint : unitPaint;
        }
        return textPaint;
    }

    /** Read-only helper for the preview and tests: the text currently laid out. */
    public String getRenderedText() {
        return plan == null ? "" : plan.plainText;
    }
}

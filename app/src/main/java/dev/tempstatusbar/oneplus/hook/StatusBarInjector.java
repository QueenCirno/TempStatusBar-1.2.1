package dev.tempstatusbar.oneplus.hook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.tempstatusbar.oneplus.core.TempBlockView;
import dev.tempstatusbar.oneplus.core.TempSettings;
import dev.tempstatusbar.oneplus.core.TempStatusBarContract;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Finds the real, collapsed status bar and inserts the temperature block into its existing
 * horizontal layout. No OEM private class is required at compile time; all relationships are
 * discovered through stable AOSP/Oplus view ids and view types at runtime.
 */
final class StatusBarInjector {
    private StatusBarInjector() {
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, Boolean> ROOTS = new WeakHashMap<>();
    private static final WeakHashMap<TempBlockView, Boolean> BLOCKS = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> WATCHING = new WeakHashMap<>();
    private static final WeakHashMap<TempBlockView, TempSettings.Placement> PLACEMENTS = new WeakHashMap<>();
    private static final Map<String, Integer> ID_CACHE = new HashMap<>();

    private static Supplier<SharedPreferences> remoteSource;
    private static RemoteFileSource remoteFileSource;
    private static SettingsRepository settingsRepository;
    private static TemperatureService temperatureService;
    private static TempSettings currentSettings = new TempSettings();
    private static Typeface currentTypeface = Typeface.MONOSPACE;
    private static boolean ensureScheduled;
    private static boolean noAnchorLogged;
    private static boolean injectionLogged;

    private static final Runnable ENSURE_ALL = StatusBarInjector::ensureAll;

    private static final View.OnAttachStateChangeListener ROOT_ATTACH =
            new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    scheduleEnsure();
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    // A temporary detach (configuration change, window recreation) re-attaches;
                    // the attach callback schedules a fresh lookup.
                }
            };

    private static final View.OnAttachStateChangeListener BLOCK_ATTACH =
            new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    if (v instanceof TempBlockView) {
                        BLOCKS.put((TempBlockView) v, Boolean.TRUE);
                    }
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    if (v instanceof TempBlockView) {
                        TempBlockView block = (TempBlockView) v;
                        BLOCKS.remove(block);
                        PLACEMENTS.remove(block);
                        // If a host controller removed our view, put it back. Intentional removals
                        // caused by settings changes are harmless because a following ensure pass
                        // sees the authoritative configuration.
                        scheduleEnsure();
                    }
                }
            };

    private static final ViewTreeObserver.OnGlobalLayoutListener GLOBAL_LAYOUT =
            StatusBarInjector::scheduleEnsure;

    private static final class Insertion {
        final ViewGroup parent;
        final int index;
        final String reason;

        Insertion(ViewGroup parent, int index, String reason) {
            this.parent = parent;
            this.index = index;
            this.reason = reason;
        }
    }

    static void setRemoteSource(Supplier<SharedPreferences> source, RemoteFileSource fileSource) {
        remoteSource = source;
        remoteFileSource = fileSource;
    }

    /** Called by the constructor hooks. May arrive off the main thread only in theory. */
    static void onPotentialRoot(View root) {
        if (!(root instanceof ViewGroup)) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> onPotentialRoot(root));
            return;
        }
        try {
            ensureEnvironment(root.getContext());
            if (!ROOTS.containsKey(root)) {
                ROOTS.put(root, Boolean.TRUE);
                root.addOnAttachStateChangeListener(ROOT_ATTACH);
            }
            scheduleEnsure();
        } catch (Throwable failed) {
            Log.w(TempStatusBarContract.LOG_TAG, "Could not track a status bar view", failed);
        }
    }

    private static void ensureEnvironment(Context viewContext) {
        if (settingsRepository != null || viewContext == null) {
            return;
        }
        try {
            temperatureService = new TemperatureService(viewContext);
            temperatureService.addListener(StatusBarInjector::onTemperature);
            settingsRepository = new SettingsRepository(viewContext, remoteSource, remoteFileSource,
                    MAIN, StatusBarInjector::onSettings);
            settingsRepository.start();
        } catch (Throwable failed) {
            Log.w(TempStatusBarContract.LOG_TAG, "Could not initialize temperature settings", failed);
        }
    }

    private static void onSettings(TempSettings settings, Typeface baseTypeface) {
        if (settings == null) {
            return;
        }
        currentSettings = settings.copy();
        currentSettings.normalize();
        currentTypeface = baseTypeface == null ? Typeface.MONOSPACE : baseTypeface;
        if (temperatureService != null) {
            temperatureService.setCpuSamplingEnabled(currentSettings.enabled);
        }
        syncAllRoots();
    }

    private static void onTemperature(Float cpuCelsius, Float batteryCelsius) {
        if (BLOCKS.isEmpty()) {
            return;
        }
        for (TempBlockView block : new ArrayList<>(BLOCKS.keySet())) {
            try {
                block.setTemperatures(cpuCelsius, batteryCelsius);
            } catch (RuntimeException failed) {
                Log.w(TempStatusBarContract.LOG_TAG, "Could not update a temperature view", failed);
            }
        }
    }

    private static void scheduleEnsure() {
        if (ensureScheduled) {
            return;
        }
        ensureScheduled = true;
        MAIN.post(ENSURE_ALL);
    }

    private static void ensureAll() {
        ensureScheduled = false;
        if (ROOTS.isEmpty()) {
            return;
        }
        for (View root : new ArrayList<>(ROOTS.keySet())) {
            try {
                ensureRoot(root);
            } catch (Throwable failed) {
                Log.w(TempStatusBarContract.LOG_TAG, "Status bar injection pass failed", failed);
            }
        }
    }

    /** Called on the main thread. */
    private static void ensureRoot(View candidate) {
        if (!(candidate instanceof ViewGroup) || !candidate.isAttachedToWindow()) {
            return;
        }
        ViewGroup root = scopeRoot((ViewGroup) candidate);
        TempBlockView existing = findBlock(candidate);
        if (!currentSettings.enabled) {
            if (existing != null) {
                removeBlock(existing);
            }
            stopWatching(root);
            return;
        }
        if (existing != null) {
            if (placementOf(existing) != currentSettings.placement) {
                removeBlock(existing);
                existing = null;
            }
        }
        if (existing != null) {
            // The root may have been detached while settings or the font changed, so refresh an
            // already present block here as well. bindBlock only relayouts when values differ.
            bindBlock(existing, root);
            stopWatching(root);
            return;
        }
        Insertion insertion = findInsertion(root, currentSettings.placement);
        if (insertion == null) {
            watchForAnchor(root);
            return;
        }
        inject(root, insertion);
        stopWatching(root);
    }

    private static void syncAllRoots() {
        if (ROOTS.isEmpty()) {
            return;
        }
        for (View root : new ArrayList<>(ROOTS.keySet())) {
            try {
                syncRoot(root);
            } catch (Throwable failed) {
                Log.w(TempStatusBarContract.LOG_TAG, "Could not apply temperature settings", failed);
            }
        }
    }

    private static void syncRoot(View candidate) {
        if (!(candidate instanceof ViewGroup) || !candidate.isAttachedToWindow()) {
            return;
        }
        ViewGroup root = scopeRoot((ViewGroup) candidate);
        TempBlockView existing = findBlock(candidate);
        if (!currentSettings.enabled) {
            if (existing != null) {
                removeBlock(existing);
            }
            stopWatching(root);
            return;
        }
        if (existing != null && placementOf(existing) != currentSettings.placement) {
            removeBlock(existing);
            existing = null;
        }
        if (existing != null) {
            bindBlock(existing, root);
            stopWatching(root);
            return;
        }
        Insertion insertion = findInsertion(root, currentSettings.placement);
        if (insertion == null) {
            watchForAnchor(root);
            return;
        }
        inject(root, insertion);
        stopWatching(root);
    }

    private static TempSettings.Placement placementOf(TempBlockView block) {
        TempSettings.Placement placement = PLACEMENTS.get(block);
        return placement == null ? TempSettings.Placement.LEFT : placement;
    }

    private static void inject(ViewGroup root, Insertion insertion) {
        TempBlockView block = new TempBlockView(root.getContext());
        block.setTag(TempStatusBarContract.VIEW_TAG);
        block.addOnAttachStateChangeListener(BLOCK_ATTACH);
        bindBlock(block, root);
        int index = Math.max(0, Math.min(insertion.index, insertion.parent.getChildCount()));
        LinearLayout.LayoutParams params = makeLayoutParams(block, currentSettings);
        insertion.parent.addView(block, index, params);
        BLOCKS.put(block, Boolean.TRUE);
        PLACEMENTS.put(block, currentSettings.placement);
        if (!injectionLogged) {
            injectionLogged = true;
            Log.i(TempStatusBarContract.LOG_TAG, "Temperature view injected into "
                    + insertion.parent.getClass().getSimpleName() + " via " + insertion.reason
                    + " at index " + index);
        }
    }

    private static LinearLayout.LayoutParams makeLayoutParams(TempBlockView block, TempSettings settings) {
        int width = Math.max(0, Math.round(settings.boxWidthDp
                * block.getResources().getDisplayMetrics().density));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width,
                ViewGroup.LayoutParams.MATCH_PARENT);
        params.gravity = Gravity.CENTER_VERTICAL;
        // A tiny outside gap keeps the readout from touching the clock or the first system icon.
        // The configured width is still the exact width of the text box itself. At 0 dp the box
        // is zero-width and also contributes no outside gap.
        int gap = width > 0
                ? Math.max(1, Math.round(2f * block.getResources().getDisplayMetrics().density)) : 0;
        params.setMarginStart(gap);
        params.setMarginEnd(gap);
        return params;
    }

    private static void bindBlock(TempBlockView block, ViewGroup root) {
        TempSettings blockConfig = block.getConfig();
        boolean configChanged = !blockConfig.toString().equals(currentSettings.toString());
        if (configChanged || block.getBaseTypeface() != currentTypeface) {
            block.setBaseTypeface(currentTypeface);
            block.applyConfig(currentSettings);
        }
        updateWidth(block);
        if (temperatureService != null) {
            block.setTemperatures(temperatureService.getCpuCelsius(),
                    temperatureService.getBatteryCelsius());
        }
        block.setColorSource(findClock(root));
        BLOCKS.put(block, Boolean.TRUE);
        PLACEMENTS.put(block, currentSettings.placement);
    }

    private static void updateWidth(TempBlockView block) {
        if (!(block.getParent() instanceof ViewGroup)) {
            return;
        }
        ViewGroup.LayoutParams raw = block.getLayoutParams();
        if (!(raw instanceof LinearLayout.LayoutParams)) {
            return;
        }
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) raw;
        int width = Math.max(0, Math.round(currentSettings.boxWidthDp
                * block.getResources().getDisplayMetrics().density));
        int gap = width > 0
                ? Math.max(1, Math.round(2f * block.getResources().getDisplayMetrics().density)) : 0;
        if (params.width != width || params.height != ViewGroup.LayoutParams.MATCH_PARENT
                || params.gravity != Gravity.CENTER_VERTICAL
                || params.getMarginStart() != gap || params.getMarginEnd() != gap) {
            params.width = width;
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            params.gravity = Gravity.CENTER_VERTICAL;
            params.setMarginStart(gap);
            params.setMarginEnd(gap);
            block.setLayoutParams(params);
        }
    }

    private static TempBlockView findBlock(View root) {
        if (!(root instanceof ViewGroup)) {
            return null;
        }
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof TempBlockView
                    && TempStatusBarContract.VIEW_TAG.equals(child.getTag())) {
                return (TempBlockView) child;
            }
            if (child instanceof ViewGroup) {
                TempBlockView nested = findBlock(child);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private static void removeBlock(TempBlockView block) {
        BLOCKS.remove(block);
        PLACEMENTS.remove(block);
        if (block.getParent() instanceof ViewGroup) {
            ((ViewGroup) block.getParent()).removeView(block);
        }
    }

    private static void watchForAnchor(ViewGroup root) {
        if (!WATCHING.containsKey(root)) {
            try {
                ViewTreeObserver observer = root.getViewTreeObserver();
                if (observer.isAlive()) {
                    observer.addOnGlobalLayoutListener(GLOBAL_LAYOUT);
                    WATCHING.put(root, Boolean.TRUE);
                }
            } catch (RuntimeException ignored) {
                // ensureAll is still scheduled from constructor/attach callbacks.
            }
        }
        if (!noAnchorLogged) {
            noAnchorLogged = true;
            Log.i(TempStatusBarContract.LOG_TAG,
                    "Status bar anchors are not inflated yet; waiting for the next layout");
        }
        // Deliberately do not re-post ensureAll here: the global-layout listener (or the next
        // attach callback) drives retries. Re-posting while the anchor is still missing would spin.
    }

    private static void stopWatching(ViewGroup root) {
        if (WATCHING.remove(root) != null) {
            try {
                ViewTreeObserver observer = root.getViewTreeObserver();
                if (observer.isAlive()) {
                    observer.removeOnGlobalLayoutListener(GLOBAL_LAYOUT);
                }
            } catch (RuntimeException ignored) {
                // The observer died with its window; nothing to remove.
            }
        }
    }

    /**
     * For a StatusBarWindowView, confine the search to the real PhoneStatusBarView so identical
     * ids inside the quick-settings/control-center "fake" status bar can never be matched.
     */
    private static ViewGroup scopeRoot(ViewGroup candidate) {
        String className = candidate.getClass().getName();
        if (!className.contains("StatusBarWindowView")) {
            return candidate;
        }
        ViewGroup real = findPhoneStatusBarView(candidate, 0);
        return real == null ? candidate : real;
    }

    private static ViewGroup findPhoneStatusBarView(ViewGroup group, int depth) {
        if (depth > 16) {
            return null;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof ViewGroup)) {
                continue;
            }
            if (child.getClass().getName().endsWith(".PhoneStatusBarView")) {
                return (ViewGroup) child;
            }
            ViewGroup nested = findPhoneStatusBarView((ViewGroup) child, depth + 1);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    private static Insertion findInsertion(ViewGroup root, TempSettings.Placement placement) {
        if (placement == TempSettings.Placement.RIGHT) {
            Insertion right = findRightInsertion(root);
            if (right != null) {
                return right;
            }
            // A missing end side (for example a stripped-down ROM) should not make the readout
            // disappear. Fall back to the start side and keep the rest of the configuration.
            Log.i(TempStatusBarContract.LOG_TAG,
                    "End-side anchor unavailable; placing the temperature view on the start side");
        }
        return findLeftInsertion(root);
    }

    private static Insertion findLeftInsertion(ViewGroup root) {
        TextView clock = findClock(root);
        View notificationArea = findById(root, "notification_icon_area");
        if (notificationArea == null) {
            notificationArea = findById(root, "notification_icon_area_inner");
        }

        if (clock != null) {
            Insertion direct = insertionAfter(root, clock, true);
            if (direct != null) {
                return direct;
            }
            Insertion ancestor = insertionAfter(root, clock, false);
            if (ancestor != null) {
                return ancestor;
            }
        }

        if (notificationArea != null) {
            ViewGroup directParent = notificationArea.getParent() instanceof ViewGroup
                    ? (ViewGroup) notificationArea.getParent() : null;
            if (directParent != null && isHorizontalLinear(directParent)
                    && directParent != root) {
                if (clock != null && clock.getParent() == directParent) {
                    return new Insertion(directParent, directParent.indexOfChild(clock) + 1,
                            "clock+notification row");
                }
                return new Insertion(directParent, directParent.indexOfChild(notificationArea),
                        "notification area row");
            }
        }

        String[] startIds = {
                "status_bar_start_side_except_heads_up",
                "status_bar_left_side",
                "status_bar_start_side_content",
                "status_bar_start_side_container"
        };
        for (String id : startIds) {
            View container = findById(root, id);
            Insertion insertion = insertionInStartContainer(root, container, clock, notificationArea);
            if (insertion != null) {
                return insertion;
            }
        }
        return null;
    }

    private static Insertion insertionInStartContainer(ViewGroup root, View container, TextView clock,
                                                      View notificationArea) {
        if (container == null || !(container instanceof ViewGroup)) {
            return null;
        }
        ViewGroup group = (ViewGroup) container;
        if (!isHorizontalLinear(group)) {
            // A FrameLayout wrapper often contains the real horizontal row.
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup && isHorizontalLinear((ViewGroup) child)
                        && child != root) {
                    ViewGroup row = (ViewGroup) child;
                    if (clock != null && clock.getParent() == row) {
                        return new Insertion(row, row.indexOfChild(clock) + 1, "start container child");
                    }
                    if (notificationArea != null && notificationArea.getParent() == row) {
                        return new Insertion(row, row.indexOfChild(notificationArea),
                                "start container child");
                    }
                    return new Insertion(row, row.getChildCount(), "start container child");
                }
            }
            return null;
        }
        if (group == root) {
            return null;
        }
        if (clock != null && clock.getParent() == group) {
            return new Insertion(group, group.indexOfChild(clock) + 1, "start container");
        }
        if (notificationArea != null && notificationArea.getParent() == group) {
            return new Insertion(group, group.indexOfChild(notificationArea), "start container");
        }
        return new Insertion(group, group.getChildCount(), "start container");
    }

    private static Insertion findRightInsertion(ViewGroup root) {
        View endContent = findById(root, "status_bar_end_side_content");
        View systemIcons = findById(root, "system_icons");
        if (endContent instanceof ViewGroup && isHorizontalLinear((ViewGroup) endContent)
                && endContent != root) {
            ViewGroup row = (ViewGroup) endContent;
            int index = 0;
            if (systemIcons != null && systemIcons.getParent() == row) {
                index = row.indexOfChild(systemIcons);
            }
            return new Insertion(row, index, "end side content");
        }
        if (systemIcons != null) {
            Insertion before = insertionBefore(root, systemIcons, true);
            if (before != null) {
                return before;
            }
            ViewGroup parent = systemIcons.getParent() instanceof ViewGroup
                    ? (ViewGroup) systemIcons.getParent() : null;
            if (parent != null && isHorizontalLinear(parent) && parent != root) {
                return new Insertion(parent, parent.indexOfChild(systemIcons), "system icons row");
            }
        }
        View statusIcons = findById(root, "statusIcons");
        if (statusIcons != null) {
            ViewGroup parent = statusIcons.getParent() instanceof ViewGroup
                    ? (ViewGroup) statusIcons.getParent() : null;
            if (parent != null && isHorizontalLinear(parent) && parent != root) {
                return new Insertion(parent, parent.indexOfChild(statusIcons), "status icons row");
            }
        }
        if (endContent != null) {
            Insertion before = insertionBefore(root, endContent, true);
            if (before != null) {
                return before;
            }
        }
        return null;
    }

    /** Inserts immediately after an anchor, directly or through the nearest horizontal row. */
    private static Insertion insertionAfter(ViewGroup root, View anchor, boolean directOnly) {
        if (directOnly) {
            ViewGroup parent = anchor.getParent() instanceof ViewGroup
                    ? (ViewGroup) anchor.getParent() : null;
            if (parent != null && parent != root && isHorizontalLinear(parent)) {
                return new Insertion(parent, parent.indexOfChild(anchor) + 1, "clock row");
            }
            return null;
        }
        View child = anchor;
        ViewGroup parent = anchor.getParent() instanceof ViewGroup
                ? (ViewGroup) anchor.getParent() : null;
        int depth = 0;
        while (parent != null && parent != root && depth < 5) {
            if (isHorizontalLinear(parent)) {
                return new Insertion(parent, parent.indexOfChild(child) + 1, "clock ancestor row");
            }
            child = parent;
            parent = parent.getParent() instanceof ViewGroup ? (ViewGroup) parent.getParent() : null;
            depth++;
        }
        return null;
    }

    /** Inserts immediately before an anchor, directly or through the nearest horizontal row. */
    private static Insertion insertionBefore(ViewGroup root, View anchor, boolean directOnly) {
        if (directOnly) {
            ViewGroup parent = anchor.getParent() instanceof ViewGroup
                    ? (ViewGroup) anchor.getParent() : null;
            if (parent != null && parent != root && isHorizontalLinear(parent)) {
                return new Insertion(parent, parent.indexOfChild(anchor), "anchor row");
            }
            return null;
        }
        View child = anchor;
        ViewGroup parent = anchor.getParent() instanceof ViewGroup
                ? (ViewGroup) anchor.getParent() : null;
        int depth = 0;
        while (parent != null && parent != root && depth < 5) {
            if (isHorizontalLinear(parent)) {
                return new Insertion(parent, parent.indexOfChild(child), "anchor ancestor row");
            }
            child = parent;
            parent = parent.getParent() instanceof ViewGroup ? (ViewGroup) parent.getParent() : null;
            depth++;
        }
        return null;
    }

    private static boolean isHorizontalLinear(ViewGroup group) {
        return group instanceof LinearLayout && group != null
                && ((LinearLayout) group).getOrientation() == LinearLayout.HORIZONTAL;
    }

    private static TextView findClock(ViewGroup root) {
        int id = resolveId(root.getContext(), "clock");
        if (id != 0) {
            View view = root.findViewById(id);
            if (view instanceof TextView) {
                return (TextView) view;
            }
        }
        return findClockRecursive(root, 0);
    }

    private static TextView findClockRecursive(ViewGroup group, int depth) {
        if (depth > 12) {
            return null;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof TempBlockView) {
                continue;
            }
            if (child instanceof TextView) {
                String className = child.getClass().getName();
                String simple = className.substring(className.lastIndexOf('.') + 1);
                if (simple.toLowerCase(java.util.Locale.ROOT).contains("clock")) {
                    return (TextView) child;
                }
                if (child.getId() != 0) {
                    try {
                        if ("clock".equals(child.getResources().getResourceEntryName(child.getId()))) {
                            return (TextView) child;
                        }
                    } catch (RuntimeException ignored) {
                        // Unknown id; not a clock resource.
                    }
                }
            }
            if (child instanceof ViewGroup) {
                TextView nested = findClockRecursive((ViewGroup) child, depth + 1);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private static View findById(ViewGroup root, String name) {
        int id = resolveId(root.getContext(), name);
        if (id == 0) {
            return null;
        }
        try {
            return root.findViewById(id);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static int resolveId(Context context, String name) {
        if (context == null) {
            return 0;
        }
        Integer cached = ID_CACHE.get(name);
        if (cached != null) {
            return cached;
        }
        int id = 0;
        try {
            id = context.getResources().getIdentifier(name, "id",
                    TempStatusBarContract.SYSTEM_UI_PACKAGE);
            if (id == 0) {
                id = context.getResources().getIdentifier(name, "id", context.getPackageName());
            }
        } catch (RuntimeException ignored) {
            id = 0;
        }
        ID_CACHE.put(name, id);
        return id;
    }
}

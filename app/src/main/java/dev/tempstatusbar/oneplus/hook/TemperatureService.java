package dev.tempstatusbar.oneplus.hook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.HardwarePropertiesManager;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import dev.tempstatusbar.oneplus.core.TempStatusBarContract;
import dev.tempstatusbar.oneplus.core.ThermalSelector;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Samples CPU temperature in the background and listens for battery temperature broadcasts.
 * Values are delivered to listeners on the main thread.
 */
final class TemperatureService {
    interface Listener {
        void onTemperature(Float cpuCelsius, Float batteryCelsius);
    }

    private static final long CPU_INTERVAL_MS = 2_000L;
    private static final long CPU_INITIAL_DELAY_MS = 300L;

    private final Context context;
    private final Handler mainHandler;
    private final PowerManager powerManager;
    private final HardwarePropertiesManager hardwarePropertiesManager;
    private final ThermalZoneReader thermalReader = new ThermalZoneReader();
    private final Set<Listener> listeners = new LinkedHashSet<>();
    private final ScheduledExecutorService scheduler;
    private final AtomicBoolean deliveryQueued = new AtomicBoolean(false);

    private volatile Float cpuCelsius;
    private volatile Float batteryCelsius;
    private Float lastDeliveredCpu;
    private Float lastDeliveredBattery;
    private boolean hardwareFailed;
    private boolean thermalSourceLogged;
    private boolean hardwareSourceLogged;
    private String lastSource = "";
    private volatile boolean cpuSamplingEnabled = true;

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ignored, Intent intent) {
            try {
                handleBatteryIntent(intent);
            } catch (Throwable failed) {
                Log.w(TempStatusBarContract.LOG_TAG, "Battery temperature broadcast failed", failed);
            }
        }
    };

    TemperatureService(Context context) {
        Context base = context.getApplicationContext();
        if (base == null) {
            base = context;
        }
        this.context = base;
        this.mainHandler = new Handler(Looper.getMainLooper());
        PowerManager pm = null;
        try {
            pm = (PowerManager) base.getSystemService(Context.POWER_SERVICE);
        } catch (RuntimeException ignored) {
            // keeps null handling
        }
        this.powerManager = pm;
        HardwarePropertiesManager hpm = null;
        try {
            hpm = (HardwarePropertiesManager) base.getSystemService(Context.HARDWARE_PROPERTIES_SERVICE);
        } catch (RuntimeException ignored) {
            // not available on this ROM
        }
        this.hardwarePropertiesManager = hpm;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "TempStatusBar-thermal");
            thread.setDaemon(true);
            return thread;
        });

        registerBatteryReceiver();
        scheduler.scheduleWithFixedDelay(this::sampleCpu, CPU_INITIAL_DELAY_MS, CPU_INTERVAL_MS,
                TimeUnit.MILLISECONDS);
    }

    void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> addListener(listener));
            return;
        }
        listeners.add(listener);
        try {
            listener.onTemperature(cpuCelsius, batteryCelsius);
        } catch (RuntimeException failed) {
            Log.w(TempStatusBarContract.LOG_TAG, "temperature listener failed", failed);
        }
    }

    void removeListener(Listener listener) {
        if (listener == null) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> removeListener(listener));
            return;
        }
        listeners.remove(listener);
    }

    Float getCpuCelsius() {
        return cpuCelsius;
    }

    Float getBatteryCelsius() {
        return batteryCelsius;
    }

    /** Stops background CPU/binder sampling while the user has switched the readout off. */
    void setCpuSamplingEnabled(boolean enabled) {
        cpuSamplingEnabled = enabled;
    }

    private void registerBatteryReceiver() {
        Intent sticky = null;
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                sticky = context.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                sticky = context.registerReceiver(batteryReceiver, filter);
            }
        } catch (RuntimeException failed) {
            // ColorOS variants occasionally reject the flag overload; the legacy call still works.
            try {
                sticky = context.registerReceiver(batteryReceiver, filter);
            } catch (RuntimeException ignored) {
                Log.w(TempStatusBarContract.LOG_TAG, "Battery temperature receiver unavailable", failed);
            }
        }
        if (sticky != null) {
            handleBatteryIntent(sticky);
        } else {
            Float fallback = readStickyBattery();
            if (fallback != null) {
                setBattery(fallback);
            }
        }
    }

    private void handleBatteryIntent(Intent intent) {
        setBattery(parseBatteryTemperature(intent));
    }

    private void setBattery(Float value) {
        Float previous = batteryCelsius;
        batteryCelsius = value;
        if (previous == null ? value != null : !previous.equals(value)) {
            scheduleDelivery();
        }
    }

    private static Float parseBatteryTemperature(Intent intent) {
        if (intent == null) {
            return null;
        }
        int tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        if (tenths == Integer.MIN_VALUE) {
            return null;
        }
        float value = tenths / 10f;
        return isValidBatteryTemperature(value) ? value : null;
    }

    private Float readStickyBattery() {
        try {
            Intent sticky = context.registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            return parseBatteryTemperature(sticky);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static boolean isValidBatteryTemperature(float value) {
        return !Float.isNaN(value) && !Float.isInfinite(value) && value >= -40f && value <= 100f;
    }

    private void sampleCpu() {
        try {
            if (!cpuSamplingEnabled) {
                return;
            }
            if (powerManager != null && !powerManager.isInteractive()) {
                // The status bar is not visible while the display is off. Skip binder/sysfs traffic.
                return;
            }
            Float value = readHardwareCpu();
            String source = "framework";
            if (value == null) {
                value = thermalReader.readCpu();
                source = "thermal";
            }
            Float previous = cpuCelsius;
            cpuCelsius = value;
            if (value != null && !source.equals(lastSource)) {
                lastSource = source;
                if ("thermal".equals(source) && !thermalSourceLogged) {
                    thermalSourceLogged = true;
                    Log.i(TempStatusBarContract.LOG_TAG, "CPU temperature is read from thermal zones");
                } else if ("framework".equals(source) && !hardwareSourceLogged) {
                    hardwareSourceLogged = true;
                    Log.i(TempStatusBarContract.LOG_TAG,
                            "CPU temperature is read from HardwarePropertiesManager");
                }
            }
            if (previous == null ? value != null : !previous.equals(value)) {
                scheduleDelivery();
            }
        } catch (Throwable failed) {
            Log.w(TempStatusBarContract.LOG_TAG, "CPU temperature sample failed", failed);
        }
    }

    private Float readHardwareCpu() {
        if (hardwarePropertiesManager == null || hardwareFailed) {
            return null;
        }
        try {
            float[] values = hardwarePropertiesManager.getDeviceTemperatures(
                    HardwarePropertiesManager.DEVICE_TEMPERATURE_CPU,
                    HardwarePropertiesManager.TEMPERATURE_CURRENT);
            if (values == null) {
                return null;
            }
            float best = Float.NaN;
            for (float value : values) {
                if (ThermalSelector.isValidCpuTemperature(value) && (Float.isNaN(best) || value > best)) {
                    best = value;
                }
            }
            return Float.isNaN(best) ? null : best;
        } catch (SecurityException denied) {
            // SystemUI normally holds DEVICE_POWER, but a vendor ROM may enforce a stricter check.
            hardwareFailed = true;
            Log.i(TempStatusBarContract.LOG_TAG,
                    "HardwarePropertiesManager CPU temperature denied; using thermal zones");
            return null;
        } catch (RuntimeException unavailable) {
            Log.i(TempStatusBarContract.LOG_TAG,
                    "HardwarePropertiesManager CPU temperature unavailable; using thermal zones");
            return null;
        }
    }

    private void scheduleDelivery() {
        if (!deliveryQueued.compareAndSet(false, true)) {
            return;
        }
        mainHandler.post(() -> {
            deliveryQueued.set(false);
            Float cpu = cpuCelsius;
            Float battery = batteryCelsius;
            boolean sameCpu = lastDeliveredCpu == null ? cpu == null : lastDeliveredCpu.equals(cpu);
            boolean sameBattery = lastDeliveredBattery == null ? battery == null : lastDeliveredBattery.equals(battery);
            if (sameCpu && sameBattery) {
                return;
            }
            lastDeliveredCpu = cpu;
            lastDeliveredBattery = battery;
            for (Listener listener : new ArrayList<>(listeners)) {
                try {
                    listener.onTemperature(cpu, battery);
                } catch (RuntimeException failed) {
                    Log.w(TempStatusBarContract.LOG_TAG, "temperature listener failed", failed);
                }
            }
        });
    }
}

package com.originhooks.app.ui.home

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.originhooks.app.data.VivoBatteryPowerHelper
import com.originhooks.app.impact.ImpactSnapshot
import com.originhooks.app.impact.ImpactStore
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CompanionMood {
    INACTIVE,
    OVERHEAT,
    BYPASS,
    FAST_CHARGING,
    CHARGING,
    MUSIC,
    LOW_BATTERY,
    HAPPY,
}

data class LiveDeviceTelemetry(
    val batteryPct: Int = 0,
    val tempC: Float = 0f,
    val voltageMv: Int = 0,
    val isDualCell: Boolean = false,
    val signedMa: Int = 0,
    val watts: Float = 0f,
    val isPlugged: Boolean = false,
    val isCharging: Boolean = false,
    val isFull: Boolean = false,
    val isBypassActive: Boolean = false,
    val bypassNodeState: String = "",
    val isMusicPlaying: Boolean = false,
    val usedRamMb: Int = 0,
    val totalRamMb: Int = 0,
) {
    val hasValidPower: Boolean
        get() = voltageMv > 0 || signedMa != 0
}

/**
 * Pure mood resolver shared by the Hero Companion mascot, Live Dashboard, and Setup Card.
 */
fun resolveCompanionMood(
    isLsposedActive: Boolean,
    telemetry: LiveDeviceTelemetry,
): CompanionMood = when {
    !isLsposedActive -> CompanionMood.INACTIVE
    telemetry.tempC >= 41.0f -> CompanionMood.OVERHEAT
    telemetry.isBypassActive -> CompanionMood.BYPASS
    telemetry.isPlugged && telemetry.watts >= 18.0f -> CompanionMood.FAST_CHARGING
    telemetry.isPlugged && (telemetry.isCharging || telemetry.watts > 1.2f) -> CompanionMood.CHARGING
    telemetry.isMusicPlaying -> CompanionMood.MUSIC
    !telemetry.isPlugged && telemetry.batteryPct in 1..15 -> CompanionMood.LOW_BATTERY
    else -> CompanionMood.HAPPY
}

/**
 * Vivo / OriginOS 5-7 (1S + 2S dual-cell aware) battery power calculation.
 * Returns `(watts, signedMa, updatedPositiveMeansChargingPolarity)`.
 */
fun computeVivoBatteryPower(
    rawCurrentUa: Int,
    voltageMv: Int,
    plugged: Boolean,
    status: Int,
    isFull: Boolean,
    prevPositiveMeansCharging: Boolean?,
): Triple<Float, Int, Boolean?> {
    if (rawCurrentUa == 0 || rawCurrentUa == Int.MIN_VALUE) {
        return Triple(0f, 0, prevPositiveMeansCharging)
    }
    val absMaDouble = abs(rawCurrentUa.toLong()) / 1000.0
    val absMa = absMaDouble.roundToInt()
    if (absMa == 0 || (isFull && plugged && absMa < 5)) {
        return Triple(0f, 0, prevPositiveMeansCharging)
    }

    var polarity = prevPositiveMeansCharging
    if (!plugged && status == BatteryManager.BATTERY_STATUS_DISCHARGING && absMa >= 50) {
        polarity = rawCurrentUa < 0
    }
    val posMeansCharging = polarity ?: true
    val isReceivingCharge = when {
        !plugged -> false
        status == BatteryManager.BATTERY_STATUS_DISCHARGING ||
            status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
        else -> if (posMeansCharging) rawCurrentUa > 0 else rawCurrentUa < 0
    }
    val signedMa = if (isReceivingCharge) absMa else -absMa
    val voltV = if (voltageMv > 0) voltageMv / 1000f else 3.85f
    val signedMaPrecise = if (isReceivingCharge) absMaDouble.toFloat() else -absMaDouble.toFloat()
    val watts = (signedMaPrecise / 1000f) * voltV
    return Triple(watts, signedMa, polarity)
}

fun formatCompanionBubble(
    mood: CompanionMood,
    telemetry: LiveDeviceTelemetry,
    enabledCount: Int,
    strings: AppStrings,
): String = when (mood) {
    CompanionMood.INACTIVE -> strings.companionMoodInactive
    CompanionMood.OVERHEAT -> String.format(Locale.US, strings.companionMoodOverheatFmt, telemetry.tempC)
    CompanionMood.BYPASS -> String.format(Locale.US, strings.companionMoodBypassFmt, telemetry.batteryPct)
    CompanionMood.FAST_CHARGING -> String.format(Locale.US, strings.companionMoodFastChargeFmt, abs(telemetry.watts))
    CompanionMood.CHARGING -> String.format(Locale.US, strings.companionMoodChargingFmt, telemetry.batteryPct)
    CompanionMood.MUSIC -> strings.companionMoodMusic
    CompanionMood.LOW_BATTERY -> String.format(Locale.US, strings.companionMoodLowBatteryFmt, telemetry.batteryPct)
    CompanionMood.HAPPY -> {
        if (telemetry.tempC > 0f) {
            String.format(Locale.US, strings.companionMoodHappyFmt, telemetry.tempC, enabledCount)
        } else {
            String.format(Locale.US, strings.companionMoodHappySimpleFmt, enabledCount)
        }
    }
}

fun formatDurationMinutes(minutes: Long, strings: AppStrings): String {
    val safe = minutes.coerceAtLeast(0L)
    val h = safe / 60L
    val m = safe % 60L
    return when {
        h > 0L && m > 0L -> "${h}${strings.impactUnitHour} ${m}${strings.impactUnitMin}"
        h > 0L -> "${h}${strings.impactUnitHour}"
        else -> "${m}${strings.impactUnitMin}"
    }
}

@SuppressLint("UnspecifiedRegisterReceiverFlag")
@Composable
fun rememberLiveDeviceTelemetry(isAutoBypassEnabled: Boolean): LiveDeviceTelemetry {
    val context = LocalContext.current
    var telemetry by remember { mutableStateOf(LiveDeviceTelemetry()) }
    var polarityHint by remember { mutableStateOf<Boolean?>(null) }

    // Cache sticky intent extras cleanly
    var lastLevel by remember { mutableIntStateOf(0) }
    var lastTempC by remember { mutableStateOf(0f) }
    var lastVoltageMv by remember { mutableIntStateOf(0) }
    var lastStatus by remember { mutableIntStateOf(BatteryManager.BATTERY_STATUS_UNKNOWN) }
    var lastPlugged by remember { mutableStateOf(false) }
    var lastFull by remember { mutableStateOf(false) }
    var lastCharging by remember { mutableStateOf(false) }

    fun applyBatteryIntent(intent: Intent?) {
        if (intent == null) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level >= 0) {
            lastLevel = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        }
        val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        if (rawTemp > 0) {
            lastTempC = rawTemp / 10f
        }
        val rawVolt = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        if (rawVolt > 0) {
            lastVoltageMv = if (rawVolt > 100_000) rawVolt / 1000 else rawVolt
        }
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        lastStatus = status
        lastPlugged = plugged
        lastFull = status == BatteryManager.BATTERY_STATUS_FULL
        lastCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || (lastFull && plugged)
    }

    fun sampleLive() {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        }.getOrDefault(0)
        val (effectiveVoltageMv, isDualCell) = VivoBatteryPowerHelper.resolveEffectiveVoltage(
            context = context,
            rawIntentVoltageMv = lastVoltageMv,
            batteryLevelPct = lastLevel,
        )
        val (watts, signedMa, nextPolarity) = computeVivoBatteryPower(
            rawCurrentUa = rawCurrent,
            voltageMv = effectiveVoltageMv,
            plugged = lastPlugged,
            status = lastStatus,
            isFull = lastFull,
            prevPositiveMeansCharging = polarityHint,
        )
        polarityHint = nextPolarity

        val bypassFlag = runCatching {
            Settings.Global.getString(context.contentResolver, AutoBypassChargeHook.SETTING_BYPASS_ACTIVE)
        }.getOrNull()
        val bypassNode = runCatching {
            Settings.Global.getString(context.contentResolver, AutoBypassChargeHook.SETTING_NODE_STATE).orEmpty()
        }.getOrDefault("")
        val nativeDirectCharge = runCatching {
            Settings.Secure.getInt(context.contentResolver, "settings_battery_charge_director", 0) == 1
        }.getOrDefault(false)

        val bypassActive = when {
            bypassFlag == "1" -> true
            nativeDirectCharge && lastPlugged -> true
            isAutoBypassEnabled && lastPlugged && !lastFull &&
                (lastStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING || abs(signedMa) <= 80) &&
                lastLevel >= 20 -> true
            else -> false
        }

        val audioPlaying = runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.isMusicActive == true
        }.getOrDefault(false)

        var usedRamMb = 0
        var totalRamMb = 0
        runCatching {
            val actMgr = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (actMgr != null) {
                val mi = ActivityManager.MemoryInfo()
                actMgr.getMemoryInfo(mi)
                totalRamMb = (mi.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(0)
                usedRamMb = ((mi.totalMem - mi.availMem) / (1024L * 1024L)).toInt().coerceAtLeast(0)
            }
        }

        telemetry = LiveDeviceTelemetry(
            batteryPct = lastLevel,
            tempC = lastTempC,
            voltageMv = effectiveVoltageMv,
            isDualCell = isDualCell,
            signedMa = signedMa,
            watts = watts,
            isPlugged = lastPlugged,
            isCharging = lastCharging,
            isFull = lastFull,
            isBypassActive = bypassActive,
            bypassNodeState = bypassNode,
            isMusicPlaying = audioPlaying,
            usedRamMb = usedRamMb,
            totalRamMb = totalRamMb,
        )
    }

    DisposableEffect(context) {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                applyBatteryIntent(intent)
                sampleLive()
            }
        }
        val sticky = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
        }.getOrNull()
        applyBatteryIntent(sticky)
        sampleLive()
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(context, isAutoBypassEnabled) {
        while (true) {
            delay(2_000L)
            sampleLive()
        }
    }

    return telemetry
}

@Composable
fun rememberImpactSnapshot(): ImpactSnapshot {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val storeVersion by ImpactStore.version.collectAsState()
    var resumeTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return remember(storeVersion, resumeTick) {
        ImpactStore.loadSnapshot(context)
    }
}

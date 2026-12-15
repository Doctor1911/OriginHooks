package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Feature #27 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Multi-App Concurrent Audio Playback (Phát nhiều âm thanh cùng lúc).
 *
 * Allows multiple different apps to play audio simultaneously without pausing each other
 * (e.g., listening to music in YouTube Morphe / Spotify while scrolling Facebook / TikTok videos
 * or playing a game).
 *
 * Verified against both OriginOS 5 (API 35) and OriginOS 6 (API 36) `services.jar` + `vivo-media.jar`:
 * 1. `com.android.server.audio.FocusRequester.handleFocusLossFromGain(int, FocusRequester, boolean)`:
 *    Identical signature on OS 5 & OS 6. Intercepting and returning `false` blocks both AOSP &
 *    VivoAudioPolicy focus-loss propagation (`dispatchAudioFocusChange`, `fadeOutPlayers`, and
 *    `duckPlayers`) while keeping `FocusRequester` intact on `mFocusStack`.
 *    - Same-app requests (`winnerUid == loserUid || winnerPkg == loserPkg`) ALWAYS pass through so
 *      scrolling from one video to the next inside the same app still stops the previous video.
 *    - Phone calls, ringtones, VoIP calls, and alarms still pause music when `pauseOnCallOrAlarm`
 *      is enabled (default ON).
 *    - `frWinner == null` (Bluetooth disconnect / frozen-app cleanup) always passes through.
 * 2. `com.vivo.vivoaudiopolicy.audio.focus.VivoAudioFocusPolicy.checkStopForPreMusicApp(...)`:
 *    On OriginOS (both OS 5 & OS 6), Vivo's audio policy monitors `AudioTrack` starts and
 *    synthesizes a `KEYCODE_MEDIA_PAUSE` (`sendPauseKeyEvent`) to force-pause any previous music
 *    app that ignored focus loss! Returning `false` here (except during active calls/recording)
 *    prevents Vivo from force-pausing background music.
 */
class MultiAudioFocusHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MULTI_AUDIO_FOCUS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var selectedPackages: Set<String> = emptySet()
    @Volatile private var pauseOnCallOrAlarm: Boolean = true
    @Volatile private var noDuck: Boolean = true

    // Cached FocusRequester reflection handles (identical on OS 5 & OS 6)
    @Volatile private var frPackageField: Field? = null
    @Volatile private var frUidField: Field? = null
    @Volatile private var frClientIdField: Field? = null
    @Volatile private var frAttrField: Field? = null
    @Volatile private var frControllerField: Field? = null
    @Volatile private var frLossReceivedField: Field? = null
    @Volatile private var frLossNotifiedField: Field? = null
    @Volatile private var mfcRingOrCallField: Field? = null

    // Cached VivoAudioFocusPolicy reflection handles
    @Volatile private var vapGetTopFocusMethod: Method? = null
    @Volatile private var vapGetPreMusicMethod: Method? = null
    @Volatile private var vapSetModeField: Field? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookFocusRequester(classLoader)
        hookVivoAudioFocusPolicy(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_MULTI_AUDIO_ALL_APPS ||
            key == HookPreferences.KEY_MULTI_AUDIO_APP_LIST ||
            key == HookPreferences.KEY_MULTI_AUDIO_PAUSE_CALL_ALARM ||
            key == HookPreferences.KEY_MULTI_AUDIO_NO_DUCK
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_MULTI_AUDIO_ALL_APPS, true)
        }.getOrDefault(true)
        selectedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_MULTI_AUDIO_APP_LIST, "") }.getOrNull(),
        )
        pauseOnCallOrAlarm = runCatching {
            prefs.getBoolean(HookPreferences.KEY_MULTI_AUDIO_PAUSE_CALL_ALARM, true)
        }.getOrDefault(true)
        noDuck = runCatching {
            prefs.getBoolean(HookPreferences.KEY_MULTI_AUDIO_NO_DUCK, true)
        }.getOrDefault(true)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookFocusRequester(cl: ClassLoader) {
        runCatching {
            val frCls = Class.forName("com.android.server.audio.FocusRequester", false, cl)
            frPackageField = findField(frCls, "mPackageName")
            frUidField = findField(frCls, "mCallingUid")
            frClientIdField = findField(frCls, "mClientId")
            frAttrField = findField(frCls, "mAttributes")
            frControllerField = findField(frCls, "mFocusController")
            frLossReceivedField = findField(frCls, "mFocusLossReceived")
            frLossNotifiedField = findField(frCls, "mFocusLossWasNotified")

            runCatching {
                val mfcCls = Class.forName("com.android.server.audio.MediaFocusControl", false, cl)
                mfcRingOrCallField = findField(mfcCls, "mRingOrCallActive")
            }

            var hooked = 0
            for (method in frCls.declaredMethods) {
                if (method.name == "handleFocusLossFromGain" && method.parameterCount == 3) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!enabled) return@intercept chain.proceed()

                            val focusGain = (chain.getArg(0) as? Int) ?: return@intercept chain.proceed()
                            val frWinner = chain.getArg(1) ?: return@intercept chain.proceed()
                            val frLoser = chain.thisObject ?: return@intercept chain.proceed()

                            // Allow optional ducking (e.g. Maps voice prompts) if user disabled noDuck
                            if (!noDuck && focusGain == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) {
                                return@intercept chain.proceed()
                            }

                            val loserPkg = runCatching { frPackageField?.get(frLoser) as? String }.getOrNull().orEmpty()
                            val winnerPkg = runCatching { frPackageField?.get(frWinner) as? String }.getOrNull().orEmpty()
                            val loserUid = runCatching { frUidField?.getInt(frLoser) ?: -1 }.getOrDefault(-1)
                            val winnerUid = runCatching { frUidField?.getInt(frWinner) ?: -1 }.getOrDefault(-1)

                            // Same app switching tracks/videos MUST still stop its own previous stream
                            if ((loserUid > 0 && winnerUid == loserUid) ||
                                (loserPkg.isNotEmpty() && loserPkg == winnerPkg)
                            ) {
                                return@intercept chain.proceed()
                            }

                            // Allow phone calls, VoIP calls, ringtones & alarms to pause music
                            if (pauseOnCallOrAlarm) {
                                val winnerClientId = runCatching {
                                    frClientIdField?.get(frWinner) as? String
                                }.getOrNull().orEmpty()
                                if (winnerClientId == PHONE_RING_CALL_CLIENT_ID) {
                                    return@intercept chain.proceed()
                                }
                                val winnerAttr = runCatching {
                                    frAttrField?.get(frWinner) as? AudioAttributes
                                }.getOrNull()
                                if (winnerAttr != null && winnerAttr.usage in CALL_OR_ALARM_USAGES) {
                                    return@intercept chain.proceed()
                                }
                                val controller = runCatching { frControllerField?.get(frLoser) }.getOrNull()
                                val ringOrCallActive = controller != null && runCatching {
                                    mfcRingOrCallField?.getBoolean(controller) == true
                                }.getOrDefault(false)
                                if (ringOrCallActive) {
                                    return@intercept chain.proceed()
                                }
                            }

                            // Per-app mode: only keep selected apps playing in background
                            if (!allAppsMode && loserPkg !in selectedPackages) {
                                return@intercept chain.proceed()
                            }

                            // Prevent spurious AUDIOFOCUS_GAIN later when the foreground app abandons focus
                            runCatching {
                                val currentLoss = frLossReceivedField?.getInt(frLoser) ?: 0
                                if (currentLoss == 0) {
                                    frLossNotifiedField?.setBoolean(frLoser, false)
                                }
                            }

                            // Return false = not a definitive loss; loser stays on stack & keeps playing
                            false
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked FocusRequester.handleFocusLossFromGain ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FocusRequester hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoAudioFocusPolicy(cl: ClassLoader) {
        runCatching {
            val vapCls = Class.forName(
                "com.vivo.vivoaudiopolicy.audio.focus.VivoAudioFocusPolicy",
                false,
                cl,
            )
            vapGetTopFocusMethod = runCatching {
                vapCls.getDeclaredMethod("getTopAudioFocusInfo").apply { isAccessible = true }
            }.getOrNull()
            vapGetPreMusicMethod = runCatching {
                vapCls.getDeclaredMethod("getPreMusicAppFocusInfo").apply { isAccessible = true }
            }.getOrNull()
            vapSetModeField = findField(vapCls, "mSetModeFocusInfo")

            val twoArg = vapCls.declaredMethods.firstOrNull {
                it.name == "checkStopForPreMusicApp" && it.parameterCount == 2
            }
            val targetMethod = twoArg ?: vapCls.declaredMethods.firstOrNull {
                it.name == "checkStopForPreMusicApp" && it.parameterCount == 1
            }

            if (targetMethod != null) {
                targetMethod.isAccessible = true
                module.hook(targetMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!enabled) return@intercept chain.proceed()

                        val isRecord = (chain.args.getOrNull(1) as? Boolean) == true
                        val self = chain.thisObject ?: return@intercept chain.proceed()

                        if (pauseOnCallOrAlarm) {
                            if (isRecord) return@intercept chain.proceed()
                            if (isVivoPolicyInCall(self)) return@intercept chain.proceed()
                        }

                        if (!allAppsMode) {
                            val prePkg = extractPreMusicPkg(self)
                            if (prePkg.isNullOrEmpty() || prePkg !in selectedPackages) {
                                return@intercept chain.proceed()
                            }
                        }

                        // Skip Vivo's synthetic KEYCODE_MEDIA_PAUSE injection
                        false
                    }
                module.log(
                    Log.INFO,
                    TAG,
                    "Hooked VivoAudioFocusPolicy.checkStopForPreMusicApp (${targetMethod.parameterCount} args)",
                )
            } else {
                module.log(Log.DEBUG, TAG, "checkStopForPreMusicApp not present on this build")
            }
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "VivoAudioFocusPolicy hook skipped: ${err.message}")
        }
    }

    private fun isVivoPolicyInCall(policyObj: Any): Boolean {
        val topFocus = runCatching { vapGetTopFocusMethod?.invoke(policyObj) }.getOrNull()
        if (topFocus != null) {
            val isTelecomCall = runCatching {
                val m = topFocus.javaClass.getMethod("hasSameClient", String::class.java)
                m.invoke(topFocus, PHONE_RING_CALL_CLIENT_ID) as? Boolean == true
            }.getOrDefault(false)
            if (isTelecomCall) return true
        }
        val modeInfo = runCatching { vapSetModeField?.get(policyObj) }.getOrNull()
        if (modeInfo != null) {
            val mode = runCatching {
                val m = modeInfo.javaClass.getMethod("getMode")
                m.invoke(modeInfo) as? Int
            }.getOrNull()
            if (mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == AudioManager.MODE_RINGTONE
            ) {
                return true
            }
        }
        return false
    }

    private fun extractPreMusicPkg(policyObj: Any): String? {
        val preInfo = runCatching { vapGetPreMusicMethod?.invoke(policyObj) }.getOrNull() ?: return null
        return runCatching {
            val m = preInfo.javaClass.getMethod("getPkgName")
            m.invoke(preInfo) as? String
        }.getOrNull()
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/MultiAudio"
        private const val PHONE_RING_CALL_CLIENT_ID = "AudioFocus_For_Phone_Ring_And_Calls"

        private val CALL_OR_ALARM_USAGES = setOf(
            AudioAttributes.USAGE_VOICE_COMMUNICATION,            // 2: VoIP / phone calls
            AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING, // 3: Call signaling
            AudioAttributes.USAGE_ALARM,                          // 4: Alarm clock
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE,          // 6: Incoming ringtone
        )
    }
}

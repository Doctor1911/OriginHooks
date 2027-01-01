package com.originhooks.app.ui.home

import com.originhooks.app.model.FeatureCategory
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.HeroMascotStyle
import com.originhooks.app.ui.AppStrings
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class MiniGameMoodEvent {
    ENTER_HUB,
    ENTER_GAME,
    WIN,
    GAME_OVER,
    NEW_BEST,
    MILESTONE,
    HINT_USED,
    STUCK,
    LIFE_LOST,
    PAUSE,
    RESTART,
}

/**
 * Event dispatched to the floating in-app Ellen Joe Companion pet so she can hop,
 * change expression, and speak whenever the user toggles a feature, plays a mini-game,
 * progresses through onboarding, or feeds her from the secret snack drawer.
 */
sealed interface CompanionSpeechEvent {
    val eventId: Long

    data class FeatureToggled(
        override val eventId: Long,
        val featureId: String,
        val featureTitle: String,
        val category: FeatureCategory,
        val enabled: Boolean,
    ) : CompanionSpeechEvent

    data class CustomLine(
        override val eventId: Long,
        val message: String,
        val durationMs: Long = 3_400L,
    ) : CompanionSpeechEvent

    data class Fed(
        override val eventId: Long,
        val feedCount: Int,
        val alreadyFull: Boolean,
    ) : CompanionSpeechEvent

    data class SecretKnock(
        override val eventId: Long,
        val tapCount: Int,
    ) : CompanionSpeechEvent

    data class OnboardingPage(
        override val eventId: Long,
        val page: Int,
    ) : CompanionSpeechEvent

    data class MiniGame(
        override val eventId: Long,
        val gameId: String,
        val kind: MiniGameMoodEvent,
        val value: Int = 0,
        val extra: Int = 0,
    ) : CompanionSpeechEvent
}

object CompanionEventBus {
    private val seq = AtomicLong(1L)
    private val _events = MutableSharedFlow<CompanionSpeechEvent>(
        extraBufferCapacity = 24,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<CompanionSpeechEvent> = _events.asSharedFlow()

    fun emitFeatureToggle(
        featureId: String,
        featureTitle: String,
        category: FeatureCategory,
        enabled: Boolean,
    ) {
        _events.tryEmit(
            CompanionSpeechEvent.FeatureToggled(
                eventId = seq.getAndIncrement(),
                featureId = featureId,
                featureTitle = featureTitle,
                category = category,
                enabled = enabled,
            ),
        )
    }

    fun emitCustomLine(message: String, durationMs: Long = 3_400L) {
        if (message.isBlank()) return
        _events.tryEmit(
            CompanionSpeechEvent.CustomLine(
                eventId = seq.getAndIncrement(),
                message = message,
                durationMs = durationMs,
            ),
        )
    }

    fun emitFed(feedCount: Int, alreadyFull: Boolean) {
        _events.tryEmit(
            CompanionSpeechEvent.Fed(
                eventId = seq.getAndIncrement(),
                feedCount = feedCount,
                alreadyFull = alreadyFull,
            ),
        )
    }

    fun emitSecretKnock(tapCount: Int) {
        _events.tryEmit(
            CompanionSpeechEvent.SecretKnock(
                eventId = seq.getAndIncrement(),
                tapCount = tapCount,
            ),
        )
    }

    fun emitOnboardingPage(page: Int) {
        _events.tryEmit(
            CompanionSpeechEvent.OnboardingPage(
                eventId = seq.getAndIncrement(),
                page = page,
            ),
        )
    }

    fun emitMiniGame(
        gameId: String,
        kind: MiniGameMoodEvent,
        value: Int = 0,
        extra: Int = 0,
    ) {
        _events.tryEmit(
            CompanionSpeechEvent.MiniGame(
                eventId = seq.getAndIncrement(),
                gameId = gameId,
                kind = kind,
                value = value,
                extra = extra,
            ),
        )
    }
}

/**
 * Ellen Joe companion dialogue engine (Vietnamese & English).
 * Produces welcome / welcome-back greetings, onboarding step tips, hunger complaints with
 * subtle indirect snack hints, feeding joy, feature-specific toggle reactions, per-game &
 * per-situation mini-game commentary, interactive tap banter, headpat bliss, tail-touch
 * angry outbursts, drag drops, and full-screen fling-bounce reactions.
 */
object CompanionDialogue {
    private val picker = AtomicInteger(0)

    private fun pick(options: List<String>): String {
        if (options.isEmpty()) return ""
        val idx = (picker.getAndIncrement() and Int.MAX_VALUE) % options.size
        return options[idx]
    }

    @Suppress("UNUSED_PARAMETER")
    fun welcomeLine(
        isVi: Boolean,
        isLsposedActive: Boolean,
        telemetry: LiveDeviceTelemetry,
        isReturning: Boolean,
        style: HeroMascotStyle = HeroMascotStyle.ELLEN_CHIBI,
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    ): String {
        if (!isLsposedActive) {
            return if (isVi) {
                "Ngáp... Chào chủ nhân! Bật module trong LSPosed để gọi em dậy nha 🦈⚡"
            } else {
                "Yawn... Hi Master! Enable OriginHooks in LSPosed to wake me up 🦈⚡"
            }
        }
        if (telemetry.tempC >= 41.0f) {
            return if (isVi) {
                String.format(
                    Locale.US,
                    "Chào mừng chủ nhân quay lại! Máy đang %.1f°C, nóng quá em tan chảy mất 🧊",
                    telemetry.tempC,
                )
            } else {
                String.format(
                    Locale.US,
                    "Welcome back, Master! Device is %.1f°C — too hot, I'm melting 🧊",
                    telemetry.tempC,
                )
            }
        }
        if (isReturning) {
            if (telemetry.isBypassActive) {
                return if (isVi) {
                    "Chào mừng chủ nhân quay trở lại! Bypass Charge vẫn đang giữ pin mát rượi 🛡️"
                } else {
                    "Welcome back, Master! Bypass Charge is keeping your battery cool 🛡️"
                }
            }
            return if (isVi) pick(VI_WELCOME_BACK) else pick(EN_WELCOME_BACK)
        }
        return if (isVi) {
            when (hourOfDay) {
                in 5..10 -> pick(VI_MORNING)
                in 11..17 -> pick(VI_AFTERNOON)
                in 18..22 -> pick(VI_EVENING)
                else -> pick(VI_LATE_NIGHT)
            }
        } else {
            when (hourOfDay) {
                in 5..10 -> pick(EN_MORNING)
                in 11..17 -> pick(EN_AFTERNOON)
                in 18..22 -> pick(EN_EVENING)
                else -> pick(EN_LATE_NIGHT)
            }
        }
    }

    fun onboardingPageLine(isVi: Boolean, page: Int): String = if (isVi) {
        when (page) {
            0 -> "Chào mừng chủ nhân đến với OriginHooks! Em là Ellen, sẽ theo sát chủ nhân từ bước này luôn 🦈✨"
            1 -> "Chọn ngôn ngữ chủ nhân thích đi nhé~ Em nói tiếng nào cũng ngọt như kẹo mút 🍭"
            2 -> "Thử chọn Miuix hoặc Material 3 xem! Vuốt kéo em qua góc khác nếu em che chữ nha 🎨"
            3 -> "Kiểm tra LSPosed ở đây nè! Bật đủ phạm vi là mọi hook chạy mượt ngay ⚡"
            else -> "Xong hết rồi! Bấm bắt đầu để cùng em quẩy 84 tính năng thôi chủ nhân 🚀🦈"
        }
    } else {
        when (page) {
            0 -> "Welcome to OriginHooks, Master! I'm Ellen — I'll tag along right from setup 🦈✨"
            1 -> "Pick your favorite language~ I'm fluent in shark and lollipop 🍭"
            2 -> "Try Miuix or Material 3! Drag me aside if I'm blocking anything 🎨"
            3 -> "Check your LSPosed scopes right here — once active, everything runs silky smooth ⚡"
            else -> "All set! Hit Finish and let's dive into all 84 features, Master 🚀🦈"
        }
    }

    /**
     * Hunger complaints & subtle cryptic hints about the hidden snack drawer in Settings.
     * Hints intentionally NEVER directly name the exact tap target or count.
     */
    fun hungryLine(isVi: Boolean, includeHint: Boolean): String = when {
        includeHint && isVi -> pick(VI_HUNGRY_CRYPTIC_HINTS)
        includeHint -> pick(EN_HUNGRY_CRYPTIC_HINTS)
        isVi -> pick(VI_HUNGRY_LINES)
        else -> pick(EN_HUNGRY_LINES)
    }

    fun fedLine(isVi: Boolean, feedCount: Int, alreadyFull: Boolean): String {
        if (alreadyFull) {
            return if (isVi) pick(VI_FED_ALREADY_FULL) else pick(EN_FED_ALREADY_FULL)
        }
        val tpl = if (isVi) pick(VI_FED_HAPPY_LINES) else pick(EN_FED_HAPPY_LINES)
        return if (tpl.contains("%d")) String.format(Locale.US, tpl, feedCount) else tpl
    }

    fun secretKnockLine(isVi: Boolean, tapCount: Int): String = if (isVi) {
        when (tapCount) {
            3 -> "Ơ...? Em nghe có tiếng gõ cửa lạch cạch đâu đó bên Cài đặt 👀"
            4 -> "Hít hít... mùi kẹo mút dâu nồng lắm rồi! Thêm một nhịp nữa thử xem? 🍭"
            else -> "Á!! Tìm ra ngăn kéo bí mật rồi hả chủ nhân?! Cho em ăn liền đi nào!! 🦈🍭💖"
        }
    } else {
        when (tapCount) {
            3 -> "Huh...? Did I just hear someone knocking inside Settings? 👀"
            4 -> "Sniff sniff... strawberry lollipop scent is super close! One more knock? 🍭"
            else -> "Aha!! You found the secret snack drawer, Master?! Feed me right now!! 🦈🍭💖"
        }
    }

    fun miniGameLine(
        isVi: Boolean,
        gameId: String,
        kind: MiniGameMoodEvent,
        value: Int = 0,
        extra: Int = 0,
    ): String {
        if (kind == MiniGameMoodEvent.ENTER_HUB) {
            return if (isVi) pick(VI_MINIGAME_HUB_LINES) else pick(EN_MINIGAME_HUB_LINES)
        }
        if (kind == MiniGameMoodEvent.PAUSE) {
            return if (isVi) pick(VI_MINIGAME_PAUSE_LINES) else pick(EN_MINIGAME_PAUSE_LINES)
        }
        if (kind == MiniGameMoodEvent.RESTART) {
            return if (isVi) pick(VI_MINIGAME_RESTART_LINES) else pick(EN_MINIGAME_RESTART_LINES)
        }
        return if (isVi) {
            miniGameLineVi(gameId, kind, value, extra)
        } else {
            miniGameLineEn(gameId, kind, value, extra)
        }
    }

    private fun miniGameLineVi(gameId: String, kind: MiniGameMoodEvent, value: Int, extra: Int): String = when (gameId) {
        "2048" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "2048 hả chủ nhân? Dồn ô to vào góc là chuẩn bài cá mập luôn 🧩🦈"
            MiniGameMoodEvent.MILESTONE -> "Đạt $value điểm ở 2048 rồi! Ghép mượt như lụa chủ nhân ơi ✨"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục 2048 mới: $value điểm!! Quá đỉnh chủ nhân ơi 🏆🔥"
            MiniGameMoodEvent.GAME_OVER -> "Kẹt cứng bàn 2048 ở $value điểm rồi~ Làm ván mới gỡ kèo nào 🧩"
            else -> "Vuốt khéo nha chủ nhân, đừng để ô lớn bị kẹt giữa bàn 🦈"
        }
        "flappy" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Flappy Bird nè! Giữ nhịp chạm đều tay, đừng đập đầu vô ống nhé 🐦🦈"
            MiniGameMoodEvent.MILESTONE -> "Bay qua $value ống rồi!! Phản xạ của chủ nhân bén thật đó ⚡"
            MiniGameMoodEvent.NEW_BEST -> "Phá kỷ lục Flappy: $value điểm!! Bay cao hơn cả em luôn 🏆🐦"
            MiniGameMoodEvent.GAME_OVER -> if (value <= 2) {
                "Ủa mới $value điểm đã hôn ống rồi hả chủ nhân?! Làm lại liền đi 😆"
            } else {
                "Ui da đụng ống ở $value điểm! Suýt nữa là bay xa thêm nữa rồi 🐦💫"
            }
            else -> "Tập trung né ống nha chủ nhân! 🐦"
        }
        "snake" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Rắn săn mồi! Ăn thật nhiều mồi nhưng đừng tự cắn đuôi giống em bị chọc nhé 🐍🦈"
            MiniGameMoodEvent.MILESTONE -> "Con rắn ăn được $value mồi rồi! Dài ngoằng luôn chủ nhân ơi 🐍✨"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục Rắn mới: $value điểm!! Chú rắn siêu to khổng lồ 🏆🐍"
            MiniGameMoodEvent.GAME_OVER -> "Á đụng tường ở $value điểm rồi! Thôi cho rắn nghỉ xả hơi xíu 🐍💢"
            else -> "Quẹo cua gắt quá chủ nhân ơi! 🐍"
        }
        "dino" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Khủng long chạy sa mạc! Nhảy né xương rồng thật mượt nha chủ nhân 🦖⚡"
            MiniGameMoodEvent.MILESTONE -> "Chạy tới $value điểm rồi! Nhanh quá mắt em nhìn không kịp luôn 🦖💨"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục Khủng long mới: $value điểm!! Vô địch đường chạy sa mạc 🏆🦖"
            MiniGameMoodEvent.GAME_OVER -> "Ui da vấp xương rồng ở $value điểm rồi! Đau chân khủng long quá 🌵😵"
            else -> "Nhảy cao lên chủ nhân ơi! 🦖"
        }
        "blocks" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Xếp gạch Tetris! Chừa 1 cột chờ thanh dài ăn 4 hàng cho đã mắt nha 🧱🦈"
            MiniGameMoodEvent.MILESTONE -> "Lên cấp $value rồi!! Gạch rơi nhanh hơn đó chủ nhân cẩn thận ⚡🧱"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục Xếp gạch mới: $value điểm!! Kiến trúc sư tài ba luôn 🏆🧱"
            MiniGameMoodEvent.GAME_OVER -> "Chạm nóc ở $value điểm rồi chủ nhân ơi! Xếp lại tháp mới nào 🧱💫"
            else -> "Xoay gạch chuẩn lắm chủ nhân! 🧱"
        }
        "bricks" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Phá gạch nè! Đỡ bóng chuẩn vào góc tường là dọn sạch bàn luôn 🏓🦈"
            MiniGameMoodEvent.LIFE_LOST -> if (value <= 1) {
                "Á còn đúng 1 mạng cuối cùng thôi!! Tập trung cao độ chủ nhân ơi 🏓🔥"
            } else {
                "Hụt bóng mất 1 mạng rồi! Còn $value mạng, cố lên chủ nhân 🏓"
            }
            MiniGameMoodEvent.MILESTONE -> "Phá tới $value điểm rồi! Bóng nảy còn hăng hơn cả em luôn ✨🏓"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục Phá gạch mới: $value điểm!! Quá chất chủ nhân ơi 🏆🏓"
            MiniGameMoodEvent.GAME_OVER -> "Hết mạng ở $value điểm rồi~ Phục thù ván nữa không chủ nhân? 🏓🦈"
            else -> "Đỡ bóng mượt quá! 🏓"
        }
        "miner" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Dò mìn hả? Nhớ cắm cờ mấy ô nghi ngờ, đừng bấm liều nổ banh xác nhé 💣🦈"
            MiniGameMoodEvent.WIN -> "Gỡ sạch bãi mìn chỉ trong ${value}s!! Đỉnh của chóp chủ nhân ơi 🏆💣✨"
            MiniGameMoodEvent.GAME_OVER -> "BÙM!! Dẫm trúng mìn rồi chủ nhân ơi!! Xém cháy luôn đuôi cá mập của em 💥🦈"
            else -> "Cẩn thận từng ô số nha chủ nhân 🚩"
        }
        "pairs" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Lật thẻ tìm cặp! Kiểm tra trí nhớ siêu phàm của chủ nhân nè 🃏✨"
            MiniGameMoodEvent.MILESTONE -> "Tìm được nửa số cặp rồi! Trí nhớ chủ nhân bén thật đó 🧠✨"
            MiniGameMoodEvent.WIN -> "Ghép hết sạch thẻ chỉ trong $value lượt!! Siêu trí nhớ luôn chủ nhân 🏆🃏"
            else -> "Nhớ kỹ vị trí thẻ vừa lật nha chủ nhân 👀"
        }
        "hanoi" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Tháp Hà Nội! Đĩa nhỏ nằm trên đĩa lớn, giải chuẩn bước tối ưu nha chủ nhân 🗼🦈"
            MiniGameMoodEvent.WIN -> if (extra > 0 && value <= extra) {
                "HOÀN HẢO!! Giải Tháp Hà Nội đúng chuẩn tối ưu $value bước luôn!! Quá đỉnh 🏆🗼✨"
            } else {
                "Xong Tháp Hà Nội trong $value bước rồi! Giỏi quá chủ nhân ơi 🏆🗼"
            }
            else -> "Bình tĩnh tính từng tầng đĩa nha chủ nhân 🗼"
        }
        "solitaire" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Đánh bài Solitaire thư giãn nào! Bí quá cứ bấm Gợi ý để em soi bài cho 🃏🦈"
            MiniGameMoodEvent.MILESTONE -> "Lên $value điểm Solitaire rồi! Bài ra đẹp quá chủ nhân ơi ♠️✨"
            MiniGameMoodEvent.HINT_USED -> "Để cá mập soi nước đi sáng nhất cho chủ nhân nè~ 👀🃏"
            MiniGameMoodEvent.STUCK -> "Ái chà hết nước đi thật rồi chủ nhân! Bấm Hoàn tác thử lối khác xem sao? 🃏🦈"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục Solitaire mới: $value điểm!! Cao thủ xếp bài là đây 🏆♠️"
            MiniGameMoodEvent.WIN -> "THẮNG RỒI!! Xếp trọn 4 chất bài với $value điểm!! Thưởng em kẹo mút đi 🏆🃏🍭"
            else -> "Nước đi hay lắm chủ nhân 🃏"
        }
        "quick_math" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Tính nhanh! Não chạy 120Hz nào chủ nhân, đừng để hết giờ nhé 🧮⚡"
            MiniGameMoodEvent.MILESTONE -> "Lên Màn $value rồi!! Phép tính bắt đầu khoai hơn đó chủ nhân 🧮🔥"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục Tính nhanh mới: $value điểm!! Máy tính chạy bằng cơm đỉnh cao 🏆🧮"
            MiniGameMoodEvent.GAME_OVER -> "Hết giờ / nhầm mất tiêu ở $value điểm rồi~ Làm lại phá kỷ lục nào 🧮💫"
            else -> "Tính chuẩn từng giây luôn! 🧮"
        }
        else -> when (kind) {
            MiniGameMoodEvent.WIN -> "Thắng giòn giã luôn chủ nhân ơi!! 🏆✨"
            MiniGameMoodEvent.NEW_BEST -> "Kỷ lục mới: $value!! Quá đỉnh chủ nhân ơi 🏆🔥"
            MiniGameMoodEvent.GAME_OVER -> "Thua keo này ta bày keo khác nha chủ nhân 🦈✨"
            else -> "Chơi vui nha chủ nhân, em ngồi cổ vũ nè 🦈🎮"
        }
    }

    private fun miniGameLineEn(gameId: String, kind: MiniGameMoodEvent, value: Int, extra: Int): String = when (gameId) {
        "2048" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "2048! Keep your biggest tile locked in a corner, Master 🧩🦈"
            MiniGameMoodEvent.MILESTONE -> "Hit $value pts in 2048! Smooth merges, Master ✨"
            MiniGameMoodEvent.NEW_BEST -> "New 2048 record: $value pts!! Unstoppable 🏆🔥"
            MiniGameMoodEvent.GAME_OVER -> "Board locked at $value pts~ Ready for a rematch? 🧩"
            else -> "Careful not to trap the big tile! 🦈"
        }
        "flappy" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Flappy time! Steady taps, watch out for those pipes 🐦🦈"
            MiniGameMoodEvent.MILESTONE -> "Cleared $value pipes!! Sharp reflexes, Master ⚡"
            MiniGameMoodEvent.NEW_BEST -> "New Flappy best: $value!! Flying higher than me 🏆🐦"
            MiniGameMoodEvent.GAME_OVER -> if (value <= 2) {
                "Bonked at $value already, Master?! Quick retry! 😆"
            } else {
                "Pipe bonk at $value! You almost made it even further 🐦💫"
            }
            else -> "Keep tapping steady, Master! 🐦"
        }
        "snake" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Snake! Eat everything, just don't bite your own tail 🐍🦈"
            MiniGameMoodEvent.MILESTONE -> "Score $value! That snake is getting huge 🐍✨"
            MiniGameMoodEvent.NEW_BEST -> "New Snake record: $value!! Mega serpent mode 🏆🐍"
            MiniGameMoodEvent.GAME_OVER -> "Crashed at $value! Let the snake catch its breath 🐍💢"
            else -> "Tight turns, Master! 🐍"
        }
        "dino" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Dino Run! Time those cactus jumps cleanly, Master 🦖⚡"
            MiniGameMoodEvent.MILESTONE -> "$value pts! Running so fast I can barely keep up 🦖💨"
            MiniGameMoodEvent.NEW_BEST -> "New Dino record: $value!! Desert sprint champion 🏆🦖"
            MiniGameMoodEvent.GAME_OVER -> "Tripped on a cactus at $value! Ouch 🌵😵"
            else -> "Jump high, Master! 🦖"
        }
        "blocks" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Blocks! Save a column for that long bar clear 🧱🦈"
            MiniGameMoodEvent.MILESTONE -> "Level $value!! Blocks are dropping faster now ⚡🧱"
            MiniGameMoodEvent.NEW_BEST -> "New Blocks record: $value!! Master builder 🏆🧱"
            MiniGameMoodEvent.GAME_OVER -> "Topped out at $value! Ready for a clean stack? 🧱💫"
            else -> "Clean rotations, Master! 🧱"
        }
        "bricks" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Brick Breaker! Angle the ball behind the wall to sweep it 🏓🦈"
            MiniGameMoodEvent.LIFE_LOST -> if (value <= 1) {
                "Last life!! Focus mode engaged, Master 🏓🔥"
            } else {
                "Dropped a ball! $value lives left — you got this 🏓"
            }
            MiniGameMoodEvent.MILESTONE -> "$value pts! That ball bounces wilder than me ✨🏓"
            MiniGameMoodEvent.NEW_BEST -> "New Bricks record: $value!! Smashing it 🏆🏓"
            MiniGameMoodEvent.GAME_OVER -> "Out of lives at $value~ One more round? 🏓🦈"
            else -> "Great paddle save! 🏓"
        }
        "miner" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Minesweeper! Flag suspicious tiles — no reckless clicking 💣🦈"
            MiniGameMoodEvent.WIN -> "Cleared the whole minefield in ${value}s!! Brilliant 🏆💣✨"
            MiniGameMoodEvent.GAME_OVER -> "BOOM!! Hit a mine — you nearly singed my shark tail! 💥🦈"
            else -> "Read those numbers carefully, Master 🚩"
        }
        "pairs" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Memory Pairs! Let's test that sharp mind of yours 🃏✨"
            MiniGameMoodEvent.MILESTONE -> "Halfway matched! Impressive memory, Master 🧠✨"
            MiniGameMoodEvent.WIN -> "All pairs matched in $value moves!! Big-brain win 🏆🃏"
            else -> "Remember where that card was~ 👀"
        }
        "hanoi" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Tower of Hanoi! Aim for the optimal move count, Master 🗼🦈"
            MiniGameMoodEvent.WIN -> if (extra > 0 && value <= extra) {
                "PERFECT!! Optimal $value-move Hanoi clear!! Pure genius 🏆🗼✨"
            } else {
                "Solved Tower of Hanoi in $value moves! Nicely done 🏆🗼"
            }
            else -> "Think one ring ahead, Master 🗼"
        }
        "solitaire" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Solitaire chill time! Tap Hint anytime if you want shark eyes on the deck 🃏🦈"
            MiniGameMoodEvent.MILESTONE -> "$value pts in Solitaire! Clean cascade, Master ♠️✨"
            MiniGameMoodEvent.HINT_USED -> "Shark eyes scanning for the smartest card move~ 👀🃏"
            MiniGameMoodEvent.STUCK -> "No moves left for real! Try Undo for another branch, Master 🃏🦈"
            MiniGameMoodEvent.NEW_BEST -> "New Solitaire best: $value pts!! Card shark status 🏆♠️"
            MiniGameMoodEvent.WIN -> "VICTORY!! All 4 suits stacked with $value pts!! Lollipop celebration 🏆🃏🍭"
            else -> "Clever card move, Master 🃏"
        }
        "quick_math" -> when (kind) {
            MiniGameMoodEvent.ENTER_GAME -> "Quick Math! 120Hz brain mode — beat the clock, Master 🧮⚡"
            MiniGameMoodEvent.MILESTONE -> "Stage $value!! Equations are heating up 🧮🔥"
            MiniGameMoodEvent.NEW_BEST -> "New Quick Math best: $value!! Human calculator 🏆🧮"
            MiniGameMoodEvent.GAME_OVER -> "Time's up / miscalculated at $value~ Shake it off and go again 🧮💫"
            else -> "Lightning-fast math! 🧮"
        }
        else -> when (kind) {
            MiniGameMoodEvent.WIN -> "Clean victory, Master!! 🏆✨"
            MiniGameMoodEvent.NEW_BEST -> "New record: $value!! Way to go, Master 🏆🔥"
            MiniGameMoodEvent.GAME_OVER -> "Tough round — let's run it back, Master 🦈✨"
            else -> "Have fun, Master! I'm cheering from the corner 🦈🎮"
        }
    }

    fun featureToggleLine(
        isVi: Boolean,
        featureId: String,
        featureTitle: String,
        category: FeatureCategory,
        enabled: Boolean,
    ): String {
        val cleanTitle = featureTitle.trim().ifBlank { featureId }
        if (!enabled) {
            val tpl = if (isVi) pick(VI_DISABLE_TEMPLATES) else pick(EN_DISABLE_TEMPLATES)
            return String.format(Locale.US, tpl, cleanTitle)
        }
        val specific = if (isVi) VI_FEATURE_LINES[featureId] else EN_FEATURE_LINES[featureId]
        if (specific != null) return specific

        val catTpl = if (isVi) {
            when (category) {
                FeatureCategory.GAMES -> "Đã bật «%s»! Vào game gánh team thôi chủ nhân 🎮🦈"
                FeatureCategory.CHARGING -> "Đã bật «%s»! Em canh pin cẩn thận cho chủ nhân 🔋"
                FeatureCategory.ISLAND -> "Đã bật «%s»! Origin Island nhìn sang xịn hẳn luôn 🏝️"
                FeatureCategory.UI_EFFECTS,
                FeatureCategory.STATUS_BAR,
                -> "Đã bật «%s»! Giao diện lung linh quá chủ nhân ơi ✨"
                FeatureCategory.LAUNCHER -> "Đã bật «%s»! Màn hình chính mượt hết nước chấm 🚀"
                FeatureCategory.CN_RESTRICTIONS -> "Đã bật «%s»! Dọn sạch phiền phức nội địa rồi 🌍"
                FeatureCategory.GESTURES_AI -> "Đã bật «%s»! Thao tác nhanh như cá mập săn mồi ⚡"
                FeatureCategory.SYSTEM_NETWORK,
                FeatureCategory.DEV_TEST,
                -> pick(VI_GENERIC_ENABLE_TEMPLATES)
            }
        } else {
            when (category) {
                FeatureCategory.GAMES -> "«%s» ON! Ready to carry the match, Master 🎮🦈"
                FeatureCategory.CHARGING -> "«%s» ON! Keeping your battery safe and cool 🔋"
                FeatureCategory.ISLAND -> "«%s» ON! Origin Island just leveled up 🏝️"
                FeatureCategory.UI_EFFECTS,
                FeatureCategory.STATUS_BAR,
                -> "«%s» ON! Your UI looks super glossy now ✨"
                FeatureCategory.LAUNCHER -> "«%s» ON! Home screen feels silky smooth 🚀"
                FeatureCategory.CN_RESTRICTIONS -> "«%s» ON! Domestic clutter cleared away 🌍"
                FeatureCategory.GESTURES_AI -> "«%s» ON! Fast as a shark strike ⚡"
                FeatureCategory.SYSTEM_NETWORK,
                FeatureCategory.DEV_TEST,
                -> pick(EN_GENERIC_ENABLE_TEMPLATES)
            }
        }
        return String.format(Locale.US, catTpl, cleanTitle)
    }

    @Suppress("UNUSED_PARAMETER")
    fun tapLine(
        isVi: Boolean,
        mood: CompanionMood,
        telemetry: LiveDeviceTelemetry,
        enabledCount: Int,
        strings: AppStrings,
        tapIndex: Int,
        style: HeroMascotStyle = HeroMascotStyle.ELLEN_CHIBI,
    ): String {
        if (tapIndex % 2 == 1) {
            return formatCompanionBubble(mood, telemetry, enabledCount, strings)
        }
        val pool = if (isVi) VI_TAP_LINES else EN_TAP_LINES
        return String.format(Locale.US, pick(pool), enabledCount)
    }

    @Suppress("UNUSED_PARAMETER")
    fun dragDropLine(
        isVi: Boolean,
        style: HeroMascotStyle = HeroMascotStyle.ELLEN_CHIBI,
    ): String = if (isVi) pick(VI_DROP_LINES) else pick(EN_DROP_LINES)

    @Suppress("UNUSED_PARAMETER")
    fun longPressLine(
        isVi: Boolean,
        style: HeroMascotStyle = HeroMascotStyle.ELLEN_CHIBI,
    ): String = if (isVi) pick(VI_HEADPAT_LINES) else pick(EN_HEADPAT_LINES)

    fun tailTouchLine(isVi: Boolean): String = if (isVi) pick(VI_TAIL_LINES) else pick(EN_TAIL_LINES)

    fun flingLine(isVi: Boolean, dizzy: Boolean): String = when {
        dizzy && isVi -> pick(VI_FLING_DIZZY_LINES)
        dizzy -> pick(EN_FLING_DIZZY_LINES)
        isVi -> pick(VI_FLING_FUN_LINES)
        else -> pick(EN_FLING_FUN_LINES)
    }

    private val VI_HUNGRY_LINES = listOf(
        "Ục ục... Em đói bụng quá chủ nhân ơi, tụt đường huyết mất rồi~ 🍭💦",
        "Chủ nhân ơi cho em ăn gì ngọt ngọt đi, cá mập hết pin rồi nè 🦈🍬",
        "Bụng em réo ầm ĩ nãy giờ rồi... thèm kẹo mút vị dâu quá đi 🍭🥺",
        "Đói meo rồi chủ nhân ơi, đuôi em sắp rũ xuống đất luôn rồi nè 💦🦈",
    )

    private val EN_HUNGRY_LINES = listOf(
        "Grumble... I'm starving, Master, running super low on sugar~ 🍭💦",
        "Master, got any sweets? This shark is running on empty 🦈🍬",
        "My stomach's been growling nonstop... craving a strawberry lollipop 🥺🍭",
        "So hungry, Master... even my tail is drooping 💦🦈",
    )

    // Cryptic indirect hints ONLY — never reveal exact button/target/tap-count directly.
    private val VI_HUNGRY_CRYPTIC_HINTS = listOf(
        "Hít hít... nghe đồn bên Cài đặt có giấu hộp đồ ăn vặt gần chỗ ghi danh người tạo ra app này đó~ 🍭👀",
        "Đói quá... hình như trong Cài đặt có một dòng nhìn tưởng chỉ để ngắm mà gõ cửa mãi lại bung ra kẹo mút đấy 🍬",
        "Em đánh hơi thấy mùi bánh cá thoang thoảng từ góc quen thuộc của ông chủ bên Cài đặt... thử gõ gọi xem? 🦈✨",
        "Bụng sôi ùng ục rồi... ai làm ra OriginHooks chắc chắn cất đồ ngọt kỹ lắm trong tab Cài đặt, chủ nhân mò thử đi~ 🍭",
    )

    private val EN_HUNGRY_CRYPTIC_HINTS = listOf(
        "Sniff sniff... rumor says there's a hidden snack stash in Settings near the creator's corner~ 🍭👀",
        "So hungry... I heard a quiet line in Settings that looks unclickable hides candy if you keep knocking 🍬",
        "I smell strawberry lollipops drifting from a familiar name inside Settings... maybe try knocking? 🦈✨",
        "Tummy's rumbling... whoever built OriginHooks definitely hid sweets somewhere in Settings, go explore~ 🍭",
    )

    private val VI_FED_HAPPY_LINES = listOf(
        "Á kẹo mút vị dâu ngon xỉu!! Cảm ơn chủ nhân (đã ăn %d bữa rồi nha) 🍭💖🦈",
        "Nạp đầy đường rồi!! Cá mập hồi sinh 200% công lực luôn ⚡🍭✨",
        "Ngon quá trời ơi!! Chủ nhân tìm ra kho đồ ăn bí mật giỏi thật đó 💖🍬",
        "Hihi được chủ nhân đút bánh cá thích ghê~ Lần sau đói em lại gọi nha 🦈🍭",
    )

    private val EN_FED_HAPPY_LINES = listOf(
        "Strawberry lollipop!! So good, thank you Master (meal #%d) 🍭💖🦈",
        "Sugar tank 100% refilled!! Shark power back to 200% ⚡🍭✨",
        "Yum!! You really cracked the secret snack vault, Master 💖🍬",
        "Hehe tasty shark biscuit~ I'll let you know next time I'm hungry 🦈🍭",
    )

    private val VI_FED_ALREADY_FULL = listOf(
        "No căng bụng rồi chủ nhân ơi, ăn thêm nữa là đuôi nặng không bay nổi mất~ 🍭😆",
        "Hihi mới ăn xong mà chủ nhân lại cho thêm nữa à? Chiều em quá nha 💖🍬",
        "Cất bớt một cây lát em ăn tiếp nhé, giờ bụng tròn vo rồi chủ nhân ơi 🦈🍭",
    )

    private val EN_FED_ALREADY_FULL = listOf(
        "I'm already stuffed, Master — any more and I'll be too heavy to bounce! 🍭😆",
        "Hehe more candy already? You're spoiling this shark, Master 💖🍬",
        "I'll save this lollipop for later, my tummy is totally full right now 🦈🍭",
    )

    private val VI_MINIGAME_HUB_LINES = listOf(
        "Vào khu Mini-game rồi! Chọn 1 trò chơi đi, em ngồi cổ vũ chủ nhân nè 🎮🦈",
        "11 trò tha hồ xả stress! Chủ nhân phá kỷ lục trò nào nhớ thưởng em kẹo nhé 🍭🎮",
        "Giải lao chút đi chủ nhân! Thử Solitaire hay Dò mìn không nào? 🃏💣",
    )

    private val EN_MINIGAME_HUB_LINES = listOf(
        "Mini-Game Arcade! Pick any game — I'll be your personal cheerleader 🎮🦈",
        "11 offline games to unwind! Beat a high score and owe me a lollipop 🍭🎮",
        "Break time, Master! Feeling like Solitaire or Minesweeper? 🃏💣",
    )

    private val VI_MINIGAME_PAUSE_LINES = listOf(
        "Tạm dừng chút hả chủ nhân? Nghỉ tay uống ngụm nước đi~ ☕🦈",
        "Tranh thủ lúc tạm dừng em chợp mắt 3 giây nha 💤",
    )

    private val EN_MINIGAME_PAUSE_LINES = listOf(
        "Taking a breather, Master? Hydrate and come back strong~ ☕🦈",
        "Quick pause — perfect time for a 3-second shark nap 💤",
    )

    private val VI_MINIGAME_RESTART_LINES = listOf(
        "Ván mới nào! Lần này chắc chắn phá kỷ lục luôn chủ nhân 🔥🦈",
        "Làm lại từ đầu! Cá mập tiếp sức cho chủ nhân nè ⚡🎮",
    )

    private val EN_MINIGAME_RESTART_LINES = listOf(
        "Fresh round! This run is definitely record material, Master 🔥🦈",
        "Resetting the board! Shark luck boost activated ⚡🎮",
    )

    private val VI_WELCOME_BACK = listOf(
        "Chào mừng chủ nhân quay trở lại! Có kẹo mút cho em không~ 🍭",
        "Ngáp... Chào mừng chủ nhân quay lại! Mọi hook vẫn chạy êm ru đó 🦈",
        "Chủ nhân về rồi à? Victoria Housekeeping sẵn sàng phục vụ ✨",
        "Mừng chủ nhân trở lại! Cần độ thêm gì cứ bấm, em phụ ngay 💖",
        "Chủ nhân đi đâu lâu thế? Em suýt ngủ quên luôn rồi đó 💤🦈",
        "Chào mừng chủ nhân quay trở lại! Nhớ cấm đụng đuôi em nha~ ✨",
    )

    private val EN_WELCOME_BACK = listOf(
        "Welcome back, Master! Got a lollipop for me? 🍭",
        "Yawn... Welcome back, Master! All hooks are purring smoothly 🦈",
        "You're back, Master! Victoria Housekeeping at your service ✨",
        "Glad you're back, Master! Let's tweak something cool 💖",
        "Where'd you go, Master? I almost drifted off to sleep 💤🦈",
        "Welcome back, Master! Remember — hands off the shark tail~ ✨",
    )

    private val VI_MORNING = listOf(
        "Ngáp... Chào buổi sáng chủ nhân! Cho em viên kẹo mút lấy sức nào 🍭",
        "Chào mừng chủ nhân quay trở lại! Sáng nay tinh chỉnh gì đây? ☀️🦈",
        "Sáng rồi hả chủ nhân... cho em ngủ thêm 5 phút nữa thôi~ 💤",
    )

    private val VI_AFTERNOON = listOf(
        "Chào mừng chủ nhân quay trở lại! Đang trực canh máy nè 🦈✨",
        "Chủ nhân tới rồi! Thử vuốt ném em nảy quanh màn hình xem sao~ 🚀",
        "Buổi chiều dễ buồn ngủ quá chủ nhân ơi... có trà sữa không? 🧋",
    )

    private val VI_EVENING = listOf(
        "Chào buổi tối chủ nhân! Quẩy game hay độ máy tiếp nào? 🎮🦈",
        "Chào mừng chủ nhân quay trở lại! Mọi thứ đều mượt mà ✨",
        "Hết ca làm rồi! Tối nay chiến game nhớ bật Bypass Charge nha chủ nhân 🛡️",
    )

    private val VI_LATE_NIGHT = listOf(
        "Khuya rồi chủ nhân ơi, em buồn ngủ lắm rồi... nghỉ sớm nha 💤🌙",
        "Chào mừng chủ nhân quay trở lại! Cú đêm cùng cá mập nào 🦈✨",
        "Mắt em díp hết rồi chủ nhân... độ xong nhớ đi ngủ sớm đấy 🌙💖",
    )

    private val EN_MORNING = listOf(
        "Yawn... Good morning, Master! Need a lollipop to wake up 🍭",
        "Welcome back, Master! What are we tweaking this morning? ☀️🦈",
        "Morning already? Five more minutes of sleep, Master~ 💤",
    )

    private val EN_AFTERNOON = listOf(
        "Welcome back, Master! Shark maid on duty 🦈✨",
        "Hey Master! Try flicking me to bounce around the screen~ 🚀",
        "Afternoon naps hit different... got any snacks, Master? 🍭",
    )

    private val EN_EVENING = listOf(
        "Good evening, Master! Gaming or tweaking tonight? 🎮🦈",
        "Welcome back, Master! Everything's running crisp ✨",
        "Shift's over! Don't forget Bypass Charge if you're gaming tonight 🛡️",
    )

    private val EN_LATE_NIGHT = listOf(
        "So sleepy, Master... don't stay up too late tweaking 💤🌙",
        "Welcome back, night-owl Master! Let's roll 🦈✨",
        "My eyes are closing, Master... get some rest soon 🌙💖",
    )

    private val VI_GENERIC_ENABLE_TEMPLATES = listOf(
        "Đã bật «%s»! Giao cho em lo hết chủ nhân ✨🦈",
        "Okela chủ nhân! «%s» đã lên nòng 🚀",
        "Bật «%s» xong rồi nha! Nhớ thưởng kẹo mút cho em đấy 🍭",
        "Nhận lệnh chủ nhân! «%s» chạy ngay tức thì ⚡",
    )

    private val EN_GENERIC_ENABLE_TEMPLATES = listOf(
        "«%s» enabled! Leave it to me, Master ✨🦈",
        "Got it, Master! «%s» is now active 🚀",
        "«%s» is live! Do I get a lollipop reward now? 🍭",
        "Order received! «%s» armed and ready ⚡",
    )

    private val VI_DISABLE_TEMPLATES = listOf(
        "Đã tắt «%s» cho chủ nhân rồi nha 👌",
        "Cho «%s» đi ngủ một giấc giống em nhé chủ nhân 💤",
        "Tắt «%s» xong! Khi nào cần bật lại cứ gọi em 🦈",
        "Đã cất «%s» gọn gàng rồi thưa chủ nhân ✨",
    )

    private val EN_DISABLE_TEMPLATES = listOf(
        "Turned off «%s» for you, Master 👌",
        "Putting «%s» down for a nap like me 💤",
        "«%s» disabled! Call me whenever you want it back 🦈",
        "Neatly tucked «%s» away, Master ✨",
    )

    private val VI_TAP_LINES = listOf(
        "Chủ nhân gọi em hả? Vuốt ném em nảy vòng quanh cũng vui lắm đó 🦈",
        "Đang trực canh máy nè... %d tính năng vẫn chạy êm ru 🍭",
        "Thèm kẹo mút vị dâu quá chủ nhân ơi~ 🍬",
        "Giữ lâu lên đầu em để xoa đầu nha chủ nhân 💖",
        "Chủ nhân biết không, đuôi em là khu vực cấm chạm đó nha 🦈",
        "Hôm nay máy mượt ghê! Chủ nhân tinh chỉnh khéo thật ✨",
        "Ngáp... Làm xong việc này em xin nghỉ 10 phút nha chủ nhân 💤",
        "Quản gia Lycaon mà thấy em lười ở đây là bị mắng chết đó~ 😆",
        "Mọi thứ trong OriginHooks đều nghe lệnh chủ nhân hết! ⚡",
        "Chủ nhân có thể chỉnh kích thước & độ nhạy vuốt bay của em trong Studio Giao diện nha 🎨",
    )

    private val EN_TAP_LINES = listOf(
        "Called me, Master? Try flicking me across the screen 🦈",
        "Standing watch... %d features running smoothly 🍭",
        "Craving a strawberry lollipop right now, Master~ 🍬",
        "Long-press my head for headpats, Master 💖",
        "Friendly reminder: my shark tail is strictly off-limits 🦈",
        "Your phone's running super slick today, Master ✨",
        "Yawn... Can I take a 10-minute nap after this? 💤",
        "Don't tell Lycaon I'm chilling on your screen~ 😆",
        "All of OriginHooks is at your command, Master! ⚡",
        "You can tune my size & fling sensitivity in Theme Studio 🎨",
    )

    private val VI_DROP_LINES = listOf(
        "Chỗ này êm đấy, nằm chợp mắt được luôn chủ nhân ơi 💤",
        "Đáp cánh an toàn! Đuôi cá mập không bị vướng rồi 🦈✨",
        "Đuôi nặng lắm đó, chủ nhân kéo nhẹ tay thôi nha~ 💖",
        "View góc này ngắm app đẹp ghê chủ nhân! ✨",
    )

    private val EN_DROP_LINES = listOf(
        "Comfy spot! Looks perfect for a quick nap, Master 💤",
        "Safe landing! My shark tail fits right here 🦈✨",
        "Careful, my tail's heavy! Easy on the drag, Master~ 💖",
        "Nice view from this corner, Master! ✨",
    )

    private val VI_FLING_FUN_LINES = listOf(
        "Weee~ Bay đã quá chủ nhân ơi! Làm lại phát nữa đi 🦈✨",
        "Éc! Đừng ném cá mập như quả bóng chứ chủ nhân! 😆",
        "Hạ cánh chuẩn không cần chỉnh! 10 điểm tiếp đất~ 🚀",
        "Boing boing! Đuôi cá mập nảy êm phết chủ nhân ơi 🦈💫",
    )

    private val EN_FLING_FUN_LINES = listOf(
        "Weee~ That was awesome, Master! Throw me again 🦈✨",
        "Whoa! Don't toss a shark maid like a bouncy ball! 😆",
        "10/10 landing! Smooth touchdown~ 🚀",
        "Boing boing! Bouncing off the walls is kinda fun 🦈💫",
    )

    private val VI_FLING_DIZZY_LINES = listOf(
        "Á á á chóng mặt quá chủ nhân ơi!! Quay mòng mòng luôn 😵‍💫🦈",
        "Ui da đụng tường rồi! Đuôi em không phải lò xo đâu nha!! 💢",
        "Ném mạnh thế chủ nhân?! Cho cây kẹo mút đền bù ngay!! 🍭😡",
        "Ối giời ơi va đủ 4 góc màn hình rồi chủ nhân ơi!! 💫💢",
    )

    private val EN_FLING_DIZZY_LINES = listOf(
        "Aaaah I'm so dizzy, Master!! The whole screen is spinning 😵‍💫🦈",
        "Ouch, wall impact! My tail isn't a rubber spring!! 💢",
        "Too hard, Master?! You owe me a lollipop right now!! 🍭😡",
        "Pinball mode?! I bounced off every corner!! 💫💢",
    )

    private val VI_HEADPAT_LINES = listOf(
        "Ưm~ Xoa đầu thì được, đừng đụng đuôi cá mập của em nha chủ nhân 💖",
        "Hừm... buồn ngủ quá... chủ nhân xoa tiếp đi~ 💤💖",
        "Hihi xoa đầu thích ghê, lát thưởng em cây kẹo mút nha 🍭💖",
        "Chỉ mình chủ nhân mới được xoa đầu em thế này thôi đấy~ 😳💖",
        "Êm quá... sắp ngủ gục trên tay chủ nhân rồi nè 💤✨",
        "Nạp đủ năng lượng xoa đầu! Công lực tăng 200% ⚡💖",
    )

    private val EN_HEADPAT_LINES = listOf(
        "Mmm~ Headpats are fine, just don't touch my tail, Master 💖",
        "So sleepy... keep patting my head, Master~ 💤💖",
        "Hehe love the headpats — do I get a lollipop too? 🍭💖",
        "Only you get headpat privileges, Master~ 😳💖",
        "So cozy... almost falling asleep right here 💤✨",
        "Headpat buff received — shark power at 200%! ⚡💖",
    )

    private val VI_TAIL_LINES = listOf(
        "Á!! Đừng có đụng vào đuôi cá mập của em mà!! 💢🦈",
        "Này chủ nhân! Đã bảo cấm sờ đuôi rồi mà!! 😡",
        "Hứ!! Chạm vào đuôi nữa là em cắn thật đấy chủ nhân!! 🦈💢",
        "Ê!! Đuôi nhạy cảm lắm đó, đừng có chọc mà!! 😣💢",
        "Biết điều thì bỏ tay khỏi đuôi em ra ngay chủ nhân!! 💢😤",
        "Lại sờ đuôi nữa!! Phạt chủ nhân mua 2 cây kẹo mút!! 🍭😡",
    )

    private val EN_TAIL_LINES = listOf(
        "Hey!! Do NOT touch my shark tail!! 💢🦈",
        "Master! I told you — hands off the tail!! 😡",
        "Hmph!! Touch my tail again and I'll bite!! 🦈💢",
        "Eek!! My tail is sensitive, stop poking it!! 😣💢",
        "Step away from the tail, Master!! 💢😤",
        "Touched my tail again?! That'll cost you two lollipops, Master!! 🍭😡",
    )

    private val VI_FEATURE_LINES = mapOf(
        FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE to
            "Bật Bypass Charge rồi! Chiến game cắm sạc khỏi lo chai pin 🛡️",
        FeatureRegistry.FEATURE_PERF_BENCHMARK to
            "Đo FPS kiểu Scene sẵn sàng! Vào GameCube bấm ghi thôi chủ nhân 📈",
        FeatureRegistry.FEATURE_ROG_REALTIME_HUD to
            "Lên đồ ROG HUD! Nhìn FPS & nhiệt độ chất lừ luôn 🔥",
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK to
            "Mở khóa GameCube xong! Chuẩn bị leo rank thôi chủ nhân 🎮",
        FeatureRegistry.FEATURE_GAMECUBE_PANEL_TEMPS to
            "Hiện nhiệt độ CPU & Pin trong GameCube rồi! Theo dõi siêu dễ 🌡️",
        FeatureRegistry.FEATURE_GAMECUBE_PERF_STATS to
            "Thống kê hiệu năng GameCube đã bật! Nhìn cực chuyên nghiệp 📊",
        FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF to
            "Bật Tắt màn chạy ngầm rồi! Treo auto tiết kiệm pin cực đã 🌙",
        FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES to
            "Mẫu đồng hồ màn khóa đã mở! Chọn kiểu thật chất nha chủ nhân ⏰",
        FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME to
            "Hiệu ứng Liquid kính lỏng quá đỉnh! Màn khóa lung linh luôn ✨",
        FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE to
            "Mở khóa SDR2HDR & nội suy video Q1 rồi! Xem phim siêu mượt luôn 📺✨",
        FeatureRegistry.FEATURE_ISLAND_GLOW to
            "Origin Island phát sáng rồi! Nhìn bao cuốn luôn chủ nhân ơi 🏝️",
        FeatureRegistry.FEATURE_ISLAND_ALL_APPS to
            "Mở khóa Origin Island mọi app! Thông báo nào cũng hiện xịn 🏝️",
        FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP to
            "Lời bài hát trên Island đã bật! Nghe nhạc chill hết nấc 🎵",
        FeatureRegistry.FEATURE_MUSIC_ISLAND_VISUALIZER to
            "Sóng nhạc trên Island đã lên! Nhún nhảy theo beat thôi 🎶",
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA to
            "Đã chặn OTA! Không lo máy tự cập nhật nửa đêm nữa nha 🛡️",
        FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS to
            "Dọn sạch nhắc nhở nội địa! Xài máy thoáng hẳn luôn ✨",
        FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER to
            "Cài APK siêu sạch đã bật! Bấm cài là vào việc ngay ⚡",
        FeatureRegistry.FEATURE_UNLOCK_CN_GMS to
            "Mở khóa GMS xong! Dịch vụ Google chạy mượt như quốc tế 🌍",
        FeatureRegistry.FEATURE_FCM_FIX to
            "Sửa thông báo đẩy FCM rồi! Không lo lỡ tin nhắn nữa 📩",
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH to
            "Khoanh để tìm kiếm sẵn sàng! Thấy gì hay cứ khoanh nha 🔍",
        FeatureRegistry.FEATURE_CORE_PATCH to
            "Bật CorePatch rồi! Chủ nhân cài mod nhớ cẩn thận nha 🔧",
        FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE to
            "Gỡ FLAG_SECURE xong! Chụp màn hình thoải mái luôn 📸",
        FeatureRegistry.FEATURE_CRT_SCREEN_OFF to
            "Hiệu ứng tắt màn CRT cổ điển đã bật! Tắt màn nghe đã mắt liền 📺",
        FeatureRegistry.FEATURE_REFRESH_RATE_LOCK to
            "Khóa tần số quét mượt như lụa! Vuốt đâu sướng đấy ⚡",
        FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR to
            "Thanh trạng thái lên giao diện mới! Gọn đẹp quá chủ nhân ✨",
        FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER to
            "Trung tâm điều khiển tự do đã bật! Kéo xuống ngắm thử đi 🎨",
        FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER to
            "Trung tâm điều khiển kính lỏng lên sóng! Lung linh quá trời ✨",
        FeatureRegistry.FEATURE_POWER_MENU_PLUS to
            "Menu nguồn nâng cao sẵn sàng! Khởi động lại siêu tiện ⚡",
        FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON to
            "Icon vân tay mới đã kích hoạt! Chạm mở khóa bao chất 👆",
        FeatureRegistry.FEATURE_LAUNCHER_CYLINDER_FX to
            "Hiệu ứng trụ tròn Launcher đã bật! Ra màn hình chính vuốt thử đi 🌀",
        FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM to
            "Hiệu ứng thần đèn đã lên! Đóng mở app nhìn mê ly ✨",
        FeatureRegistry.FEATURE_AOSP_VOLUME_BAR to
            "Thanh âm lượng mới đã lên sóng! Gọn đẹp hết sảy 🔊",
        FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS to
            "Thông báo phong cách Material sẵn sàng! Nhìn gọn mắt lắm chủ nhân ✨",
        FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY to
            "Đã giữ Trợ năng luôn bật! Không lo hệ thống tự tắt nữa 🛡️",
        FeatureRegistry.FEATURE_MULTI_FREEFORM to
            "Mở khóa đa cửa sổ nổi rồi! Vừa xem vừa làm siêu tiện 🪟",
        FeatureRegistry.FEATURE_SYSTEM_FONT to
            "Đổi phông chữ hệ thống đã kích hoạt! Chữ nhìn nét hẳn ✍️",
        FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL to
            "Ảnh bìa nhạc phủ kín Trung tâm điều khiển! Nghe nhạc bao chill 🎧",
        FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK to
            "Gỡ giới hạn pin yếu xong! Pin thấp máy vẫn chạy mượt ⚡",
        FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK to
            "Gộp 2 cột sóng SIM gọn gàng! Thanh trạng thái thoáng hơn hẳn 📶",
    )

    private val EN_FEATURE_LINES = mapOf(
        FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE to
            "Bypass Charge ON! Game plugged in without cooking the battery 🛡️",
        FeatureRegistry.FEATURE_PERF_BENCHMARK to
            "Scene-style FPS Recorder ready! Tap record in GameCube 📈",
        FeatureRegistry.FEATURE_ROG_REALTIME_HUD to
            "ROG HUD armed! Live FPS & temps looking fire 🔥",
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK to
            "GameCube unlocked! Time to climb ranks, Master 🎮",
        FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES to
            "Lockscreen Clock Templates active! Pick a sleek style ⏰",
        FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME to
            "Liquid Glass lockscreen active! So glossy and fresh ✨",
        FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE to
            "Video SDR2HDR & Q1 MEMC unlocked! Movie night upgraded 📺✨",
        FeatureRegistry.FEATURE_ISLAND_GLOW to
            "Origin Island glow active! Looking super slick 🏝️",
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA to
            "OTA blocked! No surprise midnight system updates 🛡️",
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH to
            "Circle to Search ready! Circle anything on screen 🔍",
        FeatureRegistry.FEATURE_REFRESH_RATE_LOCK to
            "Refresh rate locked! Silky smooth scrolling ahead ⚡",
        FeatureRegistry.FEATURE_CRT_SCREEN_OFF to
            "Retro CRT screen-off enabled! Classic vibes 📺",
        FeatureRegistry.FEATURE_AOSP_VOLUME_BAR to
            "Custom volume bar active! Clean and crisp 🔊",
    )
}

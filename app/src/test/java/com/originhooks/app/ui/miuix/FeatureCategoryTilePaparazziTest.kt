package com.originhooks.app.ui.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.ide.common.rendering.api.SessionParams
import com.originhooks.app.ui.AppIcons
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Snapshot tests verifying [FeatureCategoryTile] never clips the progress bar or enabled/total
 * count across long multi-line titles (Russian, Vietnamese) and large system font scales.
 *
 * Run on Linux x86_64 / GitHub Actions:
 *   ./gradlew :app:recordPaparazziDebug
 *   ./gradlew :app:verifyPaparazziDebug
 */
class FeatureCategoryTilePaparazziTest {

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5,
        renderingMode = SessionParams.RenderingMode.SHRINK,
    )

    @Test
    fun russianLongTitles_defaultFontScale() {
        paparazzi.snapshot {
            CategoryTileRowPreview(
                leftTitle = "Снятие ограничений CN ROM",
                rightTitle = "Жесты и ИИ",
                fontScale = 1.0f,
            )
        }
    }

    @Test
    fun russianLongTitles_largeFontScale() {
        paparazzi.snapshot {
            CategoryTileRowPreview(
                leftTitle = "Снятие ограничений CN ROM",
                rightTitle = "Интерфейс и статус-бар",
                fontScale = 1.3f,
            )
        }
    }

    @Test
    fun vietnameseLongTitles_largeFontScale() {
        paparazzi.snapshot {
            CategoryTileRowPreview(
                leftTitle = "Giao diện & Thanh trạng thái",
                rightTitle = "Gỡ giới hạn ROM CN",
                fontScale = 1.3f,
            )
        }
    }

    @Composable
    private fun CategoryTileRowPreview(
        leftTitle: String,
        rightTitle: String,
        fontScale: Float,
    ) {
        val baseDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(
                density = baseDensity.density,
                fontScale = fontScale,
            ),
        ) {
            MiuixTheme {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        FeatureCategoryTile(
                            title = leftTitle,
                            enabledCount = 3,
                            totalCount = 11,
                            hasUnseenBadge = true,
                            icon = AppIcons.LockOpen,
                            accent = Color(0xFFFBBF24),
                            onClick = { /* no-op snapshot */ },
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        FeatureCategoryTile(
                            title = rightTitle,
                            enabledCount = 0,
                            totalCount = 5,
                            hasUnseenBadge = true,
                            icon = AppIcons.Sparkles,
                            accent = Color(0xFFF472B6),
                            onClick = { /* no-op snapshot */ },
                        )
                    }
                }
            }
        }
    }
}

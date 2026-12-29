package com.originhooks.app.ui.miuix

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.ImageView
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.theme.LocalUiStyle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class FeaturePreviewAssets(
    val images: List<String> = emptyList(),
    val video: String? = null,
)

private val PREVIEW_IMAGE_EXT = Regex(".*\\.(png|jpg|jpeg|webp|gif)$", RegexOption.IGNORE_CASE)
private val PREVIEW_VIDEO_EXT = Regex(".*\\.(mp4|webm)$", RegexOption.IGNORE_CASE)

fun loadFeaturePreviewAssets(context: Context, featureId: String): FeaturePreviewAssets {
    val base = "previews/$featureId"
    val files = runCatching { context.assets.list(base)?.toList().orEmpty() }.getOrDefault(emptyList())
    if (files.isEmpty()) return FeaturePreviewAssets()
    val images = files.filter { PREVIEW_IMAGE_EXT.matches(it) }
        .sorted()
        .map { "$base/$it" }
    val video = files.filter { PREVIEW_VIDEO_EXT.matches(it) }
        .sorted()
        .firstOrNull()
        ?.let { "$base/$it" }
    return FeaturePreviewAssets(images = images, video = video)
}

@Composable
fun FeaturePreviewDialog(
    featureId: String,
    title: String,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var assets by remember(featureId) { mutableStateOf<FeaturePreviewAssets?>(null) }
    var showVideo by remember(featureId) { mutableStateOf(false) }

    LaunchedEffect(featureId) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching { loadFeaturePreviewAssets(context, featureId) }.getOrDefault(FeaturePreviewAssets())
        }
        assets = loaded
        // If only a video is bundled, open on the video tab instead of an empty screenshot tab.
        if (loaded.images.isEmpty() && loaded.video != null) {
            showVideo = true
        }
    }

    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        MaterialAlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(28.dp),
            title = {
                MaterialText(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                FeaturePreviewDialogBody(
                    featureId = featureId,
                    assets = assets,
                    showVideo = showVideo,
                    onShowVideoChange = { showVideo = it },
                    includeDoneButton = false,
                    onDismiss = onDismiss,
                )
            },
            confirmButton = {
                MaterialTextButton(onClick = onDismiss) {
                    MaterialText(strings.done)
                }
            },
        )
    } else {
        OverlayDialog(
            title = title,
            show = true,
            onDismissRequest = onDismiss,
        ) {
            FeaturePreviewDialogBody(
                featureId = featureId,
                assets = assets,
                showVideo = showVideo,
                onShowVideoChange = { showVideo = it },
                includeDoneButton = true,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
private fun FeaturePreviewDialogBody(
    featureId: String,
    assets: FeaturePreviewAssets?,
    showVideo: Boolean,
    onShowVideoChange: (Boolean) -> Unit,
    includeDoneButton: Boolean,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 430.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val a = assets
        if (a == null) {
            Text(strings.featurePreviewLoading, style = MiuixTheme.textStyles.body2)
        } else if (a.images.isEmpty() && a.video == null) {
            AutoFeaturePreview(
                featureId = featureId,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp)),
            )
            Text(
                text = strings.featurePreviewAutoCaption,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        } else {
            Text(
                text = strings.featurePreviewHint,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (a.video != null && a.images.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onShowVideoChange(false) },
                        modifier = Modifier.weight(1f),
                        colors = if (!showVideo) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                    ) { Text(strings.featurePreviewScreenshot) }
                    Button(
                        onClick = { onShowVideoChange(true) },
                        modifier = Modifier.weight(1f),
                        colors = if (showVideo) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
                    ) { Text(strings.featurePreviewVideo) }
                }
            }

            if (showVideo && a.video != null) {
                PreviewVideoPlayer(
                    assetPath = a.video,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MiuixTheme.colorScheme.surfaceVariant),
                )
            } else if (a.images.isEmpty()) {
                Text(strings.featurePreviewNoScreenshot, style = MiuixTheme.textStyles.body2)
            } else {
                a.images.forEach { path ->
                    PreviewAssetImage(
                        path = path,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MiuixTheme.colorScheme.surfaceVariant),
                    )
                }
            }
        }

        if (includeDoneButton) {
            Spacer(Modifier.height(4.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(strings.done)
            }
        }
    }
}

/**
 * Compact autoplaying preview shown right inside the feature info dialog when
 * the feature has at least one bundled image/GIF/WebP. Self-hides otherwise.
 * Tapping it opens the full preview dialog.
 */
@Composable
fun FeaturePreviewInline(
    featureId: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var firstImage by remember(featureId) { mutableStateOf<String?>(null) }
    var loaded by remember(featureId) { mutableStateOf(false) }

    LaunchedEffect(featureId) {
        val loadedAssets = withContext(Dispatchers.IO) {
            runCatching { loadFeaturePreviewAssets(context, featureId) }.getOrNull()
        }
        firstImage = loadedAssets?.images?.firstOrNull()
        loaded = true
    }

    val image = firstImage
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .background(MiuixTheme.colorScheme.surfaceVariant)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when {
            !loaded -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp),
                )
            }
            image != null -> {
                PreviewAssetImage(
                    path = image,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp)),
                    maxHeight = 130.dp,
                )
            }
            else -> {
                AutoFeaturePreview(
                    featureId = featureId,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            }
        }
        Text(
            text = strings.featurePreviewBtn,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/**
 * Decodes bundled preview images, including animated GIF and animated WebP
 * (ImageDecoder returns an AnimatedImageDrawable for those; minSdk is 29).
 * Off-main-thread so the dialog stays responsive.
 */
private fun decodeAssetPreview(context: Context, path: String): Drawable? = runCatching {
    val source = ImageDecoder.createSource(context.assets, path)
    ImageDecoder.decodeDrawable(source).also { drawable ->
        if (drawable is AnimatedImageDrawable) {
            drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
    }
}.getOrNull()

@Composable
private fun PreviewAssetImage(
    path: String,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 420.dp,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    var failed by remember(path) { mutableStateOf(false) }
    val drawable by produceState<Drawable?>(initialValue = null, path) {
        val decoded = withContext(Dispatchers.IO) {
            decodeAssetPreview(context, path)
        }
        if (decoded == null) failed = true
        value = decoded
    }

    val current = drawable
    DisposableEffect(current) {
        onDispose {
            (current as? AnimatedImageDrawable)?.stop()
        }
    }

    when {
        current != null -> {
            AndroidView(
                factory = { ctx ->
                    ImageView(ctx).apply {
                        adjustViewBounds = true
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                },
                update = { imageView ->
                    if (imageView.drawable !== current) {
                        imageView.setImageDrawable(current)
                    }
                    if (current is AnimatedImageDrawable && !current.isRunning) {
                        current.start()
                    }
                },
                modifier = modifier.heightIn(max = maxHeight),
            )
        }
        failed -> {
            Box(
                modifier = modifier
                    .heightIn(min = 72.dp)
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = strings.featurePreviewImageError,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        else -> {
            // Loading state: reserve a small placeholder while the frame decodes.
            Box(modifier = modifier.heightIn(min = 72.dp))
        }
    }
}

@Composable
private fun PreviewVideoPlayer(assetPath: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val videoRef = remember(assetPath) { arrayOfNulls<VideoView>(1) }
    var failed by remember(assetPath) { mutableStateOf(false) }

    // Copy asset to cache off the main thread for VideoView (it needs a file/uri it can read reliably).
    val uri by produceState<Uri?>(initialValue = null, assetPath) {
        val prepared = withContext(Dispatchers.IO) {
            runCatching {
                val safeName = assetPath.replace('/', '_').replace('\\', '_')
                val outFile = File(context.cacheDir, "preview_$safeName")
                if (!outFile.exists() || outFile.length() == 0L) {
                    context.assets.open(assetPath).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                Uri.fromFile(outFile)
            }.getOrNull()
        }
        if (prepared == null) failed = true
        value = prepared
    }

    DisposableEffect(assetPath) {
        onDispose { videoRef[0]?.stopPlayback() }
    }

    val readyUri = uri
    when {
        readyUri != null -> {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(readyUri)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            mp.setVolume(0f, 0f)
                            start()
                        }
                        videoRef[0] = this
                    }
                },
                modifier = modifier,
            )
        }
        failed -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(LocalAppStrings.current.featurePreviewVideoError, style = MiuixTheme.textStyles.body2)
            }
        }
        else -> {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                Text(LocalAppStrings.current.featurePreviewLoading, style = MiuixTheme.textStyles.body2)
            }
        }
    }
}

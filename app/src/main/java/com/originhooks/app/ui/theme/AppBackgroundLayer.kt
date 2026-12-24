package com.originhooks.app.ui.theme

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.DynamicVideoEngine
import com.originhooks.app.theme.ThemeMediaStorage
import java.io.File

/**
 * Full-screen global background layer placed behind the entire OriginHooks MiuixShell.
 */
@Composable
fun AppBackgroundLayer(
    settings: AppUiSettings,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (!settings.hasGlobalBackground) return
    MediaSurfaceLayer(
        imagePath = settings.bgImagePath,
        dynamicPath = settings.dynamicBgPath,
        blurPercent = settings.bgBlurPercent,
        scrimPercent = settings.bgScrimPercent,
        muted = settings.dynamicBgMuted,
        speedPercent = settings.dynamicBgSpeedPercent,
        videoEngine = settings.videoEngine,
        paused = paused,
        updatedAt = settings.bgUpdatedAt,
        focusX = settings.bgFocusX,
        focusY = settings.bgFocusY,
        zoomPercent = settings.bgZoomPercent,
        modifier = modifier,
    )
}

/**
 * Reusable media surface supporting:
 * - Static images (PNG/JPG/WebP) + animated GIF/WebP via Coil 3 (`AnimatedImageDecoder`)
 * - Dynamic MP4/WebM/MKV videos via Hybrid Engine:
 *   1) Media3 `ExoPlayer` bound directly to `TextureView` (zero `media3-ui` bloat, gapless loop, speed control)
 *   2) Automatic fallback or user-selectable Native `MediaPlayer` (ultra low power)
 * - GPU Blur (`Modifier.blur` on API 31+ / OriginOS 5 & 6) + Light/Dark Scrim overlay.
 */
@Composable
fun MediaSurfaceLayer(
    imagePath: String,
    dynamicPath: String,
    blurPercent: Int,
    scrimPercent: Int,
    muted: Boolean,
    speedPercent: Int,
    videoEngine: DynamicVideoEngine,
    paused: Boolean = false,
    updatedAt: Long = 0L,
    focusX: Float = 0f,
    focusY: Float = 0f,
    zoomPercent: Int = 100,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolvedFile = remember(dynamicPath, imagePath, updatedAt) {
        ThemeMediaStorage.resolveMediaFile(context, dynamicPath)
            ?: ThemeMediaStorage.resolveMediaFile(context, imagePath)
    } ?: return

    val fx = focusX.coerceIn(-1f, 1f)
    val fy = focusY.coerceIn(-1f, 1f)
    val zoom = zoomPercent.coerceIn(100, 250) / 100f
    val blurClamped = blurPercent.coerceIn(0, 100)
    val blurDp = (blurClamped * 0.28f).dp
    val blurModifier = if (blurClamped > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(radius = blurDp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .then(blurModifier),
        ) {
            if (ThemeMediaStorage.isVideoFile(resolvedFile.name)) {
                DualEngineVideoView(
                    file = resolvedFile,
                    preferredEngine = videoEngine,
                    muted = muted,
                    speedPercent = speedPercent,
                    paused = paused,
                    focusX = fx,
                    focusY = fy,
                    zoom = zoom,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val imageLoader = remember(context) { ThemeMediaStorage.imageLoader(context) }
                val request = remember(resolvedFile.absolutePath, updatedAt, blurClamped) {
                    ImageRequest.Builder(context)
                        .data(resolvedFile)
                        .memoryCacheKey("${resolvedFile.absolutePath}_$updatedAt")
                        // Avoid hardware bitmap issues when Compose GPU RenderEffect blur is active
                        .allowHardware(blurClamped == 0)
                        .build()
                }
                AsyncImage(
                    model = request,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    alignment = BiasAlignment(fx, fy),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            transformOrigin = TransformOrigin((fx + 1f) * 0.5f, (fy + 1f) * 0.5f)
                        },
                )
            }
        }

        // Fallback soft veil for API 29-30 where Modifier.blur is a no-op
        if (blurClamped > 0 && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = (blurClamped / 100f) * 0.22f)),
            )
        }

        // Adjustable Light/Dark scrim (-80..+80)
        val scrim = scrimPercent.coerceIn(-80, 80)
        if (scrim != 0) {
            val overlay = if (scrim < 0) {
                Color.Black.copy(alpha = (-scrim) / 100f)
            } else {
                Color.White.copy(alpha = scrim / 100f)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(overlay),
            )
        }
    }
}

@Composable
private fun DualEngineVideoView(
    file: File,
    preferredEngine: DynamicVideoEngine,
    muted: Boolean,
    speedPercent: Int,
    paused: Boolean,
    focusX: Float,
    focusY: Float,
    zoom: Float,
    modifier: Modifier = Modifier,
) {
    var activeEngine by remember(file.absolutePath, preferredEngine) {
        mutableStateOf(preferredEngine)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var lifecycleResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> lifecycleResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> lifecycleResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val shouldPlay = lifecycleResumed && !paused

    if (activeEngine == DynamicVideoEngine.AUTO_EXOPLAYER) {
        ExoPlayerTextureVideo(
            file = file,
            muted = muted,
            speedPercent = speedPercent,
            shouldPlay = shouldPlay,
            focusX = focusX,
            focusY = focusY,
            zoom = zoom,
            onFatalError = { activeEngine = DynamicVideoEngine.NATIVE_LOW_POWER },
            modifier = modifier,
        )
    } else {
        NativeMediaPlayerTextureVideo(
            file = file,
            muted = muted,
            speedPercent = speedPercent,
            shouldPlay = shouldPlay,
            focusX = focusX,
            focusY = focusY,
            zoom = zoom,
            modifier = modifier,
        )
    }
}

@Composable
private fun ExoPlayerTextureVideo(
    file: File,
    muted: Boolean,
    speedPercent: Int,
    shouldPlay: Boolean,
    focusX: Float,
    focusY: Float,
    zoom: Float,
    onFatalError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var videoWidth by remember(file.absolutePath) { mutableIntStateOf(0) }
    var videoHeight by remember(file.absolutePath) { mutableIntStateOf(0) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

    val exoPlayer = remember(file.absolutePath) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = if (muted) 0f else 1f
            setPlaybackSpeed(speedPercent.coerceIn(50, 150) / 100f)
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            playWhenReady = shouldPlay
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                    textureViewRef?.let { tv ->
                        applyCenterCropMatrix(tv, videoWidth, videoHeight, focusX, focusY, zoom)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                onFatalError()
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            runCatching { exoPlayer.clearVideoTextureView(textureViewRef) }
            runCatching { exoPlayer.release() }
        }
    }

    LaunchedEffect(exoPlayer, muted) {
        exoPlayer.volume = if (muted) 0f else 1f
    }

    LaunchedEffect(exoPlayer, speedPercent) {
        runCatching {
            exoPlayer.setPlaybackSpeed(speedPercent.coerceIn(50, 150) / 100f)
        }
    }

    LaunchedEffect(exoPlayer, shouldPlay) {
        exoPlayer.playWhenReady = shouldPlay
    }

    LaunchedEffect(textureViewRef, videoWidth, videoHeight, focusX, focusY, zoom) {
        textureViewRef?.let { tv ->
            if (tv.isAvailable) {
                applyCenterCropMatrix(tv, videoWidth, videoHeight, focusX, focusY, zoom)
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        exoPlayer.setVideoTextureView(this@apply)
                        applyCenterCropMatrix(this@apply, videoWidth, videoHeight, focusX, focusY, zoom)
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        applyCenterCropMatrix(this@apply, videoWidth, videoHeight, focusX, focusY, zoom)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { exoPlayer.clearVideoTextureView(this@apply) }
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
                textureViewRef = this
                if (isAvailable) {
                    exoPlayer.setVideoTextureView(this)
                }
            }
        },
        update = { tv ->
            textureViewRef = tv
            if (tv.isAvailable) {
                applyCenterCropMatrix(tv, videoWidth, videoHeight, focusX, focusY, zoom)
            }
        },
    )
}

@Composable
private fun NativeMediaPlayerTextureVideo(
    file: File,
    muted: Boolean,
    speedPercent: Int,
    shouldPlay: Boolean,
    focusX: Float,
    focusY: Float,
    zoom: Float,
    modifier: Modifier = Modifier,
) {
    var mediaPlayerRef by remember(file.absolutePath) { mutableStateOf<MediaPlayer?>(null) }
    var surfaceRef by remember(file.absolutePath) { mutableStateOf<Surface?>(null) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var videoWidth by remember(file.absolutePath) { mutableIntStateOf(0) }
    var videoHeight by remember(file.absolutePath) { mutableIntStateOf(0) }
    var prepared by remember(file.absolutePath) { mutableStateOf(false) }

    fun releaseNative() {
        runCatching { mediaPlayerRef?.stop() }
        runCatching { mediaPlayerRef?.release() }
        mediaPlayerRef = null
        runCatching { surfaceRef?.release() }
        surfaceRef = null
        prepared = false
    }

    DisposableEffect(file.absolutePath) {
        onDispose { releaseNative() }
    }

    LaunchedEffect(mediaPlayerRef, prepared, muted) {
        val mp = mediaPlayerRef
        if (mp != null && prepared) {
            val vol = if (muted) 0f else 1f
            runCatching { mp.setVolume(vol, vol) }
        }
    }

    LaunchedEffect(mediaPlayerRef, prepared, speedPercent) {
        val mp = mediaPlayerRef
        if (mp != null && prepared) {
            runCatching {
                val speed = speedPercent.coerceIn(50, 150) / 100f
                val params = mp.playbackParams
                params.speed = speed
                mp.playbackParams = params
            }
        }
    }

    LaunchedEffect(mediaPlayerRef, prepared, shouldPlay) {
        val mp = mediaPlayerRef
        if (mp != null && prepared) {
            runCatching {
                if (shouldPlay && !mp.isPlaying) {
                    mp.start()
                } else if (!shouldPlay && mp.isPlaying) {
                    mp.pause()
                }
            }
        }
    }

    LaunchedEffect(textureViewRef, videoWidth, videoHeight, focusX, focusY, zoom) {
        textureViewRef?.let { tv ->
            if (tv.isAvailable) {
                applyCenterCropMatrix(tv, videoWidth, videoHeight, focusX, focusY, zoom)
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                textureViewRef = this
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        releaseNative()
                        val surface = Surface(st)
                        surfaceRef = surface
                        val mp = MediaPlayer()
                        mediaPlayerRef = mp
                        runCatching {
                            mp.setDataSource(file.absolutePath)
                            mp.setSurface(surface)
                            mp.isLooping = true
                            val vol = if (muted) 0f else 1f
                            mp.setVolume(vol, vol)
                            mp.setOnVideoSizeChangedListener { _, vw, vh ->
                                if (vw > 0 && vh > 0) {
                                    videoWidth = vw
                                    videoHeight = vh
                                    applyCenterCropMatrix(this@apply, vw, vh, focusX, focusY, zoom)
                                }
                            }
                            mp.setOnPreparedListener { player ->
                                prepared = true
                                videoWidth = player.videoWidth
                                videoHeight = player.videoHeight
                                applyCenterCropMatrix(this@apply, videoWidth, videoHeight, focusX, focusY, zoom)
                                runCatching {
                                    val speed = speedPercent.coerceIn(50, 150) / 100f
                                    if (speed != 1f) {
                                        val params = player.playbackParams
                                        params.speed = speed
                                        player.playbackParams = params
                                    }
                                }
                                if (shouldPlay) {
                                    runCatching { player.start() }
                                }
                            }
                            mp.setOnErrorListener { _, _, _ -> true }
                            mp.prepareAsync()
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        applyCenterCropMatrix(this@apply, videoWidth, videoHeight, focusX, focusY, zoom)
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        releaseNative()
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        update = { tv ->
            textureViewRef = tv
            if (tv.isAvailable) {
                applyCenterCropMatrix(tv, videoWidth, videoHeight, focusX, focusY, zoom)
            }
        },
    )
}

private fun applyCenterCropMatrix(
    textureView: TextureView,
    videoWidth: Int,
    videoHeight: Int,
    focusX: Float = 0f,
    focusY: Float = 0f,
    zoom: Float = 1f,
) {
    val viewWidth = textureView.width.toFloat()
    val viewHeight = textureView.height.toFloat()
    if (viewWidth <= 0f || viewHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) return

    val viewRatio = viewWidth / viewHeight
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    var scaleX = 1f
    var scaleY = 1f
    if (videoRatio > viewRatio) {
        scaleX = videoRatio / viewRatio
    } else {
        scaleY = viewRatio / videoRatio
    }

    val z = zoom.coerceIn(1f, 2.5f)
    val tx = (focusX.coerceIn(-1f, 1f) + 1f) * 0.5f
    val ty = (focusY.coerceIn(-1f, 1f) + 1f) * 0.5f
    val matrix = Matrix()
    matrix.setScale(scaleX * z, scaleY * z, tx * viewWidth, ty * viewHeight)
    textureView.setTransform(matrix)
}

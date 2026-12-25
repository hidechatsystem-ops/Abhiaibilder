package com.example.ui.auth

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ui.components.AbhiBrandLogo
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.BrandVioletMist
import com.example.ui.theme.BrandVioletSoft
import com.example.ui.theme.CanvasWhite
import com.example.ui.theme.InkMuted

/**
 * Plays the bundled 5-second muted, looping H.264 showcase MP4 (`R.raw.abhi_showcase`)
 * inside a TextureView so Compose rounded corners, shadows, and scrolling clip cleanly.
 */
@Composable
fun ShowcaseHeroVideo(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val videoUri = remember(context) {
        Uri.parse("android.resource://${context.packageName}/${R.raw.abhi_showcase}")
    }

    var isFrameReady by remember { mutableStateOf(false) }
    var playbackFailed by remember { mutableStateOf(false) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }

    val videoAlpha by animateFloatAsState(
        targetValue = if (isFrameReady && !playbackFailed) 1f else 0f,
        animationSpec = tween(durationMillis = 280),
        label = "showcase_video_fade"
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val mp = mediaPlayerRef ?: return@LifecycleEventObserver
            try {
                when (event) {
                    Lifecycle.Event.ON_PAUSE -> if (mp.isPlaying) mp.pause()
                    Lifecycle.Event.ON_RESUME -> if (isFrameReady && !mp.isPlaying) mp.start()
                    else -> Unit
                }
            } catch (_: IllegalStateException) {
                // Ignore transient lifecycle state changes during player teardown.
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            try {
                mediaPlayerRef?.setOnPreparedListener(null)
                mediaPlayerRef?.setOnErrorListener(null)
                mediaPlayerRef?.setOnInfoListener(null)
                mediaPlayerRef?.setOnVideoSizeChangedListener(null)
                mediaPlayerRef?.release()
            } catch (_: Exception) {
            }
            mediaPlayerRef = null
            try {
                surfaceRef?.release()
            } catch (_: Exception) {
            }
            surfaceRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(960f / 510f)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFFF8F9FE), BrandVioletMist, Color(0xFFEFF6FF))
                )
            )
            .border(1.dp, BorderHairline, RoundedCornerShape(22.dp))
            .testTag("login_showcase_video"),
        contentAlignment = Alignment.Center
    ) {
        // Light-mode placeholder / fallback shown before the first decoded frame or on decoder error
        if (!isFrameReady || playbackFailed) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(BrandVioletSoft),
                    contentAlignment = Alignment.Center
                ) {
                    AbhiBrandLogo(size = 40.dp)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Prompt. Code. Preview. Publish.",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandViolet
                )
                if (playbackFailed) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Showcase video unavailable on this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                }
            }
        }

        if (!playbackFailed) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(videoAlpha),
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = false
                        contentDescription = "ABHI AI Builder 5-second animated app creation showcase video"
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                texture: SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                startPlayer(
                                    textureView = this@apply,
                                    surfaceTexture = texture,
                                    context = ctx,
                                    uri = videoUri,
                                    onPlayerCreated = { mp, surface ->
                                        mediaPlayerRef = mp
                                        surfaceRef = surface
                                    },
                                    onFirstFrame = { isFrameReady = true },
                                    onError = { playbackFailed = true }
                                )
                            }

                            override fun onSurfaceTextureSizeChanged(
                                texture: SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                val mp = mediaPlayerRef ?: return
                                try {
                                    applyCenterCropMatrix(
                                        textureView = this@apply,
                                        viewWidth = width,
                                        viewHeight = height,
                                        videoWidth = mp.videoWidth,
                                        videoHeight = mp.videoHeight
                                    )
                                } catch (_: IllegalStateException) {
                                }
                            }

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                try {
                                    mediaPlayerRef?.release()
                                } catch (_: Exception) {
                                }
                                mediaPlayerRef = null
                                try {
                                    surfaceRef?.release()
                                } catch (_: Exception) {
                                }
                                surfaceRef = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                        }
                    }
                }
            )
        }

        // Subtle live showcase badge overlay (non-blocking, bottom-right)
        if (isFrameReady && !playbackFailed) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = CanvasWhite.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .border(1.dp, BorderHairline.copy(alpha = 0.8f), RoundedCornerShape(999.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = BrandBlue,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "5s Preview",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandViolet,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun startPlayer(
    textureView: TextureView,
    surfaceTexture: SurfaceTexture,
    context: android.content.Context,
    uri: Uri,
    onPlayerCreated: (MediaPlayer, Surface) -> Unit,
    onFirstFrame: () -> Unit,
    onError: () -> Unit
) {
    val surface = Surface(surfaceTexture)
    val player = MediaPlayer()
    onPlayerCreated(player, surface)
    try {
        player.setDataSource(context, uri)
        player.setSurface(surface)
        player.isLooping = true
        player.setVolume(0f, 0f)
        player.setOnVideoSizeChangedListener { mp, vw, vh ->
            if (vw > 0 && vh > 0 && textureView.width > 0 && textureView.height > 0) {
                applyCenterCropMatrix(textureView, textureView.width, textureView.height, vw, vh)
            }
        }
        player.setOnInfoListener { _, what, _ ->
            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                onFirstFrame()
            }
            false
        }
        player.setOnPreparedListener { mp ->
            if (mp.videoWidth > 0 && mp.videoHeight > 0 && textureView.width > 0 && textureView.height > 0) {
                applyCenterCropMatrix(
                    textureView,
                    textureView.width,
                    textureView.height,
                    mp.videoWidth,
                    mp.videoHeight
                )
            }
            mp.setVolume(0f, 0f)
            mp.isLooping = true
            mp.start()
            onFirstFrame()
        }
        player.setOnErrorListener { _, _, _ ->
            onError()
            true
        }
        player.prepareAsync()
    } catch (_: Exception) {
        try {
            player.release()
        } catch (_: Exception) {
        }
        try {
            surface.release()
        } catch (_: Exception) {
        }
        onError()
    }
}

private fun applyCenterCropMatrix(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (videoRatio > viewRatio) {
        scaleX = videoRatio / viewRatio
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewRatio / videoRatio
    }
    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    }
    textureView.setTransform(matrix)
}

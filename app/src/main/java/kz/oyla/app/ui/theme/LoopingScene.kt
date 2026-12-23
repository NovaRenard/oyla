package kz.oyla.app.ui.theme

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.provider.Settings
import android.view.Surface
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * A silent looping video filling the screen. [poster], the loop's first frame, is shown until the video draws, and
 * stays when the video cannot play or animations are switched off on the device.
 */
@Composable
fun LoopingScene(@RawRes video: Int, @DrawableRes poster: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val motion = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    var view by remember { mutableStateOf<LoopVideoView?>(null) }
    Box(modifier) {
        Image(painterResource(poster), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (motion) AndroidView(factory = { LoopVideoView(it, video).also { v -> view = v } }, modifier = Modifier.fillMaxSize(), onRelease = LoopVideoView::release)
    }
    DisposableEffect(lifecycle, view) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view?.setActive(true)
                Lifecycle.Event.ON_PAUSE -> view?.setActive(false)
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

private class LoopVideoView(context: Context, @param:RawRes private val video: Int) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var active = true

    init {
        isOpaque = false
        alpha = 0f
        surfaceTextureListener = this
    }

    fun setActive(value: Boolean) {
        active = value
        if (!prepared) return
        runCatching { if (value) player?.start() else player?.pause() }
    }

    fun release() {
        prepared = false
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        release()
        val target = Surface(texture).also { surface = it }
        val next = MediaPlayer().also { player = it }
        runCatching {
            resources.openRawResourceFd(video).use { next.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            next.setSurface(target)
            next.isLooping = true
            next.setOnPreparedListener { prepared = true; crop(); if (active) it.start() }
            next.setOnInfoListener { _, what, _ -> if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) alpha = 1f; false }
            next.setOnErrorListener { _, _, _ -> alpha = 0f; release(); true }
            next.prepareAsync()
        }.onFailure { release() }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = crop()
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { release(); return true }
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    /** Fill the view and cut what sticks out, the same way as the poster's ContentScale.Crop. */
    private fun crop() {
        val p = player?.takeIf { prepared } ?: return
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f || h == 0f || p.videoWidth == 0 || p.videoHeight == 0) return
        val scale = maxOf(w / p.videoWidth, h / p.videoHeight)
        setTransform(Matrix().apply { setScale(p.videoWidth * scale / w, p.videoHeight * scale / h, w / 2, h / 2) })
    }
}

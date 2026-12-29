package kz.oyla.app.ui.session

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.security.MessageDigest
import java.util.Locale
import android.net.Uri

class ExerciseAudioPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    /** 0…1, how loud Oylik speaks relative to the tablet's own volume. */
    var volume: Float = 1f
        set(value) { field = value.coerceIn(0f, 1f); runCatching { mediaPlayer?.setVolume(field, field) } }
    private val speech get() = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }

    fun play(assetKey: String?, audioUrl: String?, deviceToken: String?, fallbackText: String) {
        val resourceId = assetKey?.let { rawId(it) }?.takeIf { it != 0 } ?: rawId(voiceKey(fallbackText))
        if (resourceId != 0) { playRaw(resourceId); return }
        if (!audioUrl.isNullOrBlank()) {
            runCatching {
                mediaPlayer?.release()
                mediaPlayer = MediaPlayer().also { player ->
                    player.setDataSource(context, Uri.parse(audioUrl), deviceToken?.takeIf { it.isNotBlank() }?.let { mapOf("Authorization" to "Bearer $it") } ?: emptyMap())
                    player.setOnPreparedListener { it.setVolume(volume, volume); it.start() }
                    player.setOnCompletionListener { it.release(); if (mediaPlayer === it) mediaPlayer = null }
                    player.prepareAsync()
                }
            }.onSuccess { return }
        }
        // A recording still playing must not talk over the synthesised word.
        mediaPlayer?.release(); mediaPlayer = null
        val player = tts ?: TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale("ru", "RU")
                tts?.speak(fallbackText, TextToSpeech.QUEUE_FLUSH, speech, "exercise-instruction")
            }
        }.also { tts = it }
        if (ttsReady) player.speak(fallbackText, TextToSpeech.QUEUE_FLUSH, speech, "exercise-instruction")
    }

    /** Plays a recorded Oylik phrase (for example «Молодец!»); stays silent when there is no recording. */
    fun playPhrase(text: String) {
        val resourceId = rawId(voiceKey(text))
        if (resourceId != 0) playRaw(resourceId)
    }

    private fun rawId(name: String): Int = context.resources.getIdentifier(name, "raw", context.packageName)

    private fun playRaw(resourceId: Int) {
        tts?.stop()
        mediaPlayer?.release()
        mediaPlayer = MediaPlayer.create(context, resourceId)?.also { player ->
            player.setOnCompletionListener { it.release(); if (mediaPlayer === it) mediaPlayer = null }
            player.setVolume(volume, volume)
            player.start()
        }
    }

    fun release() {
        mediaPlayer?.release(); mediaPlayer = null
        tts?.stop(); tts?.shutdown(); tts = null
    }
}

/**
 * Name of the bundled recording (res/raw) for a phrase: «voice_» plus the first 10 hex digits
 * of SHA-1 over the phrase lower-cased, ё→е, punctuation dropped. The recordings were cut and
 * named by the same rule, so an exercise whose instruction text matches gets the real voice.
 */
internal fun voiceKey(text: String): String {
    val normalized = text.lowercase(Locale.ROOT).replace('ё', 'е')
        .replace(Regex("[^0-9a-zа-я]+"), " ").trim()
    val digest = MessageDigest.getInstance("SHA-1").digest(normalized.toByteArray(Charsets.UTF_8))
    return "voice_" + digest.joinToString("") { "%02x".format(it) }.take(10)
}

@Composable
fun rememberExerciseAudioPlayer(): ExerciseAudioPlayer {
    val context = LocalContext.current.applicationContext
    val player = remember(context) { ExerciseAudioPlayer(context) }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

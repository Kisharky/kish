package app.hermesglasses

import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import java.io.File

/** Test builds only: a music app in miniature, to see that Kish's pause and next arrive and that music makes way for a call. See tools/e2e/taps.py. */
class TestPlayerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { TestPlayer.start(applicationContext, File(filesDir, "music.ogg")) }.onFailure { Diag.log("player: failed $it") }
        finish()
    }
}

private object TestPlayer {
    private var player: MediaPlayer? = null
    private var session: MediaSession? = null
    private var waiting = false // for the focus to come back

    fun start(context: Context, song: File) {
        if (player != null) return
        val music = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        val p = MediaPlayer().apply { setAudioAttributes(music); setDataSource(song.path); isLooping = true; prepare() }
        player = p
        val audio = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(music).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener { change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> if (waiting) { waiting = false; play("back") }
                AudioManager.AUDIOFOCUS_LOSS -> { waiting = false; pause("stopped for good") }
                else -> if (p.isPlaying) { waiting = true; pause("made way") }
            }
        }.build()
        session = MediaSession(context, "test player").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { audio.requestAudioFocus(focus); play("play") }
                override fun onPause() { waiting = false; pause("pause") }
                override fun onSkipToNext() = Diag.log("player: next")
                override fun onSkipToPrevious() = Diag.log("player: previous")
            })
            isActive = true
        }
        audio.requestAudioFocus(focus)
        play("started")
    }

    private fun play(why: String) { player?.start(); state(PlaybackState.STATE_PLAYING); Diag.log("player: $why") }
    private fun pause(why: String) { player?.pause(); state(PlaybackState.STATE_PAUSED); Diag.log("player: $why") }
    private fun state(now: Int) = session?.setPlaybackState(PlaybackState.Builder().setState(now, 0, 1f)
        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS).build())
}

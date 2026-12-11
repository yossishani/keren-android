package com.kerenarbel.app.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.kerenarbel.app.App
import com.kerenarbel.app.library.Item
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerState(
    val item: Item? = null,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
)

/**
 * The UI's side of the player: connects to PlaybackService, exposes its state, and keeps "continue listening":
 * where each item stopped is saved to the library every few seconds and on pause, and playing an item again
 * starts there. A downloaded item plays from its file.
 */
class PlayerHub(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lib get() = App.of(ctx).library
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private val queue = mutableMapOf<String, Item>()     // mediaId → what it is
    private var ticker: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private fun withController(f: (MediaController) -> Unit) {
        controller?.let { return f(it) }
        pending += f
        if (pending.size > 1) return
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = future.get()
            controller = c
            c.addListener(listener)
            pending.toList().also { pending.clear() }.forEach { it(c) }
            publish()
        }, ContextCompat.getMainExecutor(ctx))
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                if (player.isPlaying) startTicker() else saveNow()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                // the previous one played to its end
                previousId?.let { id -> queue[id]?.let { lib.saveProgress(it, 0, 0, finished = true) } }
            }
            current()?.let { lib.markPlayed(it) }
            previousId = mediaItem?.mediaId
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) current()?.let { lib.saveProgress(it, 0, 0, finished = true) }
        }
    }
    private var previousId: String? = null

    private fun current(): Item? = controller?.currentMediaItem?.mediaId?.let { queue[it] ?: lib.state.value.items[it] }

    private fun publish() {
        val c = controller ?: return
        _state.value = PlayerState(
            item = current(),
            playing = c.isPlaying,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: ((current()?.durationSec ?: 0) * 1000L),
            speed = c.playbackParameters.speed,
            hasNext = c.hasNextMediaItem(),
            hasPrevious = c.hasPreviousMediaItem(),
        )
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            var n = 0
            while (isActive) {
                publish()
                if (++n % 10 == 0) saveNow()             // every ~5 s
                delay(500)
            }
        }
    }

    private fun saveNow() {
        ticker?.takeIf { controller?.isPlaying != true }?.cancel()
        val c = controller ?: return
        val item = current() ?: return
        if (c.duration > 0) lib.saveProgress(item, c.currentPosition, c.duration)
    }

    private fun mediaItem(item: Item): MediaItem {
        val uri = lib.localFile(item.id)?.let { Uri.fromFile(it) } ?: Uri.parse(item.audioUrl)
        return MediaItem.Builder()
            .setMediaId(item.id)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.subtitle ?: "קרן ארבל")
                    .setArtworkUri(item.imageUrl?.let(Uri::parse))
                    .build(),
            )
            .build()
    }

    /** Play a list from one of its items (a playlist, a show's episodes); a single item is a list of one. */
    fun play(items: List<Item>, start: Int = 0) {
        val playable = items.filter { it.playable }
        if (playable.isEmpty()) return
        val first = items.getOrNull(start)?.let { s -> playable.indexOfFirst { it.id == s.id } }?.takeIf { it >= 0 } ?: 0
        playable.forEach { queue[it.id] = it }
        val resumeAt = lib.progress(playable[first].id)?.takeIf { !it.finished }?.positionMs ?: 0L
        withController { c ->
            c.setMediaItems(playable.map(::mediaItem), first, resumeAt)
            c.prepare()
            c.play()
        }
    }

    fun play(item: Item) = play(listOf(item), 0)

    fun toggle() = withController { if (it.isPlaying) it.pause() else it.play() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms); publish() }
    fun back() = withController { it.seekBack() }
    fun forward() = withController { it.seekForward() }
    fun next() = withController { it.seekToNextMediaItem() }
    fun previous() = withController { it.seekToPreviousMediaItem() }
    fun setSpeed(s: Float) = withController { it.playbackParameters = PlaybackParameters(s) }
    fun stop() = withController { saveNow(); it.stop(); it.clearMediaItems(); publish() }

    /** Called when the app comes to the front: reconnect to a session that kept playing. */
    fun attach() = withController { publish(); if (it.isPlaying) startTicker() }
}

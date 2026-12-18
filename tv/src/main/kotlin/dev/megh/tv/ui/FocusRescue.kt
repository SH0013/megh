package dev.megh.tv.ui

import android.os.SystemClock
import android.view.KeyEvent

/**
 * Keeps the remote working whatever the screen does. Two parts, both driven
 * from [MainActivity.dispatchKeyEvent]:
 *
 * - A safety net: a press that nothing handled, while nothing has focus,
 *   puts focus back on the page on top (or the tab). Three bugs left the
 *   remote dead this way (a Wrong match, a reordered row, ◀ on an actor's
 *   page); this makes the whole kind impossible. A press at the end of a row
 *   is still ignored, as something has focus then.
 * - Coyote time: for the moment a new page eases in, focus is still on the
 *   card underneath, so a quick press moved around the hidden page (or a
 *   second Select opened another card). Direction presses then are kept and
 *   played once the page has focus; Select is swallowed.
 */
class FocusRescue {
    /** Something in the UI has focus; kept by MeghApp. */
    @Volatile var hasFocus = false

    /** Puts focus on the top page or the tab; set by MeghApp while it shows. */
    var place: (() -> Unit)? = null

    /** Sends a key press through as if from the remote; set by MainActivity. */
    var replay: ((Int) -> Unit)? = null

    private var arrivingUntil = 0L
    private var kept: Int? = null
    private var keptAt = 0L

    /** A page is opening: keep presses until it has focus, or [ARRIVING_MS] at most. */
    fun arriving() {
        arrivingUntil = SystemClock.uptimeMillis() + ARRIVING_MS
        kept = null
    }

    /** The page that was opening has focus: play the press made meanwhile. */
    fun arrived() {
        if (arrivingUntil == 0L) return
        arrivingUntil = 0L
        val key = kept ?: return
        kept = null
        if (SystemClock.uptimeMillis() - keptAt <= REPLAY_WITHIN_MS) replay?.invoke(key)
    }

    /** Before normal handling: true when the press was taken here. */
    fun before(event: KeyEvent): Boolean {
        if (arrivingUntil == 0L) return false
        if (SystemClock.uptimeMillis() > arrivingUntil) {
            arrivingUntil = 0L
            kept = null
            return false
        }
        return when (event.keyCode) {
            in DIRECTIONS -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    kept = event.keyCode
                    keptAt = SystemClock.uptimeMillis()
                }
                true
            }
            in SELECTS -> true
            else -> false
        }
    }

    /** After normal handling: a press nothing took, with nothing focused, brings focus back. */
    fun after(event: KeyEvent, handled: Boolean): Boolean {
        if (handled || hasFocus || event.action != KeyEvent.ACTION_DOWN) return false
        if (event.keyCode !in DIRECTIONS && event.keyCode !in SELECTS) return false
        val put = place ?: return false
        put()
        return true
    }

    companion object {
        private const val ARRIVING_MS = 700L
        private const val REPLAY_WITHIN_MS = 500L
        private val DIRECTIONS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
        private val SELECTS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
    }
}

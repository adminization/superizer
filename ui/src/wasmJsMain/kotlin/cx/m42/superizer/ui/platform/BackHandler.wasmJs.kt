@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package cx.m42.superizer.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

/**
 * The browser's back button, as Android's: while anything claims "back", one history entry of our
 * own stands on top of the page's, and leaving it (the button, a swipe, Alt+←) is answered by the
 * innermost claim instead of leaving the page. With no claim there is no entry, so back leaves the
 * page as it always did — the reader is never trapped.
 *
 * One entry, not one per screen: the host has one notion of back, and the entry is put back after
 * each step for as long as something still claims it. The URL is not changed.
 */
@Composable
internal actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val claim = remember { BrowserBack.Claim(enabled, onBack) }
    SideEffect {
        claim.enabled = enabled
        claim.onBack = onBack
        BrowserBack.sync()
    }
    DisposableEffect(claim) {
        BrowserBack.add(claim)
        onDispose { BrowserBack.remove(claim) }
    }
}

internal object BrowserBack {
    class Claim(var enabled: Boolean, var onBack: () -> Unit)

    private val claims = mutableListOf<Claim>()

    /** Our entry is on top of the history. */
    private var pushed = false

    /** A `history.back()` of our own is on its way: its `popstate` is not the person's. */
    private var ownPops = 0

    private var listening = false

    fun add(claim: Claim) {
        listen()
        claims += claim
        sync()
    }

    fun remove(claim: Claim) {
        claims -= claim
        sync()
    }

    /** Puts our entry on, or takes it off, as the claims now say. */
    fun sync() {
        val wanted = claims.any { it.enabled }
        if (wanted && !pushed) {
            runCatching { pushEntry() }.onSuccess { pushed = true }
        } else if (!wanted && pushed) {
            pushed = false
            ownPops++
            runCatching { historyBack() }.onFailure { ownPops-- }
        }
    }

    private fun onPop() {
        if (ownPops > 0) {
            ownPops--
            return
        }
        if (!pushed) return
        // The person left our entry: that was the back.
        pushed = false
        claims.lastOrNull { it.enabled }?.onBack?.invoke()
        // Still something to go back to inside: the entry goes back on. The claims settle after the
        // next composition, and `sync` from there takes it off again if nothing claims any more.
        sync()
    }

    private fun listen() {
        if (listening) return
        listening = true
        runCatching { addPopListener { onPop() } }
    }
}

private fun pushEntry(): Unit = js("history.pushState({ superizer: true }, '', location.href)")

private fun historyBack(): Unit = js("history.back()")

private fun addPopListener(handler: () -> Unit): Unit = js("window.addEventListener('popstate', function() { handler(); })")

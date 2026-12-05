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
    private var popping = false

    private var scheduled = false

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

    /**
     * Puts our entry on, or takes it off, as the claims say — a moment later: between two screens there is an
     * instant with no claim at all, and acting on it would walk the history out of the page.
     */
    fun sync() {
        if (scheduled) return
        scheduled = true
        later {
            scheduled = false
            apply()
        }
    }

    private fun apply() {
        // `history.back()` is on its way: an entry pushed now would be what it pops, or worse. Its popstate applies.
        if (popping) return
        val wanted = claims.any { it.enabled }
        if (wanted && !pushed) {
            runCatching { pushEntry() }.onSuccess { pushed = true }
        } else if (!wanted && pushed) {
            pushed = false
            popping = true
            runCatching { historyBack() }.onFailure { popping = false }
        }
    }

    private fun onPop() {
        if (popping) {
            popping = false
            sync()
            return
        }
        if (!pushed) return
        // The person left our entry: that was the back.
        pushed = false
        claims.lastOrNull { it.enabled }?.onBack?.invoke()
        // Still something to go back to inside: the entry goes back on, once the claims have settled.
        sync()
    }

    private fun listen() {
        if (listening) return
        listening = true
        // A reload while our entry was on top: the page starts on it, so it is already "pushed".
        pushed = runCatching { onOurEntry() }.getOrDefault(false)
        runCatching { addPopListener { onPop() } }
    }
}

private fun pushEntry(): Unit = js("history.pushState({ superizer: true }, '', location.href)")

private fun historyBack(): Unit = js("history.back()")

private fun addPopListener(handler: () -> Unit): Unit = js("window.addEventListener('popstate', function() { handler(); })")

private fun onOurEntry(): Boolean = js("!!(history.state && history.state.superizer)")

private fun later(block: () -> Unit): Unit = js("setTimeout(function() { block(); }, 60)")

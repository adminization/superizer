package cx.m42.superizer

import cx.m42.superizer.activation.Activation
import cx.m42.superizer.activation.ActivationResult
import cx.m42.superizer.app.AppId
import cx.m42.superizer.backup.BackupPort
import cx.m42.superizer.diagnostics.StorageDiagnostics
import cx.m42.superizer.event.SuperizerEvent
import cx.m42.superizer.lock.AppLockPort
import cx.m42.superizer.push.PushPort
import cx.m42.superizer.registry.AppHandler
import cx.m42.superizer.registry.AppRegistry
import cx.m42.superizer.registry.AppSession
import cx.m42.superizer.runtime.HapticsService
import cx.m42.superizer.runtime.HostInfo
import cx.m42.superizer.secrets.SecretsPort
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Everything the host's own screens need from the host, as an interface in `core`.
 *
 * It is here, and not in `host`, for one reason with consequences everywhere: the shell and the
 * host screens live in `superizer:ui`, apps depend on `ui`, and an app must never be able to reach
 * `host` (02, §19). Declaring the *ports* next to the contract and implementing them in `host`
 * keeps that edge out of the graph — the build checks it (D21), so it cannot come back by accident.
 *
 * Apps do not see this type either. They see [cx.m42.superizer.runtime.AppRuntime] and nothing else.
 */
public interface Superizer {
    public val hostInfo: HostInfo
    public val registry: AppRegistry
    public val handler: AppHandler
    public val events: SharedFlow<SuperizerEvent>

    /** Hidden apps this device has unlocked (D8). The catalog and the drawer filter on it. */
    public val unlocked: StateFlow<Set<AppId>>

    /**
     * The apps the user chose to keep on Home, in the order they were added (D48).
     *
     * Home is a *chosen* set, not "everything visible": a fresh install shows what the host named
     * in `SuperizerBuilder.home(...)`, the catalog adds to it, an activation of a hidden app adds to
     * it, and a long press on a tile takes away — the same gesture for every tile, because every
     * tile got there by a choice. Ids that are no longer registered or no longer unlocked are kept
     * in the store and skipped by the shell, so a build that drops an app and a later build that
     * brings it back do not lose the user's arrangement in between.
     */
    public val home: StateFlow<List<AppId>>

    /**
     * The public apps opened last, newest first — the "Recent" row at the top of Home. Hidden,
     * secret and protected apps never get in: the row is on screen before any lock is asked.
     */
    public val recent: StateFlow<List<AppId>> get() = NoRecent

    /**
     * The app a start opens when no link is waiting and no session comes back (`SuperizerBuilder.startApp`).
     * Null — Home, as always. With one, closing an app that nothing opened leads to it rather than to
     * Home, and "back" at its own first screen is the platform's: it leaves the host.
     */
    public val startApp: AppId? get() = null

    /**
     * The app that opened [id] through `navigation.openApp` and is waiting for it to close, or null.
     * Kept across a restart: an app restored after a process death still goes back to its opener.
     */
    public fun openerOf(id: AppId): AppId? = null

    /**
     * Reopens the app that opened [id], with the config and the state it had when it did — what
     * `navigation.close()` and "back" at [id]'s first screen mean. Null when [id] has no opener.
     */
    public suspend fun returnFrom(id: AppId): Result<AppSession>? = null

    /** Forgets every way back: the person went Home, or a link or a tile started somewhere new. */
    public fun forgetOpeners() {}

    /** Puts a visible app on Home. A locked hidden app or an unknown id is ignored, not revealed. */
    public suspend fun addToHome(id: AppId)

    /** Takes a tile off Home. The app stays unlocked and keeps its data; the catalog still lists it. */
    public suspend fun removeFromHome(id: AppId)

    /**
     * The host's own haptic. Here rather than only on [cx.m42.superizer.runtime.AppRuntime] because
     * the drawer settling is a host gesture and it has to feel like every other tap (D38).
     */
    public val haptics: HapticsService

    public val settings: HostSettingsPort
    public val activation: ActivationPort
    public val route: RoutePort
    public val diagnostics: DiagnosticsPort

    /** The lock over protected apps (06): the curtain, the banner and the Settings section read it. */
    public val lock: AppLockPort

    /**
     * The person touched the screen. The shell calls it on every press; a secret app or one behind
     * the lock is closed after `SuperizerBuilder.idleLimit` without one.
     */
    public fun activity() {}

    /** The vault behind every app's `runtime.secrets`, and moving them to another (contract 3, ssh-new 05 §3.2). */
    public val secrets: SecretsPort

    /** The host's backup (contract 3, ssh-new 05 §3.3). */
    public val backup: BackupPort

    /** Which apps push is for, and whether the system shows it (contract 5, Unitool push-opt-in). */
    public val push: PushPort get() = PushPort.None

    /** How secrets and keys are kept, as findings; the self-test (contract 3, ssh-new 06). */
    public val storage: StorageDiagnostics

    /** The host's own blocks in Settings, in the order it added them (ssh-new 07 §2.4). */
    public val hostSections: List<HostSection>

    /** The host's lines above the tiles on Home. */
    public val homeBanners: List<HomeBanner>

    /** The host's blocks above the promo code on Activate. */
    public val activateBanners: List<ActivateBanner> get() = emptyList()

    /** The host's own icon and title for Activate; null keeps the QR glyph and "Activate". */
    public val activateEntry: ActivateEntry? get() = null

    /**
     * Host screens nothing lists, by [HostScreen.id]: a promo code that resolves to
     * [cx.m42.superizer.activation.ActivationResult.OpenHostScreen] opens one (Unitool idea/09).
     */
    public val codeScreens: Map<String, HostScreen> get() = emptyMap()

    /**
     * What the host is pointed at and the switcher at the top of the drawer (RestoApp D6). A host
     * that never set any has [ContextPort.Single]: one context, the whole app, and no switcher.
     */
    public val contexts: ContextPort get() = ContextPort.Single

    /**
     * What an app asked the host to do about navigation (04). The shell collects these and moves;
     * the app never touches the shell's state, which is the rule in §19 made structural.
     */
    public val commands: SharedFlow<ShellCommand>

    /**
     * Empty, and deliberately so: `host` hangs `Superizer.build { … }` off it as an extension, so a
     * host reads `Superizer.build` while `ui` still only sees the interface.
     */
    public companion object
}

/**
 * The three things `NavigationService` can ask the shell for.
 *
 * Deliberately not "navigate to this screen": an app may open another app, go to Settings, or
 * close itself, and nothing else. There is no route, no back stack and no way to reach a host
 * screen that is not on this list (§19).
 */
public sealed interface ShellCommand {
    public data class OpenApp(val id: AppId) : ShellCommand
    public data object OpenSettings : ShellCommand
    public data object Close : ShellCommand
}

/** One language the host speaks, as the Settings picker needs it. */
public data class LanguageOption(
    val tag: String,
    /** How the language names itself: a picker written in the language you are trying to leave is useless. */
    val nativeName: String,
)

/** The handful of decisions that belong to the host rather than to any app. */
public interface HostSettingsPort {
    public val langTag: StateFlow<String>
    public val languages: List<LanguageOption>
    public fun chooseLanguage(tag: String)
    public val haptics: StateFlow<Boolean>
    public fun setHaptics(enabled: Boolean)

    /** Light, dark, or whatever the device is set to. Defaults to [ThemeMode.System]. */
    public val theme: StateFlow<ThemeMode> get() = FollowSystem

    /** Remembered on this device; the whole tree repaints on the next frame. */
    public fun chooseTheme(mode: ThemeMode) {}

    /**
     * The accent colour in effect, by its id (`KitAccent.id` of the kit: "violet", "blue"…): the
     * person's choice, else the host's default. Null — the kit's own graphite, the look before
     * accents existed.
     */
    public val accent: StateFlow<String?> get() = NoAccent

    /** Remembered on this device, as [chooseTheme] is. Null goes back to the host's default. */
    public fun chooseAccent(id: String?) {}

    /**
     * True when the host lets the person pick an accent — Settings shows the picker only then, so a
     * host that never thought about accents keeps the Settings screen it had.
     */
    public val offersAccent: Boolean get() = false
}

private val NoAccent: StateFlow<String?> = kotlinx.coroutines.flow.MutableStateFlow(null)

/** How the host is drawn: as the device is set (the default), or always light, or always dark. */
public enum class ThemeMode { System, Light, Dark }

private val FollowSystem: StateFlow<ThemeMode> = kotlinx.coroutines.flow.MutableStateFlow(ThemeMode.System)

/** What [Superizer.recent] is for a host that keeps no record. */
private val NoRecent: StateFlow<List<AppId>> = kotlinx.coroutines.flow.MutableStateFlow(emptyList())

/**
 * The four doors into the same room (06): a QR payload, a promo code, a deep link, and applying
 * whatever they resolved to. The Activate screen and the shell's cold start both use this.
 */
public interface ActivationPort {
    public suspend fun fromQr(text: String): ActivationResult
    public suspend fun fromPromo(code: String): ActivationResult
    public suspend fun fromDeepLink(url: String): ActivationResult

    /**
     * Unlock if hidden, emit `Activated(source)`, launch. A secret app (idea/09) is never unlocked,
     * and only the very [Activation] that [fromPromo] handed back opens it — once.
     */
    public suspend fun apply(activation: Activation, source: String): Result<AppSession>

    /** Whether [scan] has a camera behind it: the Activate screen draws its scan button from this. */
    public val canScan: Boolean get() = false

    /**
     * Reads one QR code with the camera the host was built with and hands back its text — null when
     * the person closed the scanner, refused the camera, or there is none. Text, not an activation:
     * it goes through [fromQr] like anything pasted.
     */
    public suspend fun scan(): String? = null
}

/**
 * A link that arrived before anything could handle it — a notification tap into a dead process, an
 * intent, `?link=` in the browser's query (13). Consume-once, because a route is an instruction and
 * replaying it would reopen the app every time the shell recomposed.
 */
public interface RoutePort {
    public val route: StateFlow<String?>
    public fun deliver(link: String)
    public fun consume(): String?
    public fun discard()
}

/** What the Service Menu shows and does. Nothing here is reachable from a release build by gesture (D34). */
public interface DiagnosticsPort {
    /** The host's ring buffer, newest last. */
    public val log: StateFlow<List<String>>

    /** The last hundred events, newest first — the same flow the bench app renders. */
    public val recentEvents: StateFlow<List<SuperizerEvent>>

    /** D35: erase one app's namespace, its topics, its snapshot and its unlock. Confirmed, and separate from disable. */
    public suspend fun reset(id: AppId)

    /** Reveals a hidden app with no activation at all, and puts it on Home like an activation would. */
    public suspend fun unlock(id: AppId)

    /** Puts a hidden app back behind its activation, and off Home with it. Diagnostic: a user removes tiles, not unlocks. */
    public suspend fun lock(id: AppId)

    /** Feeds a raw push payload through the whole router, so the chain is testable without Firebase (13 §7). */
    public suspend fun simulatePush(payload: Map<String, String>)
}

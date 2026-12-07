package cx.m42.superizer.updates

/**
 * A self-update as the UI sees it: a state to draw and a handful of gestures. The Android
 * implementation is `AndroidAppUpdates`; [UpdatesSection] and [UpdateOverlay] draw any of them.
 *
 * Everything a person reads is a [UpdateMessage], never a ready sentence: the language can change
 * while a message is on screen, and the words belong to the UI (`UpdateStrings`).
 */
public interface AppUpdates {
    public enum class Busy { Checking, Downloading, Installing }

    public val source: GithubReleases
    public val available: AvailableUpdate?
    public val busy: Busy?
    /** 0..1 while [Busy.Downloading]. */
    public val progress: Float
    /** The last thing worth telling the person, or null. */
    public val message: UpdateMessage?
    /** The «a new build is out» dialog is open. */
    public val prompt: Boolean
    /** Epoch millis of the last finished check, 0 = never. */
    public val lastChecked: Long
    public val installedVersionCode: Int

    /** The app came to the front: the periodic check, and the return from a permission screen. */
    public fun onForeground()
    public fun check(manual: Boolean = true)
    public fun install()
    /** «Later»: this build is not offered automatically again; Settings still offers it. */
    public fun later()
    public fun cancel()
    public fun openReleases()

    /** The UI's language, remembered for what is said with no UI up (the «updated» notification). */
    public fun languageChanged(langTag: String) {}
}

public sealed interface UpdateMessage {
    public data object UpToDate : UpdateMessage
    public data class CheckFailed(val reason: String) : UpdateMessage
    public data class Failed(val reason: String) : UpdateMessage
    /** The system screen for «install unknown apps» was opened; coming back resumes the update. */
    public data object AllowInstall : UpdateMessage
    /** …and could not be opened: the person has to find it. */
    public data object AllowInstallManual : UpdateMessage
    /** The published APK is signed by another key than the installed app (a Play install, typically). */
    public data object OtherKey : UpdateMessage
    public data object Cancelled : UpdateMessage
}

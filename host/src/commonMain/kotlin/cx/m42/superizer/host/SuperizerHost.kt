package cx.m42.superizer.host

import cx.m42.superizer.ActivateBanner
import cx.m42.superizer.ActivateEntry
import cx.m42.superizer.ActivationPort
import cx.m42.superizer.ContextPort
import cx.m42.superizer.HomeBanner
import cx.m42.superizer.HostScreen
import cx.m42.superizer.HostSection
import cx.m42.superizer.backup.BackupKeyName
import cx.m42.superizer.backup.BackupPort
import cx.m42.superizer.backup.HostBackupCipher
import cx.m42.superizer.diagnostics.DiagnosticsSource
import cx.m42.superizer.diagnostics.SelfTestRunner
import cx.m42.superizer.diagnostics.StorageDiagnostics
import cx.m42.superizer.host.backup.HostBackup
import cx.m42.superizer.host.diagnostics.DiagnosticsHub
import cx.m42.superizer.host.secrets.HostSecrets
import cx.m42.superizer.secrets.SecretVault
import cx.m42.superizer.secrets.SecretsPort
import cx.m42.superizer.DiagnosticsPort
import cx.m42.superizer.HostSettingsPort
import cx.m42.superizer.LanguageOption
import cx.m42.superizer.RoutePort
import cx.m42.superizer.ShellCommand
import cx.m42.superizer.Superizer
import cx.m42.superizer.activation.ActivationResult
import cx.m42.superizer.app.AppConfig
import cx.m42.superizer.app.AppId
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.event.SuperizerEvent
import cx.m42.superizer.host.activation.ActivationService
import cx.m42.superizer.host.activation.LocalPromoCodes
import cx.m42.superizer.host.activation.PromoCodeResolver
import cx.m42.superizer.host.files.HostAppFolder
import cx.m42.superizer.host.files.platformFileIo
import cx.m42.superizer.host.lock.AppLockController
import cx.m42.superizer.host.lock.LockStore
import cx.m42.superizer.host.net.KtorFileDownloader
import cx.m42.superizer.host.reminders.HostReminders
import cx.m42.superizer.host.reminders.platformReminders
import cx.m42.superizer.host.net.KtorNetworkService
import cx.m42.superizer.host.platform.PlatformLifecycle
import cx.m42.superizer.host.platform.PlatformScreen
import cx.m42.superizer.host.platform.openExternalUrl
import cx.m42.superizer.host.platform.openSecuritySettings
import cx.m42.superizer.host.platform.platformDeviceAuthenticator
import cx.m42.superizer.backup.BackupOutcome
import cx.m42.superizer.backup.RestorePlan
import cx.m42.superizer.backup.RestoreReport
import cx.m42.superizer.host.push.DeviceApi
import cx.m42.superizer.host.push.DeviceRegistrar
import cx.m42.superizer.host.push.NetworkDeviceApi
import cx.m42.superizer.host.push.PlatformPushControl
import cx.m42.superizer.host.push.PushControl
import cx.m42.superizer.host.push.PushGate
import cx.m42.superizer.host.storage.HostKeys
import cx.m42.superizer.push.PushDeviceStatus
import cx.m42.superizer.push.PushPermission
import cx.m42.superizer.push.PushPort
import cx.m42.superizer.host.push.IncomingPush
import cx.m42.superizer.host.push.Notifier
import cx.m42.superizer.host.push.PendingRoute
import cx.m42.superizer.host.push.PushRouter
import cx.m42.superizer.host.push.RoutedPush
import cx.m42.superizer.host.push.TopicStore
import cx.m42.superizer.host.storage.HomeStore
import cx.m42.superizer.host.storage.OpenerStore
import cx.m42.superizer.host.storage.PrefsSnapshotStore
import cx.m42.superizer.host.storage.PrefsStorageService
import cx.m42.superizer.host.storage.RecentStore
import cx.m42.superizer.host.storage.UnlockStore
import cx.m42.superizer.lock.AppLockPort
import cx.m42.superizer.lock.AuthAvailability
import cx.m42.superizer.lock.AuthStrength
import cx.m42.superizer.lock.DeviceAuthenticator
import cx.m42.superizer.lock.SecretHold
import cx.m42.superizer.lock.UserPresence
import cx.m42.superizer.registry.AppHandler
import cx.m42.superizer.registry.AppRegistry
import cx.m42.superizer.registry.AppSession
import cx.m42.superizer.registry.listed
import cx.m42.superizer.runtime.AppFolder
import cx.m42.superizer.runtime.AppResult
import cx.m42.superizer.runtime.AuthService
import cx.m42.superizer.runtime.Clock
import cx.m42.superizer.runtime.FileDownloader
import cx.m42.superizer.runtime.HapticsService
import cx.m42.superizer.runtime.HostInfo
import cx.m42.superizer.runtime.Logger
import cx.m42.superizer.runtime.NavigationError
import cx.m42.superizer.runtime.NavigationService
import cx.m42.superizer.runtime.NetworkService
import cx.m42.superizer.runtime.QrScanner
import cx.m42.superizer.runtime.Reminders
import cx.m42.superizer.runtime.ServiceKey
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Assembles a host.
 *
 * Registration is explicit and by hand (D1) — no classpath scanning, no `ServiceLoader`, which does
 * not exist on wasm and which R8 would need told about. This block is Adminizer's `fixture/index.ts`
 * in Kotlin, and reading it tells you exactly what is in a build.
 *
 * ```kotlin
 * val superizer = Superizer.build {
 *     host(HostInfo("Unitool", BuildInfo.VERSION, BuildInfo.label, currentPlatform(), SuperizerContract.VERSION))
 *     register(CalculatorApp())
 *     register(CurrencyConverterApp())
 *     promoCodes(mapOf("SCI" to Activation(AppId("calculator"), scientific)))
 *     serviceCode("SERVICE")
 * }
 * ```
 */
public class SuperizerBuilder internal constructor() {
    internal var hostInfo: HostInfo? = null
    internal val apps: MutableList<SuperizerApp<*>> = mutableListOf()
    internal val services: MutableMap<ServiceKey<*>, Any> = mutableMapOf()
    internal var promo: PromoCodeResolver = PromoCodeResolver {
        ActivationResult.Rejected(ActivationResult.Reason.UnknownCode)
    }
    internal var serviceCode: String? = null
    internal var scheme: String = "superizer"
    internal var languages: List<LanguageOption> = listOf(
        LanguageOption("ru", "Русский"),
        LanguageOption("en", "English"),
    )
    internal var fallbackLanguage: String = "en"
    internal var clock: Clock = SystemClock
    internal var httpClient: HttpClient? = null
    internal var network: NetworkService? = null
    internal var auth: AuthService = AnonymousAuth()
    internal var notifier: Notifier? = null
    internal var lifecycle: StateFlow<cx.m42.superizer.runtime.HostLifecycle>? = null
    internal var home: List<AppId> = emptyList()
    internal var authenticator: DeviceAuthenticator? = null
    internal var lockStrength: AuthStrength = AuthStrength.Any
    internal val boundServices: MutableMap<ServiceKey<*>, (AppId) -> Any> = mutableMapOf()
    internal var secretVault: SecretVault? = null
    internal var backupCipher: HostBackupCipher? = null
    internal var backupKeys: suspend () -> List<BackupKeyName> = { emptyList() }
    internal val diagnosticsSources: MutableList<DiagnosticsSource> = mutableListOf()
    internal var selfTest: SelfTestRunner? = null
    internal val hostSections: MutableList<HostSection> = mutableListOf()
    internal val homeBanners: MutableList<HomeBanner> = mutableListOf()
    internal val activateBanners: MutableList<ActivateBanner> = mutableListOf()
    internal var activateEntry: ActivateEntry? = null
    internal var contexts: ContextPort = ContextPort.Single
    internal val codeScreens: LinkedHashMap<String, HostScreen> = LinkedHashMap()
    internal var scanner: (suspend () -> String?)? = null
    internal var folderRoot: String? = null
    internal var foldersOff: Boolean = false
    internal var idleLimitMs: Long = DEFAULT_IDLE_LIMIT_MS
    internal var defaultAccent: String? = null
    internal var accentPicker: Boolean = false
    internal var reopenLastApp: Boolean = false
    internal var startApp: AppId? = null
    internal var pushServer: String? = null
    internal var deviceApi: DeviceApi? = null
    internal var pushControl: PushControl = PlatformPushControl

    public fun host(info: HostInfo) {
        hostInfo = info
    }

    /** Registration order is the order the catalog and the Service Menu list apps in. */
    public fun register(app: SuperizerApp<*>) {
        apps += app
    }

    /**
     * What a fresh install has on Home (D48). Only the first run reads this: from then on Home is
     * the user's, and a build that changes the list changes nothing for anyone who already has one.
     * Registered apps that are not hidden, or the tile is skipped until an activation unlocks it.
     */
    public fun home(ids: List<AppId>) {
        home = ids
    }

    /** The same, by id string — `home("calculator")` — because a value class cannot be a vararg. */
    public fun home(vararg ids: String) {
        home = ids.map(::AppId)
    }

    /** How a host adds an optional service (D19). None in the MVP — the mechanism is the point. */
    public fun <T : Any> service(key: ServiceKey<T>, implementation: T) {
        services[key] = implementation
    }

    /**
     * A service bound to its caller (D146): each app gets what [factory] made for its id, once. The
     * SSH keyring is registered this way, so its sheet can name the app asking and grants stay per app.
     */
    public fun <T : Any> service(key: ServiceKey<T>, factory: (caller: AppId) -> T) {
        boundServices[key] = factory
    }

    /**
     * The vault that seals every app's `runtime.secrets` (05 §3.2). The platform's own — the Keystore,
     * the Secure Enclave — or the person's SSH key where there is no chip; none at all leaves secrets
     * stored as plain text until one arrives through `Superizer.secrets.reseal`, and the diagnostics say so.
     */
    public fun secretVault(vault: SecretVault?) {
        secretVault = vault
    }

    /** Encrypts backups to the person's keys and opens them with the keyring (05 §3.1). None: no backup. */
    public fun backupCipher(cipher: HostBackupCipher) {
        backupCipher = cipher
    }

    /** The names of the person's keys, for the backup's hint of what to import again (D170). */
    public fun backupKeys(provider: suspend () -> List<BackupKeyName>) {
        backupKeys = provider
    }

    /** Findings only the host's implementation can know: which chip, which key (06 §2). */
    public fun diagnosticsSource(source: DiagnosticsSource) {
        diagnosticsSources += source
    }

    /** The self-test (06 §3). Run once per install and per new version, and from Settings. */
    public fun selfTest(runner: SelfTestRunner) {
        selfTest = runner
    }

    /** A block of the host's own in Settings (07 §2.4). */
    public fun hostSection(section: HostSection) {
        hostSections += section
    }

    /**
     * A screen of the host's that nothing lists — not Settings, not the menu — and that a promo code
     * resolving to `ActivationResult.OpenHostScreen(screen.id)` opens (Unitool idea/09).
     */
    public fun hostScreen(screen: HostScreen) {
        require(screen.id !in codeScreens) { "duplicate host screen id: ${screen.id}" }
        codeScreens[screen.id] = screen
    }

    /** A line of the host's own above the tiles on Home. */
    public fun homeBanner(banner: HomeBanner) {
        homeBanners += banner
    }

    /** A block of the host's own above the promo code on Activate. */
    public fun activateBanner(banner: ActivateBanner) {
        activateBanners += banner
    }

    /** The host's own icon and title for Activate, in the drawer and on the bar. */
    public fun activateEntry(entry: ActivateEntry) {
        activateEntry = entry
    }

    /**
     * What the host is pointed at — servers, accounts — and so the switcher at the top of the
     * drawer. Without it the whole app is one context and the drawer has no switcher.
     */
    public fun contexts(port: ContextPort) {
        contexts = port
    }

    public fun promoCodes(resolver: PromoCodeResolver) {
        promo = resolver
    }

    public fun promoCodes(table: Map<String, ActivationResult>) {
        promo = LocalPromoCodes(table)
    }

    /**
     * The camera behind the Activate screen's scan button: reads one QR code and hands back its
     * text, or null. None — the default, and what desktop and the web have — draws no button.
     */
    public fun qrScanner(scan: suspend () -> String?) {
        scanner = scan
    }

    /**
     * Where the apps' folders go (`AppFolder`, 0.8.2): `<root>/<app id>`. Unset, the platform decides —
     * `<documents>/<host name>` on desktop, the host's Documents on iOS, its external files dir on Android, none on
     * the web. A test points it at a temp dir; null offers no folder at all.
     */
    public fun appFolders(root: String?) {
        folderRoot = root
        foldersOff = root == null
    }

    /**
     * Was how long a secret app (idea/09) could sit in the background and still be there on return.
     * Now any return to an open secret app is through the lock, and with no lock on the device the
     * app is closed as the host leaves (Unitool secret-return, D620–D623): there is nothing to set.
     */
    @Deprecated("Any return to a secret app is through the lock now (secret-return D623); this does nothing.")
    public fun secretBackgroundLimit(millis: Long) {
        require(millis >= 0) { "secretBackgroundLimit must not be negative" }
    }

    /**
     * How long a secret app, or one behind the device's lock, may stay open with nobody touching
     * the screen. Then it is closed, the lock with it, and the next look asks again. Zero: never.
     */
    public fun idleLimit(millis: Long) {
        require(millis >= 0) { "idleLimit must not be negative" }
        idleLimitMs = millis
    }

    /** The one door into the Service Menu in a release build (D34). Null leaves it debug-only. */
    public fun serviceCode(code: String?) {
        serviceCode = code
    }

    /** The URL scheme this host answers to — `unitool` for Unitool. */
    public fun scheme(value: String) {
        scheme = value
    }

    public fun languages(vararg options: LanguageOption, fallback: String = "en") {
        languages = options.toList()
        fallbackLanguage = fallback
    }

    /**
     * The accent this host starts with — `KitAccent.id` of the kit: "violet" — and whether Settings
     * lets the person pick another. Without this call: the kit's graphite and no picker, as before.
     */
    public fun accent(default: String?, picker: Boolean = true) {
        defaultAccent = default
        accentPicker = picker
    }

    /**
     * The app open at the last stop comes back on start however long ago that was — a till left open
     * in the evening is the till in the morning — though its state only within a day. Without this
     * call a day-old session is dropped and Home opens, as before.
     */
    public fun reopenLastApp() {
        reopenLastApp = true
    }

    /**
     * The app a start opens when no link is waiting and no session comes back — a host that is one
     * app with helpers around it. Closing an app nothing opened then leads back to it rather than to
     * Home, and "back" at its own first screen leaves the host. A hidden app is not opened by this.
     */
    public fun startApp(id: String) {
        startApp = AppId(id)
    }

    public fun clock(value: Clock) {
        clock = value
    }

    /** Substituted whole in a test, so no test ever reaches the network. */
    public fun network(value: NetworkService) {
        network = value
    }

    public fun httpClient(value: HttpClient) {
        httpClient = value
    }

    public fun auth(value: AuthService) {
        auth = value
    }

    /**
     * The Unitool server this device registers with for push (push-opt-in, D422) — the base URL,
     * `https://unitool.m42.cx`. None: the registrar only logs what it would have sent.
     */
    public fun pushServer(baseUrl: String) {
        pushServer = baseUrl
    }

    /** Draws a notification for a non-silent data message (13). None of the three targets has one. */
    public fun notifier(value: Notifier) {
        notifier = value
    }

    public fun lifecycle(value: StateFlow<cx.m42.superizer.runtime.HostLifecycle>) {
        lifecycle = value
    }

    /**
     * What the lock asks (06). The platform's own by default — the system's biometric sheet on
     * Android, none on desktop and the web — and a fake in a test.
     */
    public fun deviceAuthenticator(value: DeviceAuthenticator) {
        authenticator = value
    }

    /**
     * How strong a proof opening the lock takes, for the whole host (§5.7). [AuthStrength.Any] until
     * the vault's key is bound to authentication (06 §8.5, D142).
     */
    public fun lockStrength(value: AuthStrength) {
        lockStrength = value
    }
}

/**
 * Builds the host and enables every app in it.
 *
 * @param scope the host's own scope; everything an app starts is a child of it, so shutting the
 *   host down takes all of it with it. A test passes its own, which is also how the handler avoids
 *   reaching for a main dispatcher that a unit test does not have.
 */
public fun Superizer.Companion.build(
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    block: SuperizerBuilder.() -> Unit,
): Superizer = SuperizerHost(SuperizerBuilder().apply(block), scope)

/**
 * The host itself: registry, handler, activation, push routing, settings and the log — wired once.
 *
 * Everything an app can reach is behind `AppRuntime`; everything the *shell* can reach is behind
 * the ports in `core`. Nothing in this class is visible to either, which is what keeps every app
 * module from ever depending on this one (02).
 */
internal class SuperizerHost(
    builder: SuperizerBuilder,
    private val scope: CoroutineScope,
) : Superizer {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val declared: HostInfo = requireNotNull(builder.hostInfo) {
        "Superizer.build { host(HostInfo(…)) } is required"
    }

    private val logBuffer = LogBuffer()
    private val hostLogger: Logger = ConsoleLogger("host", logBuffer, verbose = declared.debug)

    private val authenticator: DeviceAuthenticator =
        builder.authenticator ?: platformDeviceAuthenticator(declared.debug, hostLogger)

    /** The host's HTTP client; none when the builder substituted the whole network, as a test does. */
    private val client: HttpClient? = if (builder.network == null) {
        builder.httpClient ?: KtorNetworkService.defaultClient()
    } else {
        null
    }

    /**
     * Confirmation for apps (D133), offered wherever the platform can ask at all. A device with no
     * screen lock *can*, once somebody sets one, so it gets the service too; desktop and the web
     * cannot and get none, and an app there does what it did before (§5.5).
     */
    private val services: Map<ServiceKey<*>, Any> = builder.services.let { declaredServices ->
        val offersPresence = UserPresence.Key !in declaredServices &&
            authenticator.availability(builder.lockStrength) != AuthAvailability.Unsupported
        if (!offersPresence) return@let declaredServices
        declaredServices + (UserPresence.Key to object : UserPresence {
            override suspend fun confirm(reason: String): Boolean = lockController.presence.confirm(reason)
        })
    } + hostServices(builder)

    /**
     * What the host has anyway and offers apps too (0.8.2), unless the builder declared its own: the camera behind
     * Activate as [QrScanner], and files over [client] as [FileDownloader].
     */
    private fun hostServices(builder: SuperizerBuilder): Map<ServiceKey<*>, Any> = buildMap {
        val scan = builder.scanner
        if (scan != null && QrScanner.Key !in builder.services) put(QrScanner.Key, QrScanner { scan() })
        val http = client
        if (http != null && FileDownloader.Key !in builder.services) put(FileDownloader.Key, KtorFileDownloader(http))
    }

    /**
     * The caller-bound services: the host's own [SecretHold] (contract 6) next to whatever the
     * builder declared. Offered everywhere — on a device with nothing to ask with, a held secret is
     * closed rather than curtained, and the app needs to know nothing about which.
     */
    private val boundServices: Map<ServiceKey<*>, (AppId) -> Any> =
        mapOf<ServiceKey<*>, (AppId) -> Any>(SecretHold.Key to { id: AppId -> lockController.holdFor(id) }) +
            folders(builder) + reminders(builder) + builder.boundServices

    /** Each app's own [Reminders] (0.9.0), where the platform shows notifications by itself. */
    private fun reminders(builder: SuperizerBuilder): Map<ServiceKey<*>, (AppId) -> Any> {
        val platform = platformReminders() ?: return emptyMap()
        if (Reminders.Key in builder.services) return emptyMap()
        val scheme = builder.scheme
        return mapOf(Reminders.Key to { id: AppId -> HostReminders(id, platform, scheme) })
    }

    /** Each app's own [AppFolder] (0.8.2), where the platform has files and the builder did not turn them off. */
    private fun folders(builder: SuperizerBuilder): Map<ServiceKey<*>, (AppId) -> Any> {
        val io = platformFileIo() ?: return emptyMap()
        if (builder.foldersOff || AppFolder.Key in builder.services) return emptyMap()
        val root = builder.folderRoot
        val name = declared.name
        return mapOf(AppFolder.Key to { id: AppId -> HostAppFolder(id, name, root, io) })
    }

    override val hostInfo: HostInfo = declared.copy(services = services.keys + boundServices.keys)

    private val _events = MutableSharedFlow<SuperizerEvent>(replay = 0, extraBufferCapacity = 64)
    override val events: SharedFlow<SuperizerEvent> = _events.asSharedFlow()

    override val registry: AppRegistry = AppRegistry(hostInfo, _events)

    private val unlockStore = UnlockStore(_events, json)
    override val unlocked: StateFlow<Set<AppId>> = unlockStore.unlocked

    private val homeStore = HomeStore(builder.home, _events, json)
    override val home: StateFlow<List<AppId>> = homeStore.home

    override val startApp: AppId? = builder.startApp?.takeIf { id -> builder.apps.any { it.manifest.id == id && !it.manifest.metadata.hidden } }

    private val openerStore = OpenerStore(json = json)

    override fun openerOf(id: AppId): AppId? = openerStore.peek(id)?.appId

    override suspend fun returnFrom(id: AppId): Result<HostSession>? {
        val opener = openerStore.take(id) ?: return null
        return handler.launch(opener.appId, opener.config, opener.state)
    }

    override fun forgetOpeners() {
        openerStore.clear()
    }

    private val recentStore = RecentStore(json = json)
    override val recent: StateFlow<List<AppId>> = recentStore.recent

    /**
     * Whether an opened app may go in the "Recent" row: only an app anyone may see in the catalog
     * and nobody has put behind the lock. The row is on Home, before any lock is asked.
     */
    private fun public(id: AppId): Boolean {
        val app = registry.get(id) ?: return false
        return !app.metadata.hidden && !registry.isSecret(id) && !app.manifest.protection.sensitive &&
            id !in lock.state.value.guarded
    }

    override suspend fun addToHome(id: AppId) {
        val app = registry.get(id)
        if (app == null) {
            hostLogger.warn("addToHome(${id.value}) ignored: not registered")
            return
        }
        if (!app.listed(unlockStore.unlocked.value)) {
            // Home is not a way around D8: a tile for a locked app would be the reveal itself, and a
            // secret app never gets one at all (idea/09).
            hostLogger.warn("addToHome(${shownId(id)}) ignored: locked")
            return
        }
        homeStore.add(id)
        // Added by the person's own hand: that is starting to use it (push-opt-in, D419).
        pushGate.startUsing(listOf(id))
    }

    override suspend fun removeFromHome(id: AppId) {
        homeStore.remove(id)
        pushGate.stopUsing(id)
    }

    /** An id as the host's log may print it: a release build's log is the Service Menu's, and names no secret app. */
    private fun shownId(id: AppId): String = if (!declared.debug && registry.isSecret(id)) "…" else id.value

    /** D8 and D48 in one place: whatever reveals a hidden app also puts it on Home. */
    private fun reveal(id: AppId) {
        if (registry.isSecret(id)) {
            // Not even the Service Menu: a secret app is opened by its code, one visit at a time.
            hostLogger.warn("unlock(${shownId(id)}) ignored: a secret app is never unlocked")
            return
        }
        unlockStore.unlock(id)
        homeStore.add(id)
    }

    /** The inverse, and the only path that takes a tile away without the user's own long press. */
    private suspend fun conceal(id: AppId) {
        homeStore.remove(id)
        pushGate.stopUsing(id)
        unlockStore.lock(id)
        // A locked app must not stay on screen or come back through its snapshot.
        if (handler.current.value?.app?.id == id) handler.close(force = true)
        handler.forgetSnapshot(id)
    }

    private val localeService = AppLocaleService(builder.languages, builder.fallbackLanguage).apply {
        accentPicker = builder.accentPicker
        defaultAccent = builder.defaultAccent
    }
    override val settings: HostSettingsPort = localeService
    override val haptics: HapticsService = PlatformHaptics(localeService.haptics)

    private val network: NetworkService = builder.network ?: KtorNetworkService(client!!)

    private val topics = TopicStore(json)
    private val pushes = mutableMapOf<AppId, RoutedPush>()
    private val pushControl: PushControl = builder.pushControl
    private val pushGate: PushGate by lazy { PushGate(registry, topics, pushControl, hostLogger, json) }
    private val pushEnabled = MutableStateFlow(false)

    private val _commands = MutableSharedFlow<ShellCommand>(replay = 0, extraBufferCapacity = 8)
    override val commands: SharedFlow<ShellCommand> = _commands.asSharedFlow()

    private val pendingRoute = PendingRoute(_events) { id ->
        registry.get(id)?.manifest?.protection?.sensitive == true
    }
    override val route: RoutePort = pendingRoute

    private val snapshots = PrefsSnapshotStore(json)

    private val hostSecrets = HostSecrets(builder.secretVault)
    override val secrets: SecretsPort = hostSecrets

    private val appsView = RegistryView(registry, { handler }, unlockStore.unlocked)

    /** The events an app may hear: none about a secret app but its own (idea/09). */
    private fun eventsFor(appId: AppId): SharedFlow<SuperizerEvent> =
        FilteredSharedFlow(events) { it.appId == appId || !registry.isSecret(it.appId) }

    private val runtimeFactory = DefaultHostRuntimeFactory(
        hostInfo = hostInfo,
        network = network,
        logBuffer = logBuffer,
        locale = localeService,
        haptics = haptics,
        auth = builder.auth,
        apps = appsView,
        events = events,
        eventsFor = ::eventsFor,
        quiet = { appId -> !declared.debug && registry.isSecret(appId) },
        services = ServiceRegistry(services, boundServices),
        clock = builder.clock,
        pushFor = { appId, logger ->
            pushes.getOrPut(appId) {
                RoutedPush(
                    appId = appId,
                    declared = registry.get(appId)?.manifest?.pushTopics.orEmpty(),
                    topics = topics,
                    logger = logger,
                    use = registry.pushUse(appId),
                    control = pushControl,
                    live = pushGate::isUsed,
                    enabled = pushEnabled.asStateFlow(),
                    ask = {
                        pushGate.enable()
                        pushGate.permission.value == PushPermission.Granted
                    },
                )
            }
        },
        navigationFor = { appId -> ShellNavigation(appId) },
        lifecycle = builder.lifecycle ?: PlatformLifecycle.state,
        secretsFor = { appId -> hostSecrets.forApp(appId) },
        diagnosticsFor = { appId -> diagnosticsHub.forApp(appId) },
    )

    override val handler: AppHandler = AppHandler(
        registry = registry,
        runtimeFactory = runtimeFactory,
        events = _events,
        hostLifecycle = builder.lifecycle ?: PlatformLifecycle.state,
        snapshots = snapshots,
        clock = builder.clock,
        scope = scope,
        unlocked = { unlockStore.unlocked.value },
    ).apply { reopenAfterExpiry = builder.reopenLastApp }

    override val activation: ActivationPort = ActivationService(
        registry = registry,
        promo = builder.promo,
        unlocks = unlockStore,
        handler = handler,
        events = _events,
        scheme = builder.scheme,
        serviceCode = builder.serviceCode,
        json = json,
        onUnlock = ::reveal,
        scanner = builder.scanner,
        screens = builder.codeScreens.keys.toSet(),
    )

    private val lockController = AppLockController(
        apps = registry.apps,
        authenticator = authenticator,
        store = LockStore(json),
        clock = builder.clock,
        lifecycle = builder.lifecycle ?: PlatformLifecycle.state,
        screenOff = PlatformScreen.off,
        screenOn = PlatformScreen::interactive,
        strength = builder.lockStrength,
        deviceSettings = ::openSecuritySettings,
        logger = hostLogger,
    )
    override val lock: AppLockPort = lockController

    /** Bumped by every touch the shell reports; only its changing matters. Above `init`, which reads it. */
    private val touches = MutableStateFlow(0L)

    private val hostBackup = HostBackup(
        host = hostInfo,
        clock = builder.clock,
        registry = registry,
        secrets = hostSecrets,
        cipher = builder.backupCipher,
        keyNames = builder.backupKeys,
        confirm = { reason -> lockController.presence.confirm(reason) },
        replaced = { id ->
            // Data changed under a live screen: close it, and let its snapshot go with the old data.
            if (handler.current.value?.app?.id == id) handler.close(force = true)
            handler.forgetSnapshot(id)
        },
    )
    /**
     * A restore brings push apps back in use at once (push-opt-in, D419): those whose data came back,
     * and those on the restored Home — read from the bundle, since the store reads it only at start.
     */
    override val backup: BackupPort = object : BackupPort by hostBackup {
        override suspend fun restore(
            plan: RestorePlan,
            apps: Set<String>,
            settings: Boolean,
            reason: String,
        ): BackupOutcome<RestoreReport> = hostBackup.restore(plan, apps, settings, reason).also { outcome ->
            if (outcome !is BackupOutcome.Ok) return@also
            val home = if (settings) restoredHome(plan.bundle.settings[HostKeys.HOME]) else emptyList()
            pushGate.startUsing(outcome.value.restored.mapNotNull(AppId::parseOrNull) + home)
        }
    }

    private fun restoredHome(raw: String?): List<AppId> = raw?.let {
        runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull()
    }.orEmpty().mapNotNull(AppId::parseOrNull)

    private val diagnosticsHub: DiagnosticsHub = DiagnosticsHub(
        host = hostInfo,
        clock = builder.clock,
        secrets = hostSecrets,
        lastBackupAt = hostBackup.lastBackupAt,
        sources = builder.diagnosticsSources.toList(),
        runner = builder.selfTest,
        scope = scope,
        logger = hostLogger,
        unlisted = registry::isSecret,
    )
    override val storage: StorageDiagnostics = diagnosticsHub

    override val hostSections: List<HostSection> = builder.hostSections.toList()
    override val homeBanners: List<HomeBanner> = builder.homeBanners.toList()
    override val activateBanners: List<ActivateBanner> = builder.activateBanners.toList()
    override val activateEntry: ActivateEntry? = builder.activateEntry
    override val contexts: ContextPort = builder.contexts
    override val codeScreens: Map<String, HostScreen> = builder.codeScreens.toMap()

    private val router = PushRouter(
        registry = registry,
        unlocked = { unlockStore.unlocked.value },
        isEnabled = { handler.isEnabled(it) },
        pushOf = { pushes[it] },
        pending = pendingRoute,
        notifier = builder.notifier,
        events = _events,
        clock = builder.clock,
        scheme = builder.scheme,
        json = json,
        used = pushGate::isUsed,
    )

    private val registrar = DeviceRegistrar(
        used = pushGate.used,
        control = pushControl,
        api = builder.deviceApi ?: builder.pushServer?.let { NetworkDeviceApi(network, it) },
        seal = hostSecrets::seal,
        open = hostSecrets::open,
        appVersion = declared.version,
        locale = { localeService.langTag.value },
        clock = builder.clock,
        logger = hostLogger,
    )

    override val push: PushPort = object : PushPort {
        override val used: StateFlow<Set<AppId>> = pushGate.used
        override val permission: StateFlow<PushPermission> = pushGate.permission
        override val device: StateFlow<PushDeviceStatus> = registrar.status
        override suspend fun enable() = pushGate.enable()
    }

    private val eventLog = MutableStateFlow<List<SuperizerEvent>>(emptyList())

    override val diagnostics: DiagnosticsPort = object : DiagnosticsPort {
        override val log: StateFlow<List<String>> = logBuffer.lines
        override val recentEvents: StateFlow<List<SuperizerEvent>> = eventLog.asStateFlow()

        /**
         * D35. Four stores, because an app that has been "reset" but still shows yesterday's
         * screen, or still receives yesterday's topic, has not been reset.
         */
        override suspend fun reset(id: AppId) {
            PrefsStorageService.erase(id)
            HostSecrets.erase(id)
            topics.clear(id)
            conceal(id)
            _events.tryEmit(SuperizerEvent.Reset(id))
        }

        override suspend fun unlock(id: AppId) {
            reveal(id)
        }

        override suspend fun lock(id: AppId) {
            conceal(id)
        }

        override suspend fun simulatePush(payload: Map<String, String>) {
            router.route(IncomingPush(payload, tapped = payload["tapped"] == "true"))
        }
    }

    init {
        builder.apps.forEach { registry.register(it) }
        forgetSecretsRevealed()
        handler.observeLifecycle()
        lockController.attach(scope)
        closeWhenIdle(builder.lifecycle ?: PlatformLifecycle.state, builder.idleLimitMs)
        watchHeldSecrets(builder.lifecycle ?: PlatformLifecycle.state)
        // After registration, so the stored set is read against the apps this build has.
        pushGate.attach(scope, builder.lifecycle ?: PlatformLifecycle.state)
        scope.launch {
            combine(pushGate.used, pushGate.permission) { used, permission ->
                used.isNotEmpty() && permission == PushPermission.Granted
            }.collect { pushEnabled.value = it }
        }
        router.attach(scope)
        registrar.attach(scope)
        // The last hundred, because the Service Menu is read after something has gone wrong and
        // the interesting part is always just before the end.
        scope.launch {
            _events.collect { event ->
                // Opened, by whatever door — a tile, the catalog, a link, a hidden app's first
                // visit: the person has started using it (push-opt-in, D419).
                when (event) {
                    is SuperizerEvent.Launched -> {
                        pushGate.startUsing(listOf(event.appId))
                        if (public(event.appId)) recentStore.touch(event.appId)
                    }
                    // Its data is gone: so is the trace that it was ever opened.
                    is SuperizerEvent.Reset -> recentStore.forget(event.appId)
                    is SuperizerEvent.Restored -> pushGate.startUsing(listOf(event.appId))
                    else -> Unit
                }
                // The Service Menu opens by a code in a release build, and that code is not the
                // secret app's (idea/09): what a secret app did stays out of its list there.
                if (!declared.debug && registry.isSecret(event.appId)) return@collect
                eventLog.value = (eventLog.value + event).takeLast(RECENT_EVENTS)
            }
        }
        scope.launch { handler.enableAll() }
        // After the apps: a self-test on first run must not hold up the first frame's apps.
        scope.launch { runCatching { diagnosticsHub.onStart() }.onFailure { hostLogger.warn("diagnostics at start failed", it) } }
    }

    /**
     * A build that turned a hidden app secret finds it unlocked and on Home from before (idea/09):
     * both go, or the tile would outlive the decision that it must not exist.
     */
    private fun forgetSecretsRevealed() {
        registry.all().filter { it.metadata.secret }.forEach { app ->
            unlockStore.lock(app.id)
            homeStore.remove(app.id)
        }
    }

    override fun activity() {
        touches.value++
    }

    /**
     * A secret app or one behind the lock, open in front with nobody touching the screen for
     * [limitMs]: closed, the lock closed with it, and the shell goes Home. A phone put down on the
     * table does not keep the codes up until the screen goes dark. Paused while the device's sheet
     * is up — the person is answering it — and in the background, where the grace and the lock on
     * leaving a secret already decide.
     */
    private fun closeWhenIdle(lifecycle: StateFlow<cx.m42.superizer.runtime.HostLifecycle>, limitMs: Long) {
        if (limitMs == 0L) return
        scope.launch {
            combine(
                handler.current,
                lifecycle,
                touches,
                lockController.state,
            ) { session, now, touch, lock -> Watch(session?.app, now, touch, lock) }
                .distinctUntilChanged()
                .collectLatest { watch ->
                    val app = watch.app ?: return@collectLatest
                    if (watch.lifecycle != cx.m42.superizer.runtime.HostLifecycle.Foreground || watch.lock.prompting || watch.lock.away) return@collectLatest
                    val locked = app.id in watch.lock.guarded
                    if (!locked && !app.metadata.secret) return@collectLatest
                    // A held secret (cr-restore D598) is curtained, not closed: the person comes back
                    // to it through the lock. Already under the curtain, there is nothing to wait for.
                    // A secret app open is held too (D620), but idle still closes it unless it holds
                    // something of its own: the next visit is by code, as ever.
                    val curtain = lockController.holdsOwn(app.id) && watch.lock.availability == AuthAvailability.Available
                    if (curtain && watch.lock.covers(app.id)) return@collectLatest
                    delay(limitMs)
                    if (curtain) {
                        hostLogger.info("curtained ${shownId(app.id)}: idle")
                        lockController.lockNow()
                        return@collectLatest
                    }
                    hostLogger.info("closed ${app.id.value}: idle")
                    // Closing changes `current`, which restarts this very block: the rest must not
                    // be cancelled with it, or the lock would stay open behind a closed app. The
                    // app goes first: a lock closed over a live app would put the curtain up, and
                    // the curtain asks.
                    withContext(NonCancellable) {
                        handler.close(force = true)
                        if (locked) lockController.lockNow()
                        _commands.tryEmit(ShellCommand.Close)
                    }
                }
        }
    }

    /**
     * What a held secret needs beyond the curtain (cr-restore D598): it is let go of when its app
     * closes, whoever closed it, and on a device with nothing to lock with it does not wait in the
     * background either — there would be no lock to come back through. A secret app open is held
     * from launch to close (secret-return D620), so with no lock it is closed and the shell goes
     * Home (D621).
     */
    private fun watchHeldSecrets(lifecycle: StateFlow<cx.m42.superizer.runtime.HostLifecycle>) {
        scope.launch {
            var last: AppId? = null
            handler.current.collect { session ->
                val now = session?.app?.id
                if (last != null && last != now) lockController.release(last!!)
                // A secret app is held for as long as it is open (secret-return D620).
                if (now != null && now != last && session.app.metadata.secret) lockController.holdSecret(now)
                last = now
            }
        }
        scope.launch {
            lifecycle.collect { now ->
                if (now != cx.m42.superizer.runtime.HostLifecycle.Background) return@collect
                val state = lockController.state.value
                val app = handler.current.value?.app ?: return@collect
                if (app.id !in state.holding || state.away || state.availability == AuthAvailability.Available) return@collect
                hostLogger.info("closed ${shownId(app.id)}: a held secret with nothing to lock it")
                withContext(NonCancellable) {
                    handler.close(force = true)
                    _commands.tryEmit(ShellCommand.Close)
                }
            }
        }
    }

    private data class Watch(
        val app: SuperizerApp<*>?,
        val lifecycle: cx.m42.superizer.runtime.HostLifecycle,
        /** Every press is a new value, so that it starts the minute again. */
        val touch: Long,
        val lock: cx.m42.superizer.lock.LockState,
    )

    /**
     * The four verbs of [NavigationService], and no fifth.
     *
     * `openApp` closes the current app *politely* first, so a form with unsaved edits can still say
     * no and the caller gets `Vetoed` rather than a silent loss (D22). Every other path into the
     * handler closes with `force`, because by then the user has already answered the question.
     */
    private inner class ShellNavigation(private val from: AppId) : NavigationService {

        override suspend fun openApp(id: AppId, config: AppConfig): Result<AppResult> {
            val target = registry.get(id) ?: return Result.failure(NavigationError.UnknownApp(id))
            // A secret app is not there for anybody to ask for (idea/09): `Locked` would say it is.
            if (target.metadata.secret) return Result.failure(NavigationError.UnknownApp(id))
            if (target.metadata.hidden && id !in unlockStore.unlocked.value) {
                // An app cannot reveal a hidden app by asking for it (D8): if it could, the bench
                // app would be a key to every locked door in the build.
                hostLogger.warn("${from.value} tried to open locked app ${id.value}")
                return Result.failure(NavigationError.Locked(id))
            }
            // The opener is closed, but its config and state are kept as the way back (D16):
            // `close()` in the app it opens, or "back" at that app's first screen, reopens it there.
            val closed = handler.closeForReturn() ?: return Result.failure(NavigationError.Vetoed(from))
            return handler.launch(id, config)
                .map {
                    val opener = closed.snapshot
                    when {
                        // The start app is the root: nothing stands under it, whoever sent the person there.
                        id == this@SuperizerHost.startApp -> openerStore.clear()
                        opener != null && opener.appId != id -> openerStore.put(id, opener)
                        else -> openerStore.take(id)
                    }
                    _commands.tryEmit(ShellCommand.OpenApp(id))
                    AppResult()
                }
        }

        override suspend fun close() {
            if (handler.close()) _commands.tryEmit(ShellCommand.Close)
        }

        override fun openSettings() {
            _commands.tryEmit(ShellCommand.OpenSettings)
        }

        override fun openUrl(url: String): Boolean = openExternalUrl(url)
    }

    private companion object {
        const val RECENT_EVENTS = 100
    }
}

private const val DEFAULT_IDLE_LIMIT_MS: Long = 60L * 1000

/** The session type the ports hand back, re-exported so a host file needs one import fewer. */
public typealias HostSession = AppSession

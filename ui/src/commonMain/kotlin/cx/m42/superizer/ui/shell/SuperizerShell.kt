package cx.m42.superizer.ui.shell

import cx.m42.superizer.kit.KitAccent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import cx.m42.superizer.HostScreen
import cx.m42.superizer.Superizer
import cx.m42.superizer.activation.ActivationResult
import cx.m42.superizer.app.AppChrome
import cx.m42.superizer.app.AppId
import cx.m42.superizer.registry.AppSession
import cx.m42.superizer.registry.AppState
import cx.m42.superizer.registry.listed
import cx.m42.superizer.runtime.LocalAppRuntime
import cx.m42.superizer.theme.AppTheme
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.QrCode
import com.composables.icons.lucide.Settings
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.IconButton
import cx.m42.superizer.kit.LocalContentColor
import cx.m42.superizer.ui.components.AppIconGlyph
import cx.m42.superizer.ui.components.AppScaffold
import cx.m42.superizer.ui.components.LocalDrawerDismiss
import cx.m42.superizer.ui.components.MenuEntry
import cx.m42.superizer.ui.i18n.LocalHostStrings
import cx.m42.superizer.ui.i18n.hostStrings
import cx.m42.superizer.ui.i18n.hostStringsFor
import cx.m42.superizer.ui.platform.RecentsPreview
import cx.m42.superizer.ui.platform.SecureWindow
import cx.m42.superizer.ui.platform.BackChain
import cx.m42.superizer.ui.platform.BackPreviews
import cx.m42.superizer.ui.platform.LocalBackChain
import cx.m42.superizer.ui.platform.LocalBackPreviews
import cx.m42.superizer.ui.platform.SystemBackHandler
import cx.m42.superizer.ui.screens.ActivateScreen
import cx.m42.superizer.ui.screens.CatalogScreen
import cx.m42.superizer.ui.screens.HomeScreen
import cx.m42.superizer.ui.screens.HostErrorScreen
import cx.m42.superizer.ui.screens.ServiceMenuScreen
import cx.m42.superizer.ui.screens.SettingsScreen
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Where the user is, at the *host's* level.
 *
 * A sealed hierarchy rather than string routes, and the same shape Unitool's `Destination` had: a
 * destination carries what it was opened from, which keeps "back" answerable without a navigation
 * library. An open app is one destination among these — the whole of what the shell knows about
 * apps.
 */
public sealed interface ShellDestination {
    public data object Home : ShellDestination
    /** An app; [from] — the app whose link opened it, which its first screen goes back to. */
    public data class App(val id: AppId, val from: AppId? = null) : ShellDestination
    /** All apps — where a tile is added to Home or taken off (D48). */
    public data class Catalog(val from: ShellDestination) : ShellDestination
    public data class Settings(val from: ShellDestination) : ShellDestination
    public data class Activate(val from: ShellDestination) : ShellDestination
    public data object ServiceMenu : ShellDestination

    /** One of the host's own screens (07 §2.4): the shell draws the frame, [screen] the content. */
    public data class Host(val screen: HostScreen, val from: ShellDestination) : ShellDestination

    /** «Ещё» of a host's own chrome ([ShellChrome]): the apps that did not fit the bar. */
    public data object More : ShellDestination
}

private enum class NavDirection { Forward, Back }

/**
 * How wide the content may get (D36). A phone never notices; a desktop window and a browser tab
 * get a column down the middle instead of a two-tile grid stretched across 1400 px. An adaptive
 * layout is a later decision — this only fixes the maximum.
 */
private val MaxContentWidth = 480.dp

/** How many of the apps opened last the "Recent" row on Home shows: one row of small tiles. */
private const val RECENT_ON_HOME = 4

/**
 * The Super App itself: one source of truth for where the user is, the drawer that is the same
 * everywhere, and the container an app is drawn inside.
 *
 * Growing the *host* means adding a destination and a `when` branch here. Growing the *product*
 * means registering an app — and nothing in this file changes at all, which is §24.
 */
@Composable
public fun SuperizerShell(superizer: Superizer, modifier: Modifier = Modifier, swipeBack: Boolean = false) {
    SuperizerShell(superizer, modifier, swipeBack, ShellLayout.Drawer, cx.m42.superizer.kit.kitTypography())
}

/**
 * [SuperizerShell] with a [layout] — [ShellLayout.Adaptive] draws the menu as a rail or a sidebar in a
 * wide window — and the host's [typography], which reaches the apps as well as the shell.
 */
@Composable
public fun SuperizerShell(
    superizer: Superizer,
    modifier: Modifier,
    swipeBack: Boolean,
    layout: ShellLayout,
    typography: cx.m42.superizer.kit.KitTypography,
) {
    SuperizerShell(superizer, modifier, swipeBack, layout, typography, null)
}

/** [SuperizerShell] with the host's own [chrome] over the adaptive layout — see [ShellChrome]. */
@Composable
public fun SuperizerShell(
    superizer: Superizer,
    modifier: Modifier,
    swipeBack: Boolean,
    layout: ShellLayout,
    typography: cx.m42.superizer.kit.KitTypography,
    chrome: ShellChrome?,
) {
    val langTag by superizer.settings.langTag.collectAsState()
    val unlocked by superizer.unlocked.collectAsState()
    val home by superizer.home.collectAsState()
    val recent by superizer.recent.collectAsState()
    // Only which apps are behind the lock, for the "Recent" row — not the lock's opening and closing.
    // Recomposing the whole shell on each of those let the frame between an idle close and the shell
    // going Home draw the curtain over the closed app, and the curtain asks: the lock opened again.
    val lockFlow = superizer.lock.state
    val guarded by remember(lockFlow) { lockFlow.map { it.guarded }.distinctUntilChanged() }
        .collectAsState(lockFlow.value.guarded)
    val registered by superizer.registry.apps.collectAsState()
    val contextPort = superizer.contexts
    val contexts by contextPort.contexts.collectAsState()
    val currentContext by contextPort.current.collectAsState()
    val scope = rememberCoroutineScope()

    var destination by remember { mutableStateOf<ShellDestination>(ShellDestination.Home) }
    var navDirection by remember { mutableStateOf(NavDirection.Forward) }
    var vetoed by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    // The context sheet (RestoApp D6), and how to close the drawer it was opened over.
    var picking by remember { mutableStateOf(false) }
    var closeDrawer by remember { mutableStateOf<() -> Unit>({}) }

    fun go(dest: ShellDestination) {
        // Home is a new start: no app is waiting to be gone back to any more.
        if (dest is ShellDestination.Home) superizer.forgetOpeners()
        navDirection = NavDirection.Forward
        destination = dest
    }

    fun goBack(dest: ShellDestination) {
        if (dest is ShellDestination.Home) superizer.forgetOpeners()
        navDirection = NavDirection.Back
        destination = dest
    }

    /**
     * Where an app that has just closed leads: to the app that opened it, as it was then; else to
     * the host's start app; else Home. `navigation.close()` and "back" at its first screen alike.
     */
    suspend fun leave(where: ShellDestination.App) {
        val from = where.from ?: superizer.openerOf(where.id)
        if (from != null) {
            val back = superizer.returnFrom(where.id) ?: superizer.handler.launch(from)
            if (back.isSuccess) {
                goBack(ShellDestination.App(from, from = superizer.openerOf(from)))
                return
            }
        }
        val start = superizer.startApp
        if (start != null && start != where.id && superizer.handler.launch(start).isSuccess) {
            goBack(ShellDestination.App(start))
            return
        }
        goBack(ShellDestination.Home)
    }

    /**
     * Closes the open app, turning its veto (03) into the host's own dialog rather than into
     * something the app has to draw. [onClosed] runs only if the app actually went away.
     */
    suspend fun closeCurrent(onClosed: suspend () -> Unit) {
        if (superizer.handler.close()) onClosed() else vetoed = onClosed
    }

    /**
     * Going to another context: the app is kept for the way back rather than closed, so only its veto
     * is asked for here. Agreeing to the question does close it, which is what agreeing means.
     */
    fun switchContext(id: String) {
        scope.launch {
            val instance = superizer.handler.current.value?.instance
            val agreed = instance == null || runCatching { instance.onCloseRequested() }.getOrDefault(true)
            if (agreed) contextPort.switchTo(id) else vetoed = { contextPort.switchTo(id) }
        }
    }

    suspend fun open(id: AppId) {
        closeCurrent {
            superizer.forgetOpeners()
            superizer.handler.launch(id)
            go(ShellDestination.App(id))
        }
    }

    // What a link means, wherever it came from — a notification tap, an intent, `?link=` in the
    // query (13 §5). Always through the activation service, so it is the same code path a QR code
    // takes, and the app on the other end cannot tell the difference (§12–13).
    LaunchedEffect(superizer) {
        // Nulls filtered out *before* collectLatest: consuming the route sets it to null, and an
        // unfiltered null is a new value that cancels the very launch it was consumed for — the
        // moment that launch first suspends.
        superizer.route.route.filterNotNull().collectLatest {
            val link = superizer.route.consume() ?: return@collectLatest
            val result = superizer.activation.fromDeepLink(link)
            if (result !is ActivationResult.Success) {
                // A link that leads nowhere must not leave a start-app host on an empty Home at start.
                val start = superizer.startApp
                if (start != null && destination is ShellDestination.Home && superizer.handler.current.value == null &&
                    superizer.handler.launch(start).isSuccess
                ) go(ShellDestination.App(start))
                return@collectLatest
            }
            closeCurrent {
                superizer.forgetOpeners()
                superizer.activation.apply(result.activation, source = "deeplink")
                    .onSuccess { go(ShellDestination.App(result.activation.appId)) }
            }
        }
    }

    // What an app asked for (04). The app has already been launched or closed by the time the
    // command arrives; all that is left is for the shell to be looking at the right thing.
    LaunchedEffect(superizer) {
        superizer.commands.collect { command ->
            when (command) {
                // An app opened by another one's link: its first screen has the way back to that one.
                is cx.m42.superizer.ShellCommand.OpenApp -> go(
                    ShellDestination.App(
                        command.id,
                        from = if (command.id == superizer.startApp) null else superizer.openerOf(command.id)
                            ?: (destination as? ShellDestination.App)?.id?.takeIf { it != command.id },
                    ),
                )
                cx.m42.superizer.ShellCommand.OpenSettings -> go(ShellDestination.Settings(destination))
                // Closed by itself: back to whoever opened it (D16), not to Home.
                cx.m42.superizer.ShellCommand.Close -> when (val here = destination) {
                    is ShellDestination.App -> leave(here)
                    else -> goBack(ShellDestination.Home)
                }
            }
        }
    }

    // Priority at startup (13 §5): a link already waiting, then the session snapshot, then Home.
    // The other order would open yesterday's screen over the notification someone just tapped.
    LaunchedEffect(superizer) {
        if (superizer.route.route.value != null) return@LaunchedEffect
        val restored = superizer.handler.restoreLastSession()?.getOrNull()
        if (restored != null) {
            go(ShellDestination.App(restored.app.id, from = superizer.openerOf(restored.app.id)))
            return@LaunchedEffect
        }
        // Nothing came back: a host that is one app with helpers starts in that app, not on Home.
        val start = superizer.startApp ?: return@LaunchedEffect
        if (superizer.handler.current.value == null && superizer.handler.launch(start).isSuccess) {
            go(ShellDestination.App(start))
        }
    }

    val strings = hostStringsFor(langTag)
    val here = destination
    // What this device may open (D8): the catalog lists it, and only the Service Menu sees more. A
    // secret app is never here, whatever the unlock store says (idea/09).
    val visible = registered.filter { it.listed(unlocked) }
    // What the user chose (D48), in the order they chose it. Filtered through `visible` rather than
    // trusted: the store keeps ids across builds and across a lock, and the shell is where a stale
    // id is skipped rather than drawn.
    val onHome = home.mapNotNull { id -> visible.firstOrNull { it.id == id } }
    // The public apps opened last. The host records only those; filtered again here because an app
    // can go behind the lock, or out of the build, after it was recorded.
    val recentApps = recent
        .filter { it !in guarded }
        .mapNotNull { id -> visible.firstOrNull { it.id == id && !it.metadata.hidden } }
        .take(RECENT_ON_HOME)

    val themeMode by superizer.settings.theme.collectAsState()
    val accentId by superizer.settings.accent.collectAsState()
    HostTheme(themeMode, KitAccent.byId(accentId) ?: KitAccent.Graphite, typography) {
        CompositionLocalProvider(LocalHostStrings provides strings) {

            // Back means what the top bar's arrow means. Registered above the screens, so an open
            // drawer — whose handler is composed deeper — answers first (D12). Disabled on Home,
            // where back should leave the host, which is what the system does when nobody claims it.
            // And at the start app's own first screen: there is nothing under it but the platform.
            val atStart = here is ShellDestination.App && here.id == superizer.startApp && here.from == null
            SystemBackHandler(enabled = here !is ShellDestination.Home && !atStart) {
                when (here) {
                    is ShellDestination.Catalog -> goBack(here.from)
                    is ShellDestination.Settings -> goBack(here.from)
                    is ShellDestination.Activate -> goBack(here.from)
                    ShellDestination.ServiceMenu -> goBack(ShellDestination.Home)
                    ShellDestination.More -> goBack(ShellDestination.Home)
                    is ShellDestination.Host -> goBack(here.from)
                    is ShellDestination.App -> scope.launch { closeCurrent { leave(here) } }
                    ShellDestination.Home -> Unit
                }
            }

            val menu = buildList {
                add(
                    MenuEntry(
                        label = chrome?.homeTitle?.invoke(langTag) ?: strings.home,
                        onClick = {
                            scope.launch { closeCurrent { goBack(ShellDestination.Home) } }
                        },
                        enabled = here !is ShellDestination.Home,
                    ),
                )
                // The same apps Home shows, in the same order: the drawer is Home, folded (D48).
                onHome.forEach { app ->
                    add(
                        MenuEntry(
                            label = app.metadata.title.resolve(langTag),
                            onClick = { scope.launch { open(app.id) } },
                            // The entry for where you already are is disabled, not dropped, so the
                            // menu reads the same from every screen.
                            enabled = (here as? ShellDestination.App)?.id != app.id,
                        ),
                    )
                }
                add(
                    MenuEntry(
                        label = strings.allApps,
                        onClick = { go(ShellDestination.Catalog(destination)) },
                        enabled = here !is ShellDestination.Catalog,
                    ),
                )
            }

            // A host with contexts of its own gets a switcher where the drawer's title was; one
            // without — Unitool — gets the title, exactly as before contexts existed.
            val switchable = contexts.size > 1 || (currentContext != null && contextPort.addScreens.isNotEmpty())
            val switcher: @Composable () -> Unit = {
                val dismiss = LocalDrawerDismiss.current
                ContextRow(
                    port = contextPort,
                    current = currentContext,
                    langTag = langTag,
                    onOpen = {
                        closeDrawer = dismiss
                        picking = true
                    },
                    onBack = { previous ->
                        dismiss()
                        switchContext(previous.id)
                    },
                )
            }
            val header: (@Composable () -> Unit)? = switcher.takeIf { switchable }

            val haptic = superizer.hapticTick()
            val footer: @Composable () -> Unit = {
                ShellFooter(
                    superizer = superizer,
                    onActivate = { go(ShellDestination.Activate(destination)) },
                    onSettings = { go(ShellDestination.Settings(destination)) },
                )
            }

            // The same menu as items with icons, groups and marks, for the rail and the sidebar.
            val badges by superizer.handler.badges.collectAsState()
            val at = destination
            val navItems = buildList {
                add(
                    NavItem(
                        label = chrome?.homeTitle?.invoke(langTag) ?: strings.home, icon = chrome?.homeIcon ?: cx.m42.superizer.app.AppIcon.Named("home"), group = null, badge = null,
                        selected = at is ShellDestination.Home, enabled = at !is ShellDestination.Home, tag = "shell:nav-home",
                        onClick = { scope.launch { closeCurrent { goBack(ShellDestination.Home) } } },
                    ),
                )
                onHome.forEach { app ->
                    add(
                        NavItem(
                            label = app.metadata.title.resolve(langTag), icon = app.metadata.icon, group = app.metadata.category,
                            badge = badges[app.id], selected = (at as? ShellDestination.App)?.id == app.id,
                            enabled = (at as? ShellDestination.App)?.id != app.id, tag = "shell:nav-${app.id.value}",
                            onClick = { scope.launch { open(app.id) } },
                        ),
                    )
                }
                // A console's apps are the ones the server gave: there is nothing to add from a catalog.
                if (chrome == null) add(
                    NavItem(
                        label = strings.allApps, icon = cx.m42.superizer.app.AppIcon.Named("apps"), group = null, badge = null,
                        selected = at is ShellDestination.Catalog, enabled = at !is ShellDestination.Catalog, tag = "shell:nav-catalog",
                        onClick = { go(ShellDestination.Catalog(destination)) },
                    ),
                )
            }
            val railHeader: (@Composable () -> Unit)? = if (switchable) {
                {
                    Box(
                        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .clickable { picking = true }
                            .testTag("shell:rail-context"),
                    ) { ContextMark(currentContext?.title ?: superizer.hostInfo.name, 40.dp) }
                }
            } else {
                null
            }
            // The width is measured, not subcomposed: a BoxWithConstraints at the root recomposes the
            // whole shell under it with every measure, and the idle clock of a locked app never ran out.
            val density = androidx.compose.ui.platform.LocalDensity.current
            val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
            var rootWidth by remember { mutableStateOf(with(density) { windowInfo.containerSize.width.toDp() }) }
            Box(Modifier.fillMaxSize().onSizeChanged { rootWidth = with(density) { it.width.toDp() } }) {
            CompositionLocalProvider(cx.m42.superizer.kit.LocalWindowClass provides cx.m42.superizer.kit.WindowClass.of(rootWidth)) {
            val shellScope = remember(superizer) {
                ShellScope(
                    openHome = { scope.launch { closeCurrent { goBack(ShellDestination.Home) } } },
                    openApp = { id -> scope.launch { open(id) } },
                    openSettings = { go(ShellDestination.Settings(destination)) },
                    openScreen = { screen -> go(ShellDestination.Host(screen, destination)) },
                    openContexts = { closeDrawer = {}; picking = true },
                    openCatalog = { go(ShellDestination.Catalog(destination)) },
                )
            }
            val moreItem = chrome?.let {
                NavItem(
                    label = it.moreTitle(langTag), icon = cx.m42.superizer.app.AppIcon.Named("more"), group = null, badge = null,
                    selected = at is ShellDestination.More, enabled = at !is ShellDestination.More, tag = "shell:nav-more",
                    onClick = { scope.launch { closeCurrent { go(ShellDestination.More) } } },
                )
            }
            CompositionLocalProvider(LocalShellNav provides ShellNav(layout, navItems, railHeader, chrome, shellScope.takeIf { chrome != null }, moreItem, currentContext?.title ?: superizer.hostInfo.name)) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(AppTheme.menuBackground)
                    .reportingTouches(superizer),
            ) {
                // GitHub-app style screen changes: forward pushes the new screen in from the right
                // while the old one recedes a third of the way left; back is the mirror image. The
                // z-order flips with the direction, or a return would look like another push.
                AnimatedContent(
                    targetState = destination,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val spec = tween<IntOffset>(durationMillis = 300, easing = FastOutSlowInEasing)
                        if (navDirection == NavDirection.Forward) {
                            (slideInHorizontally(spec) { it } togetherWith slideOutHorizontally(spec) { -it / 3 })
                                .apply { targetContentZIndex = 1f }
                        } else {
                            (slideInHorizontally(spec) { -it / 3 } togetherWith slideOutHorizontally(spec) { it })
                                .apply { targetContentZIndex = -1f }
                        }
                    },
                ) { where ->
                    when (where) {
                        ShellDestination.Home -> ShellFrame(
                            // Home is the context's own: its name on the bar, its address under it.
                            title = currentContext?.title ?: superizer.hostInfo.name,
                            subtitle = currentContext?.subtitle,
                            menu = menu,
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                            root = true,
                            // The host's own Home heads its page itself, as a wide app does.
                            bar = chrome?.home == null,
                        ) {
                            Capped(capped = chrome?.home == null) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    // The host's lines first (D179): a status of Unsafe or worse is
                                    // on Home until it is fixed, above everything else there.
                                    superizer.homeBanners.forEach { banner ->
                                        banner.Content(superizer) { screen -> go(ShellDestination.Host(screen, ShellDestination.Home)) }
                                    }
                                    Box(modifier = Modifier.weight(1f)) {
                                        val ownHome = chrome?.home
                                        if (ownHome != null) shellScope.ownHome() else HomeScreen(
                                            apps = onHome,
                                            recent = recentApps,
                                            langTag = langTag,
                                            onOpen = { id -> scope.launch { open(id) } },
                                            onRemove = { id -> scope.launch { superizer.removeFromHome(id) } },
                                            onAdd = { go(ShellDestination.Catalog(ShellDestination.Home)) },
                                        )
                                    }
                                }
                            }
                        }

                        is ShellDestination.Catalog -> ShellFrame(
                            title = strings.allApps,
                            menu = menu,
                            onBack = { goBack(where.from) },
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                        ) {
                            Capped {
                                CatalogScreen(
                                    apps = visible,
                                    onHome = home.toSet(),
                                    langTag = langTag,
                                    onToggle = { id ->
                                        scope.launch {
                                            if (id in home) superizer.removeFromHome(id) else superizer.addToHome(id)
                                        }
                                    },
                                )
                            }
                        }

                        is ShellDestination.App -> AppContainer(
                            superizer = superizer,
                            id = where.id,
                            menu = menu,
                            langTag = langTag,
                            haptic = haptic,
                            footer = footer,
                            header = header,
                            swipeBack = swipeBack,
                            cameFrom = where.from != null,
                            onBack = { scope.launch { closeCurrent { leave(where) } } },
                            onRetry = { scope.launch { superizer.handler.launch(where.id, force = true) } },
                        )

                        is ShellDestination.Settings -> ShellFrame(
                            title = strings.settings,
                            menu = menu,
                            onBack = { goBack(where.from) },
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                        ) {
                            Capped {
                                SettingsScreen(
                                    superizer = superizer,
                                    onOpenServiceMenu = { go(ShellDestination.ServiceMenu) },
                                    onOpenHostScreen = { screen -> go(ShellDestination.Host(screen, where)) },
                                )
                            }
                        }

                        is ShellDestination.Activate -> ShellFrame(
                            title = superizer.activateEntry?.title(langTag) ?: strings.activate,
                            menu = menu,
                            onBack = { goBack(where.from) },
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                        ) {
                            Capped {
                                ActivateScreen(
                                    superizer = superizer,
                                    onActivated = { id -> go(ShellDestination.App(id)) },
                                    onHostCommand = { command ->
                                        when (command) {
                                            ActivationResult.Command.OpenServiceMenu ->
                                                go(ShellDestination.ServiceMenu)
                                        }
                                    },
                                    // Back from it is Home, as from an app a code opened: the code
                                    // was the way in, not a page to return to (idea/09).
                                    onHostScreen = { screen -> go(ShellDestination.Host(screen, ShellDestination.Home)) },
                                    // A banner's screen is a detour from this page, so back is here.
                                    onBannerScreen = { screen -> go(ShellDestination.Host(screen, where)) },
                                )
                            }
                        }

                        is ShellDestination.Host -> ShellFrame(
                            title = where.screen.title(langTag),
                            menu = menu,
                            onBack = { goBack(where.from) },
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                        ) {
                            // An import wizard is kept out of screenshots (T10); the flag goes with
                            // the screen, so leaving it takes the flag off again.
                            SecureWindow(active = where.screen.secure)
                            Capped(capped = !where.screen.wide) {
                                Box(modifier = Modifier.fillMaxSize().testTag("host:${where.screen.id}")) {
                                    where.screen.Content(
                                        superizer,
                                        { goBack(where.from) },
                                        { next -> go(ShellDestination.Host(next, where)) },
                                    )
                                }
                            }
                        }

                        ShellDestination.More -> ShellFrame(
                            title = chrome?.moreTitle(langTag) ?: strings.allApps,
                            menu = menu,
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                            root = true,
                            bar = false,
                        ) {
                            Capped(capped = false) { MoreScreen(chrome?.moreTitle(langTag) ?: strings.allApps, currentContext?.title) }
                        }

                        ShellDestination.ServiceMenu -> ShellFrame(
                            title = strings.serviceMenu,
                            menu = menu,
                            onBack = { goBack(ShellDestination.Home) },
                            onHaptic = haptic,
                            footer = footer,
                            header = header,
                        ) {
                            Capped {
                                ServiceMenuScreen(
                                    superizer = superizer,
                                    onLaunched = { id -> go(ShellDestination.App(id)) },
                                )
                            }
                        }
                    }
                }

                ContextSheet(
                    visible = picking,
                    port = contextPort,
                    contexts = contexts,
                    current = currentContext,
                    langTag = langTag,
                    onDismiss = { picking = false },
                    onPick = { context ->
                        picking = false
                        closeDrawer()
                        if (context.id != currentContext?.id) switchContext(context.id)
                    },
                    onOpen = { screen ->
                        picking = false
                        closeDrawer()
                        go(ShellDestination.Host(screen, destination))
                    },
                )

                // The app said no (03). The host asks, because a modal is global UI and an app that
                // drew its own would be drawing over the host's frame.
                val ask = vetoed
                if (ask != null) {
                    HostDialog(
                        title = strings.closeDialogTitle,
                        body = strings.closeDialogBody,
                        confirmText = strings.closeDialogConfirm,
                        dismissText = strings.closeDialogStay,
                        tag = "shell:close-dialog",
                        saveText = strings.closeDialogSave.takeIf {
                            superizer.handler.current.value?.instance?.canSaveBeforeClose == true
                        },
                        onSave = {
                            vetoed = null
                            scope.launch {
                                val saved = superizer.handler.current.value?.instance?.saveBeforeClose() == true
                                if (saved) {
                                    superizer.handler.close(force = true)
                                    ask()
                                } else {
                                    superizer.route.discard()
                                }
                            }
                        },
                        onConfirm = {
                            vetoed = null
                            scope.launch {
                                superizer.handler.close(force = true)
                                ask()
                            }
                        },
                        onDismiss = {
                            vetoed = null
                            // A route the user refused is a route that is gone (13 §5). Discarding
                            // it emits `RouteDiscarded`, so the Service Menu shows what happened.
                            superizer.route.discard()
                        },
                    )
                }
            }
            }
            }
            }
        }
    }
}

/**
 * Tells the host about every press, anywhere in the shell, the drawer included: an idle secret or
 * locked app is closed by the host, and a person scrolling through it is not idle. Watched on the
 * way down and never consumed, so nothing underneath notices.
 */
private fun Modifier.reportingTouches(superizer: Superizer): Modifier = pointerInput(superizer) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press || event.type == PointerEventType.Scroll) superizer.activity()
        }
    }
}

/** D36: every destination's content sits in a column of at most [MaxContentWidth], centred. */
@Composable
private fun Capped(capped: Boolean = true, content: @Composable () -> Unit) {
    // Outside a capped column — the page's colour, so a screen painted with it (Home, Settings) does not
    // stand as a grey band on the window's white.
    val outside = if (capped) Modifier.background(cx.m42.superizer.theme.AppTheme.pageBackground) else Modifier
    Box(modifier = Modifier.fillMaxSize().then(outside), contentAlignment = Alignment.TopCenter) {
        // The content's window class is the class of the column it gets, not of the window around it.
        cx.m42.superizer.kit.WindowClassProvider(Modifier.widthIn(max = if (capped) MaxContentWidth else Dp.Unspecified).fillMaxSize()) { content() }
    }
}

/**
 * The app container: the host's frame, with the app's own screen inside it.
 *
 * The test tag goes on *this* node rather than inside the app (D39), so every app — including one
 * the host has never seen — has a root that a test and the web bridge can find.
 */
@Composable
private fun AppContainer(
    superizer: Superizer,
    id: AppId,
    menu: List<MenuEntry>,
    langTag: String,
    haptic: () -> Unit,
    footer: @Composable () -> Unit,
    header: (@Composable () -> Unit)?,
    swipeBack: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    /** Opened by another app's link: back from the first screen is back to that app, not the bar's business. */
    cameFrom: Boolean = false,
) {
    val session by superizer.handler.current.collectAsState()
    val states by superizer.handler.states.collectAsState()
    val lock by superizer.lock.state.collectAsState()
    val open: AppSession? = session?.takeIf { it.app.id == id }
    val chrome: AppChrome? = open?.let { it.instance.chrome.collectAsState().value }
    val appLayout = open?.let { it.instance.layout.collectAsState().value }
    val adaptiveShell = LocalShellNav.current.layout == ShellLayout.Adaptive
    // An app that said it can be wide is, in an adaptive shell; on a desktop it then heads its own page.
    val wide = adaptiveShell && appLayout?.width == cx.m42.superizer.app.AppWidth.Adaptive

    val app = superizer.registry.get(id)
    val fallbackTitle = app?.metadata?.title?.resolve(langTag) ?: id.value
    val covered = lock.covers(id)
    val backChain = remember(open?.instance) { BackChain() }
    val previewScope = rememberCoroutineScope()
    val backPreviews = remember(backChain) { BackPreviews(backChain, previewScope) }

    // D132: from the first frame of a protected app to its last, curtain included — a screenshot of
    // the curtain says which app is there, and the recents thumbnail is taken of whatever is on top.
    SecureWindow(active = app?.manifest?.protection?.secureWindow == true)
    // A secret app's screen is not left behind as the recents thumbnail (idea/09, D253).
    RecentsPreview(hidden = app?.metadata?.secret == true)

    // A screen a protected app shows is not to be kept in memory as a picture, or left to show under the curtain.
    val pictured = swipeBack && app?.metadata?.secret != true && app?.manifest?.protection?.secureWindow != true
    // The session is gone before this screen has finished sliding off, and a relaunch takes it away for a
    // moment too. What it asked for stands until there is another, or a bar flashes up in between.
    var askedFullscreen by remember { mutableStateOf(false) }
    SideEffect { if (chrome != null) askedFullscreen = chrome.fullscreen }
    // The curtain and the error screen are the host's, and they need its frame to get out by.
    val fullscreen = (chrome?.fullscreen ?: askedFullscreen) && !covered && states[id] != AppState.Failed
    CompositionLocalProvider(LocalBackPreviews provides backPreviews.takeIf { pictured }) {
    ShellFrame(
        // The app's own title can be what it is hiding — the 2FA app titles an account's page with
        // the account — so under the curtain the bar says only which app this is.
        title = if (covered) fallbackTitle else chrome?.title ?: fallbackTitle,
        subtitle = if (covered) null else chrome?.subtitle,
        menu = menu,
        // Back unwinds inside the app first, and only what the app no longer claims closes it.
        onBack = { if (!backChain.dispatch()) onBack() },
        // Inside the app only: a swipe is too easy to make by accident to be what closes it.
        onSwipeBack = if (swipeBack && backChain.active && !fullscreen) ({ backChain.dispatch() }) else null,
        onHaptic = haptic,
        footer = footer,
        header = header,
        fullscreen = fullscreen,
        // A wide app heads its own page wherever there is a rail or a sidebar; on a phone the bar is the way back.
        bar = !(wide && cx.m42.superizer.kit.LocalWindowClass.current != cx.m42.superizer.kit.WindowClass.Compact),
        upTitle = if (covered || !backChain.active) null else appLayout?.upTitle,
        // At its first screen an app is a destination of the bar: back from there is the bar's business.
        root = !backChain.active && !cameFrom && states[id] != AppState.Failed,
    ) {
        Capped(capped = !fullscreen && !wide) {
            when {
                // D31: a failed launch is the host's screen to draw. The app is not involved —
                // it may not even have been constructed.
                states[id] == AppState.Failed -> HostErrorScreen(onRetry = onRetry, onBack = onBack)

                // 06 §5.4: the one place `Content()` is drawn, so the one place it is withheld. Ahead
                // of the launching branch, so not even the blank frame of a launch shows through.
                covered -> LockCurtain(
                    lock = superizer.lock,
                    title = fallbackTitle,
                    icon = app?.metadata?.icon ?: cx.m42.superizer.app.AppIcon.Letter('?'),
                )

                // Launching. A blank frame rather than a spinner: `onLaunch` is budgeted at 200 ms
                // (12 §4.7), and a spinner that flashes for one frame is worse than none.
                open == null -> Box(Modifier.fillMaxSize())

                else -> Column(modifier = Modifier.fillMaxSize()) {
                    if (lock.unprotected(id)) UnprotectedBanner(superizer.lock, lock.availability)
                    CompositionLocalProvider(LocalAppRuntime provides open.runtime, LocalBackChain provides backChain) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f).testTag("${id.value}:root")) {
                            open.instance.Content()
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ShellFooter(superizer: Superizer, onActivate: () -> Unit, onSettings: () -> Unit) {
    val tokens = AppTheme
    val dismiss = LocalDrawerDismiss.current
    if (LocalRailFooter.current) {
        // In the rail: the actions stacked, no build stamp — it is one tap away in Settings.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(Lucide.Settings, contentDescription = hostStrings.settings, onClick = { dismiss(); onSettings() })
            val entry = superizer.activateEntry
            val langTag by superizer.settings.langTag.collectAsState()
            IconButton(contentDescription = entry?.title(langTag) ?: hostStrings.activate, onClick = { dismiss(); onActivate() }) {
                if (entry != null) AppIconGlyph(entry.icon, LocalContentColor.current) else Icon(Lucide.QrCode, contentDescription = null)
            }
        }
        return
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(Lucide.Settings, contentDescription = hostStrings.settings, onClick = { dismiss(); onSettings() })
            // The host may call it something else (ActivateEntry): Unitool's door is Premium.
            val entry = superizer.activateEntry
            val langTag by superizer.settings.langTag.collectAsState()
            IconButton(
                contentDescription = entry?.title(langTag) ?: hostStrings.activate,
                onClick = { dismiss(); onActivate() },
            ) {
                if (entry != null) AppIconGlyph(entry.icon, LocalContentColor.current) else Icon(Lucide.QrCode, contentDescription = null)
            }
        }
        // Which build this is — the first thing to ask for when a bug report comes in.
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(
                text = hostStrings.version(superizer.hostInfo.version),
                style = tokens.label,
                color = tokens.muted,
            )
            Text(
                text = superizer.hostInfo.build,
                style = tokens.label,
                color = tokens.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The host's one modal: a question over a scrim, with the destructive answer on the right.
 *
 * Parameterised rather than named after its one caller, so the next question the host has to ask
 * is the same dialog — two that drifted apart would be two answers to "what does the host look
 * like when it asks something".
 */
@Composable
private fun HostDialog(
    title: String,
    body: String,
    confirmText: String,
    dismissText: String,
    tag: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    saveText: String? = null,
    onSave: () -> Unit = {},
) {
    val tokens = AppTheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.foreground.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            // On the scrim rather than on the panel: the scrim is clickable, so it merges its
            // children's semantics into one node, and a tag below it would only exist in the
            // unmerged tree — findable by a test that knew the trick and by nothing else.
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .padding(24.dp)
                .clip(RoundedCornerShape(tokens.radius))
                .background(tokens.background)
                .padding(20.dp),
        ) {
            Text(text = title, style = tokens.header, color = tokens.foreground)
            Spacer(Modifier.height(8.dp))
            Text(text = body, style = tokens.body, color = tokens.muted)
            Spacer(Modifier.height(16.dp))
            Row {
                Button(
                    text = dismissText,
                    onClick = onDismiss,
                    variant = ButtonVariant.Outline,
                    size = ButtonSize.Lg,
                )
                Spacer(Modifier.width(12.dp))
                Button(
                    text = confirmText,
                    onClick = onConfirm,
                    variant = ButtonVariant.Destructive,
                    size = ButtonSize.Lg,
                )
            }
            if (saveText != null) {
                Spacer(Modifier.height(12.dp))
                Button(
                    text = saveText,
                    onClick = onSave,
                    size = ButtonSize.Lg,
                    modifier = Modifier.fillMaxWidth().testTag("$tag:save"),
                )
            }
        }
    }
}

/**
 * The host's own haptic, handed to the frame so the drawer's settle feels like every key press.
 *
 * It goes through the same [cx.m42.superizer.runtime.HapticsService] an app gets, which is what
 * makes the Settings switch one decision made in one place (D38).
 */
@Composable
private fun Superizer.hapticTick(): () -> Unit {
    val haptics = this.haptics
    return remember(haptics) { { haptics.tick() } }
}

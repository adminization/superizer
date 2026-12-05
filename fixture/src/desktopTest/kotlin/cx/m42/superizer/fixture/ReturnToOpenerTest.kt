package cx.m42.superizer.fixture

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import cx.m42.superizer.Superizer
import cx.m42.superizer.SuperizerContract
import cx.m42.superizer.app.AppChrome
import cx.m42.superizer.app.AppConfig
import cx.m42.superizer.app.AppConfigSpec
import cx.m42.superizer.app.AppIcon
import cx.m42.superizer.app.AppId
import cx.m42.superizer.app.AppInstance
import cx.m42.superizer.app.AppManifest
import cx.m42.superizer.app.AppMetadata
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.app.localized
import cx.m42.superizer.host.build
import cx.m42.superizer.host.storage.PrefsStorage
import cx.m42.superizer.runtime.HostInfo
import cx.m42.superizer.runtime.HostLifecycle
import cx.m42.superizer.runtime.InstanceRuntime
import cx.m42.superizer.runtime.Platform
import cx.m42.superizer.ui.shell.SuperizerShell
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The way back between apps (openpost-nav): `startApp`, `navigation.close()` and "back" leading to the
 * opener as it was, and the way back surviving a restart.
 */
@OptIn(ExperimentalTestApi::class)
class ReturnToOpenerTest {

    private lateinit var prefs: java.io.File

    @BeforeTest
    fun isolateStorage() {
        prefs = Files.createTempDirectory("superizer-return-test").toFile()
        PrefsStorage.useDirectory(prefs)
    }

    /** A list with a "place" in it; "edit" opens the editor, which remembers which place it was given. */
    private class Main : SuperizerApp<Unit>() {
        override val manifest = AppManifest(
            id = AppId("main"), version = "1.0.0",
            metadata = AppMetadata(title = localized("en" to "Main"), icon = AppIcon.Letter('M')),
        )
        override val configSpec: AppConfigSpec<Unit> = AppConfigSpec.None

        override fun launch(runtime: InstanceRuntime, config: Unit): AppInstance = object : AppInstance() {
            val place = MutableStateFlow("list")
            override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = true))
            override fun saveState(): JsonObject = buildJsonObject { put("place", JsonPrimitive(place.value)) }
            override fun restore(state: JsonObject) {
                place.value = state["place"]?.jsonPrimitive?.content ?: "list"
            }

            @Composable
            override fun Content() {
                val at by place.collectAsState()
                Column(Modifier.fillMaxSize()) {
                    Text("at:$at", Modifier.testTag("main:place"))
                    Box(Modifier.size(40.dp).testTag("main:open-pub").clickable { place.value = "pub-7" })
                    Box(
                        Modifier.size(40.dp).testTag("main:edit").clickable {
                            runtime.scope.launch {
                                runtime.navigation.openApp(
                                    AppId("editor"),
                                    AppConfig(buildJsonObject { put("pub", JsonPrimitive(at)) }),
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private class Editor(private val fullscreen: Boolean = true) : SuperizerApp<AppConfig>() {
        override val manifest = AppManifest(
            id = AppId("editor"), version = "1.0.0",
            metadata = AppMetadata(title = localized("en" to "Editor"), icon = AppIcon.Letter('E')),
        )
        override val configSpec: AppConfigSpec<AppConfig> = AppConfigSpec(
            kotlinx.serialization.json.JsonObject.serializer().let { s ->
                object : kotlinx.serialization.KSerializer<AppConfig> {
                    override val descriptor = s.descriptor
                    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: AppConfig) = s.serialize(encoder, value.json)
                    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder) = AppConfig(s.deserialize(decoder))
                }
            },
            AppConfig.Empty,
        )

        override fun launch(runtime: InstanceRuntime, config: AppConfig): AppInstance = object : AppInstance() {
            override val chrome: StateFlow<AppChrome> = MutableStateFlow(AppChrome(fullscreen = fullscreen))

            @Composable
            override fun Content() {
                Column(Modifier.fillMaxSize()) {
                    Text("editing:${config.json["pub"]?.jsonPrimitive?.content}", Modifier.testTag("editor:what"))
                    Box(Modifier.size(40.dp).testTag("editor:done").clickable { runtime.scope.launch { runtime.navigation.close() } })
                    Box(Modifier.size(40.dp).testTag("editor:to-main").clickable { runtime.scope.launch { runtime.navigation.openApp(AppId("main")) } })
                }
            }
        }
    }

    private val lifecycle = MutableStateFlow(HostLifecycle.Foreground)

    private fun host(start: Boolean = true, framedEditor: Boolean = false): Superizer = Superizer.build(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)) {
        host(HostInfo("Fixture", "1", "test", Platform.Desktop, SuperizerContract.VERSION, debug = true))
        languages(fallback = "en")
        register(Main())
        register(Editor(fullscreen = !framedEditor))
        home("main")
        if (start) startApp("main")
        lifecycle(lifecycle)
    }.also { it.settings.chooseLanguage("en") }

    private fun ComposeUiTest.waitFor(tag: String) =
        waitUntil(timeoutMillis = 5_000L) { runCatching { onNodeWithTag(tag).assertExists() }.isSuccess }

    private fun ComposeUiTest.text(tag: String): String =
        onNodeWithTag(tag).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }

    @Test
    fun aCleanStartOpensTheStartAppNotHome() = runComposeUiTest {
        val superizer = host()
        setContent { SuperizerShell(superizer) }
        waitFor("main:place")
        onNodeWithTag("home:tile-main").assertDoesNotExist()
        assertEquals("at:list", text("main:place"))
    }

    @Test
    fun aLinkThatLeadsNowhereAtStartStillOpensTheStartApp() = runComposeUiTest {
        val superizer = host()
        superizer.route.deliver("nowhere://app/missing/x")
        setContent { SuperizerShell(superizer) }
        waitFor("main:place")
    }

    @Test
    fun withoutAStartAppACleanStartIsHomeAsBefore() = runComposeUiTest {
        val superizer = host(start = false)
        setContent { SuperizerShell(superizer) }
        waitFor("home:tile-main")
    }

    @Test
    fun closeReturnsToTheOpenerAsItWas() = runComposeUiTest {
        val superizer = host()
        setContent { SuperizerShell(superizer) }
        waitFor("main:open-pub")
        onNodeWithTag("main:open-pub").performClick()
        onNodeWithTag("main:edit").performClick()
        waitFor("editor:what")
        assertEquals("editing:pub-7", text("editor:what"))
        assertEquals(AppId("main"), superizer.openerOf(AppId("editor")))

        onNodeWithTag("editor:done").performClick()
        waitFor("main:place")
        assertEquals("at:pub-7", text("main:place"), "the same place, not the list and not Home")
        assertEquals(null, superizer.openerOf(AppId("editor")), "the way back is taken once")
    }

    @Test
    fun backAtTheOpenedAppsFirstScreenReturnsToTheOpenerAsItWas() = runComposeUiTest {
        val superizer = host(framedEditor = true)
        setContent { SuperizerShell(superizer) }
        waitFor("main:open-pub")
        onNodeWithTag("main:open-pub").performClick()
        onNodeWithTag("main:edit").performClick()
        waitFor("editor:what")
        // The shell's arrow: the same `leave` as Android's back and the browser's.
        onNodeWithContentDescription("Back").performClick()
        waitFor("main:place")
        assertEquals("at:pub-7", text("main:place"))
    }

    @Test
    fun theWayBackSurvivesARestart() = runComposeUiTest {
        val first = host()
        var which by androidx.compose.runtime.mutableStateOf(first)
        setContent { SuperizerShell(which) }
        waitFor("main:open-pub")
        onNodeWithTag("main:open-pub").performClick()
        onNodeWithTag("main:edit").performClick()
        waitFor("editor:what")
        // The host goes to background: the snapshot of the open editor is written.
        lifecycle.value = HostLifecycle.Background
        waitForIdle()
        lifecycle.value = HostLifecycle.Foreground

        // A new process: a new host over the same prefs.
        val second = host()
        which = second
        waitFor("editor:what")
        assertEquals("editing:pub-7", text("editor:what"))
        assertEquals(AppId("main"), second.openerOf(AppId("editor")))
        onNodeWithTag("editor:done").performClick()
        waitFor("main:place")
        assertEquals("at:pub-7", text("main:place"))
    }

    @Test
    fun theStartAppIsTheRootWhoeverSendsThePersonThere() = runComposeUiTest {
        val superizer = host()
        setContent { SuperizerShell(superizer) }
        waitFor("main:edit")
        onNodeWithTag("main:edit").performClick()
        waitFor("editor:to-main")
        onNodeWithTag("editor:to-main").performClick()
        waitFor("main:place")
        assertEquals(null, superizer.openerOf(AppId("main")), "nothing is under the start app")
        assertEquals(null, superizer.openerOf(AppId("editor")))
    }

    @Test
    fun goingHomeForgetsTheWayBack() = runComposeUiTest {
        val superizer = host()
        setContent { SuperizerShell(superizer) }
        waitFor("main:edit")
        onNodeWithTag("main:edit").performClick()
        waitFor("editor:what")
        superizer.forgetOpeners()
        onNodeWithTag("editor:done").performClick()
        // No opener: the start app opens, on its own first screen.
        waitFor("main:place")
        assertEquals("at:list", text("main:place"))
    }
}

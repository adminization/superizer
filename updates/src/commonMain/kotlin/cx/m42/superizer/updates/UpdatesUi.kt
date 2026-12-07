package cx.m42.superizer.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.HostScreen
import cx.m42.superizer.HostSection
import cx.m42.superizer.Superizer
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Dialog
import cx.m42.superizer.kit.DialogActions
import cx.m42.superizer.kit.FactRow
import cx.m42.superizer.kit.Progress
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant

/**
 * «Updates» in Settings: which build is installed, what the releases have, and the two buttons.
 * Registered by the host like any section — `hostSection(UpdatesSection(updates))`.
 */
public class UpdatesSection(
    private val updates: AppUpdates,
    /** Printed beside the build number — the host's own version label, `1.0 (088db36)`; null = only the number. */
    private val versionLabel: String? = null,
) : HostSection {
    override val id: String = "updates"

    override fun title(langTag: String): String = updateStringsFor(langTag).title

    @Composable
    override fun Content(superizer: Superizer, open: (HostScreen) -> Unit) {
        val langTag by superizer.settings.langTag.collectAsState()
        LaunchedEffect(langTag) { updates.languageChanged(langTag) }
        val words = updateStringsFor(langTag)
        val update = updates.available
        val status = when {
            updates.busy == AppUpdates.Busy.Checking -> words.checking
            update != null -> words.available(update.versionCode)
            updates.lastChecked > 0 -> words.lastChecked(words.age(ageMinutes(updates.lastChecked)))
            else -> words.neverChecked
        }
        // Settings draws a host section's group bare: the section brings its own inset, as the kit's items do.
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val installed = words.installed(updates.installedVersionCode)
            FactRow(words.title, if (versionLabel != null) "$versionLabel · $installed" else installed, mono = true)
            FactRow("GitHub", status, Modifier.testTag("updates:status"))
            updates.message?.let { Text(words.message(it), variant = TextVariant.Muted, modifier = Modifier.testTag("updates:message")) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (update != null) {
                    Button(
                        text = words.install(update.versionCode),
                        onClick = updates::install,
                        enabled = updates.busy == null,
                        leadingIcon = Lucide.Download,
                        modifier = Modifier.testTag("updates:install"),
                    )
                } else {
                    Button(
                        text = words.check,
                        onClick = { updates.check() },
                        enabled = updates.busy == null,
                        loading = updates.busy == AppUpdates.Busy.Checking,
                        variant = ButtonVariant.Outline,
                        modifier = Modifier.testTag("updates:check"),
                    )
                }
                Button(words.releases, updates::openReleases, variant = ButtonVariant.Ghost)
            }
            Text(words.hint, variant = TextVariant.Muted)
        }
    }
}

/**
 * The offer («Build 1043 is out») and the download/install progress, over whatever screen is up.
 * The host draws it above its shell, inside its theme: the kit's [Dialog] reads the theme.
 */
@Composable
public fun UpdateOverlay(updates: AppUpdates, langTag: String) {
    LaunchedEffect(langTag) { updates.languageChanged(langTag) }
    val words = updateStringsFor(langTag)
    val update = updates.available
    if (updates.prompt && update != null) {
        Dialog(
            onDismiss = updates::later,
            title = words.promptTitle(update.versionCode),
            description = words.promptText(updates.installedVersionCode),
            icon = Lucide.Download,
            footer = {
                DialogActions(
                    confirm = words.update,
                    onConfirm = updates::install,
                    cancel = words.later,
                    onCancel = updates::later,
                )
            },
            content = if (update.release.notes.isBlank()) null else {
                { Text(update.release.notes, variant = TextVariant.Muted) }
            },
        )
    }
    val busy = updates.busy
    if (busy == AppUpdates.Busy.Downloading || busy == AppUpdates.Busy.Installing) {
        val downloading = busy == AppUpdates.Busy.Downloading
        Dialog(
            // Not dismissed by the dim: the download goes on, and a closed dialog would hide it.
            onDismiss = {},
            title = if (downloading) words.downloading((updates.progress * 100).toInt()) else words.installing,
            icon = Lucide.Download,
            footer = if (downloading) {
                { Button(words.cancel, updates::cancel, variant = ButtonVariant.Ghost) }
            } else {
                null
            },
        ) {
            Progress(if (downloading) updates.progress else 1f)
        }
    }
}

@OptIn(kotlin.time.ExperimentalTime::class)
private fun ageMinutes(at: Long): Long =
    ((kotlin.time.Clock.System.now().toEpochMilliseconds() - at) / 60_000).coerceAtLeast(0)

package cx.m42.superizer.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composeunstyled.Text
import cx.m42.superizer.app.AppId
import cx.m42.superizer.app.SuperizerApp
import cx.m42.superizer.theme.AppTheme
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.ui.components.AppIconGlyph
import cx.m42.superizer.ui.i18n.hostStrings

/**
 * Home: the apps the user chose, as tiles two to a row, grouped by the category each app names
 * for itself, and one more tile that leads to the catalog (D48).
 *
 * It renders whatever the shell hands it and knows nothing about any particular app — which is the
 * point. A fourth app appears here because the user added it from the catalog, not because this
 * file learned about it (§24).
 *
 * Every tile answers a long press with [onRemove], and it is the same gesture for every tile
 * because every tile got here by a choice: the catalog, or an activation. No confirmation — the
 * way back is one tap in the catalog, and a dialog guarding a reversible action is noise.
 *
 * Hidden apps that are not unlocked never reach [apps] (D8): a tile that says "you cannot have
 * this" is an advertisement.
 *
 * [recent] — the public apps opened last, newest first — is a row of small tiles above the groups,
 * whether or not those apps are on Home: it is the way back to what was just used. A tap opens,
 * nothing else; it is not a choice the person made, so there is nothing to take away.
 */
@Composable
public fun HomeScreen(
    apps: List<SuperizerApp<*>>,
    langTag: String,
    onOpen: (AppId) -> Unit,
    onRemove: (AppId) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    recent: List<SuperizerApp<*>> = emptyList(),
) {
    val tokens = AppTheme
    if (apps.isEmpty() && recent.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().background(tokens.pageBackground).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = hostStrings.homeEmpty,
                style = tokens.body,
                color = tokens.muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                text = hostStrings.addApp,
                onClick = onAdd,
                variant = ButtonVariant.Default,
                size = ButtonSize.Lg,
                modifier = Modifier.testTag("home:add"),
            )
        }
        return
    }

    // Grouped in the order the apps were added, so the user decides what comes first by the order
    // they add in — no sort key to invent, no priority field to argue about.
    val groups = apps.groupBy { it.metadata.category }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.pageBackground)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 16.dp),
    ) {
        if (recent.isNotEmpty()) {
            Text(
                text = hostStrings.recent,
                style = tokens.header,
                color = tokens.foreground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("home:recent"),
            ) {
                recent.forEach { app ->
                    RecentTile(app = app, langTag = langTag, onOpen = onOpen, modifier = Modifier.weight(1f))
                }
                // Short rows keep their tiles the same size as a full one.
                repeat(RECENT_SLOTS - recent.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(12.dp))
        }
        groups.forEach { (category, inGroup) ->
            Text(
                text = category ?: hostStrings.ungrouped,
                style = tokens.header,
                color = tokens.foreground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            // Chunked rather than a lazy grid: the whole list is short and already inside a
            // vertical scroll, and nesting a lazy grid in one is a measurement error waiting to
            // happen.
            inGroup.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    row.forEach { app ->
                        AppTile(
                            app = app,
                            langTag = langTag,
                            onOpen = onOpen,
                            onRemove = onRemove,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // Keeps a lone tile on the left rather than stretched across the row.
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        // The catalog's tile, last and on its own row, so it reads as a door rather than as an app.
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            AddTile(onAdd = onAdd, modifier = Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: SuperizerApp<*>,
    langTag: String,
    onOpen: (AppId) -> Unit,
    onRemove: (AppId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = AppTheme
    val title = app.metadata.title.resolve(langTag)
    Column(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(tokens.radius))
            .background(tokens.background)
            // In the dark set the card and the page are one colour: the line is what keeps the tile a tile.
            .border(1.dp, tokens.border, RoundedCornerShape(tokens.radius))
            .combinedClickable(
                role = Role.Button,
                onLongClickLabel = hostStrings.removeFromHome,
                onLongClick = { onRemove(app.id) },
                onClick = { onOpen(app.id) },
            )
            .testTag("home:tile-${app.id.value}")
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f), contentAlignment = Alignment.Center) {
            AppIconGlyph(
                icon = app.metadata.icon,
                tint = tokens.foreground,
                size = 40.dp,
                fallbackLetter = title.firstOrNull() ?: '?',
            )
        }
        Text(
            text = title,
            style = tokens.label,
            color = tokens.foreground,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** As many small tiles as fit one row on a phone; the shell hands no more than this. */
private const val RECENT_SLOTS = 4

/** A quarter-width tile: the icon and one line of the title, and a tap that opens. */
@Composable
private fun RecentTile(
    app: SuperizerApp<*>,
    langTag: String,
    onOpen: (AppId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = AppTheme
    val title = app.metadata.title.resolve(langTag)
    Column(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(tokens.radius))
            .background(tokens.background)
            .border(1.dp, tokens.border, RoundedCornerShape(tokens.radius))
            .clickable(role = Role.Button, onClick = { onOpen(app.id) })
            .testTag("home:recent-${app.id.value}")
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconGlyph(
            icon = app.metadata.icon,
            tint = tokens.foreground,
            size = 28.dp,
            fallbackLetter = title.firstOrNull() ?: '?',
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = tokens.footnote,
            color = tokens.foreground,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Outlined where the app tiles are filled: it is the one tile that is not an app. */
@Composable
private fun AddTile(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = AppTheme
    Column(
        modifier = modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(tokens.radius))
            .border(1.dp, tokens.border, RoundedCornerShape(tokens.radius))
            .clickable(role = Role.Button, onClick = onAdd)
            .testTag("home:add")
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1.6f), contentAlignment = Alignment.Center) {
            Icon(Lucide.Plus, contentDescription = null, size = 40.dp, tint = tokens.muted)
        }
        Text(
            text = hostStrings.addApp,
            style = tokens.label,
            color = tokens.muted,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

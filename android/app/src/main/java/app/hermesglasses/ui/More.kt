package app.hermesglasses.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hermesglasses.CallService
import app.hermesglasses.GlassesApp
import app.hermesglasses.MainActivity
import app.hermesglasses.WakeVoice
import app.hermesglasses.WakeWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A heading that opens and closes what is under it. */
@Composable
private fun Fold(title: String, under: String, open: Boolean, busy: Boolean = false, failed: Boolean = false, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = andHideKeyboard(toggle)).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(under, style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        }
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Look.ink.onCard)
        else Icon(if (failed) Icons.Outlined.ErrorOutline else if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (open) "Close" else "Open", tint = Look.ink.onCard2, modifier = Modifier.size(20.dp))
    }
}

/** Work Hermes does while the user is busy with something else. */
@Composable
internal fun ErrandsSection(app: GlassesApp) {
    val all by app.errands.all.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    SectionLabel("Background jobs" + if (all.isEmpty()) "" else " · ${all.size}")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = 0.25f, padding = 16.dp) {
        SettingRow(Icons.Outlined.TravelExplore, "Look into it, tell me later", "Say \"find the best polo suppliers and tell me later\" and get on with your day. Your watch buzzes when Hermes is done.")
        all.forEach { e ->
            HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 10.dp))
            Fold(e.what.replaceFirstChar { it.uppercase() }, if (e.found.isEmpty()) "Hermes is working on it" else e.whenItWas, open == e.id, busy = e.found.isEmpty(), failed = e.failed) { open = if (open == e.id) null else e.id }
            if (open == e.id) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (e.found.isNotEmpty()) SelectionContainer { Text(e.found, style = MaterialTheme.typography.bodyMedium, color = Look.ink.onCard) }
                SurePill(if (e.found.isEmpty()) "Never mind" else "Delete", { app.errands.forget(e) }, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Approved samples, and what was held against them. */
@Composable
internal fun SamplesSection(app: GlassesApp, screen: MainActivity) {
    val scope = rememberCoroutineScope()
    val all by app.samples.all.collectAsState()
    val checks by app.samples.checks.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    SectionLabel("Quality checks" + if (all.isEmpty()) "" else " · ${all.size} ${if (all.size == 1) "sample" else "samples"}")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = 0.25f, padding = 16.dp) {
        SettingRow(Icons.Outlined.CompareArrows, "Compare with the approved sample", "Look at the approved piece and say \"save this as R26-003\". Later, look at another and say \"compare this with R26-003\". Kish tells you what's different and what to measure by hand.")
        all.forEach { s ->
            HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 10.dp))
            Fold(s.name, s.about.ifEmpty { "Sample" }, open == s.id) { open = if (open == s.id) null else s.id }
            if (open == s.id) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Kept(app, s.id, "The sample ${s.name}")
                SurePill("Delete the sample", { app.samples.delete(s) }, Modifier.fillMaxWidth())
            }
        }
        checks.take(20).forEach { c ->
            HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 10.dp))
            Fold("${c.sample}: ${when (c.verdict.same) { true -> "looks the same"; false -> "different"; null -> "not sure" }}", c.whenItWas, open == c.id) { open = if (open == c.id) null else c.id }
            if (open == c.id) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Kept(app, c.id, "The sample and the checked piece")
                Text(c.verdict.says, style = MaterialTheme.typography.bodyLarge, color = Look.ink.onCard)
                if (c.verdict.differences.isNotEmpty()) Points("Differences", c.verdict.differences)
                if (c.verdict.byHand.isNotEmpty()) Points("Check by hand", c.verdict.byHand)
                SurePill("Delete the check", { app.samples.delete(c) }, Modifier.fillMaxWidth())
            }
        }
        if (checks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            GhostPill("Report for the supplier", { scope.launch { runCatching { screen.startActivity(app.samples.report()) } } }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Share)
            Spacer(Modifier.height(8.dp))
            Note("A Word file with the photos, from the last day you checked anything. Read it before you send it: Kish compares photos, it doesn't measure.")
        }
    }
}

@Composable
private fun Kept(app: GlassesApp, id: String, says: String) {
    var seen by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(id) { seen = app.samples.photo(id)?.let { b -> withContext(Dispatchers.Default) { runCatching { android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() } } }
    seen?.let { Image(it, contentDescription = says, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.FillWidth) }
}

/** On Home while Kish whispers. */
@Composable
internal fun WhisperBar(app: GlassesApp) {
    val on by app.whisper.now.collectAsState()
    val w = on ?: return
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = 0.5f, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(Icons.Outlined.Hearing, bg = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.35f))
            Column(Modifier.weight(1f)) {
                Text("Whispering", style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard)
                Text(w.problem.ifEmpty { w.hints.lastOrNull() ?: if (w.topic.isEmpty()) "Hints come when they'd help" else "About ${w.topic}" }, style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
            }
            GhostPill("Hush", { app.whisper.stop() })
        }
    }
}

/** Five times "Hey Kish", so that Kish knows whose voice to listen to. */
@Composable
internal fun TeachVoice(app: GlassesApp) {
    val teaching by WakeWord.teaching.collectAsState()
    val known by app.ownVoice.now.collectAsState()
    var learning by remember { mutableStateOf(false) }
    LaunchedEffect(teaching?.done) {
        val t = teaching?.takeIf { it.done } ?: return@LaunchedEffect
        learning = true
        kotlinx.coroutines.delay(500) // the last moments of the last one
        app.ownVoice.learn(WakeWord.teaching.value ?: t)
        WakeWord.teaching.value = null; learning = false
        CallService.listenAgain()
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { WakeWord.teaching.value = null } }
    val t = teaching
    Text("Your voice", style = MaterialTheme.typography.titleSmall, color = Look.ink.onCard)
    Spacer(Modifier.height(4.dp))
    Note(when {
        learning -> "Learning your voice"
        t != null -> if (t.heard == 0) "Say \"Hey Kish\" the way you always do. Wear your glasses for it." else "${t.heard} of ${WakeVoice.TIMES}. Say it again."
        known != null -> "Kish knows your voice. Other people wake it much less often, but it isn't a lock. If it turns you down, say it again."
        else -> "Say \"Hey Kish\" ${WakeVoice.TIMES} times, and other people will wake it much less often."
    })
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (t != null) GhostPill("Cancel", { WakeWord.teaching.value = null })
        else GhostPill(if (known == null) "Teach it your voice" else "Teach it again", { WakeWord.teaching.value = WakeWord.Companion.Teaching() }, enabled = !learning)
        if (t == null && known != null) GhostPill("Forget my voice", { app.ownVoice.forget(); CallService.listenAgain() })
    }
}

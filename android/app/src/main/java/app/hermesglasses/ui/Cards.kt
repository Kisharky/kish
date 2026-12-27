package app.hermesglasses.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.hermesglasses.Actions
import app.hermesglasses.Aloud
import app.hermesglasses.AppWords
import app.hermesglasses.CallService
import app.hermesglasses.Check
import app.hermesglasses.Fix
import app.hermesglasses.Found
import app.hermesglasses.GlassesApp
import app.hermesglasses.InterpretWords
import app.hermesglasses.Interpreting
import app.hermesglasses.Lamp
import app.hermesglasses.Link
import app.hermesglasses.MainActivity
import app.hermesglasses.Mic
import app.hermesglasses.NoteWords
import app.hermesglasses.Shot
import app.hermesglasses.Note as Talk // this package has a Note of its own
import app.hermesglasses.Status
import app.hermesglasses.WhatsApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One button that tries everything Kish depends on, and says what to do about what doesn't work. */
@Composable
internal fun CheckSection(app: GlassesApp, screen: MainActivity, act: Actions) {
    val scope = rememberCoroutineScope()
    val rows by app.check.rows.collectAsState()
    val running by app.check.running.collectAsState()
    val bad = rows.count { it.ok == false }
    val run = { scope.launch { app.check.run(quick = CallService.inCall) }; Unit }
    // Something was allowed or switched on after a button here was pressed: look again without being asked.
    var fixing by remember { mutableStateOf(false) }
    LaunchedEffect(screen.version) { if (fixing) { fixing = false; delay(600); if (!app.check.running.value) run() } }
    GlowCard(Modifier.fillMaxWidth(), glow = if (rows.isEmpty() || running) Glows.Ice else if (bad == 0) Glows.Mint else Glows.Coral, from = GlowFrom.TopRight, strength = 0.45f) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.TaskAlt, bg = Color.Black.copy(alpha = 0.35f))
            if (rows.isNotEmpty() && !running) StatusPill(if (bad == 0) "All good" else if (bad == 1) "1 to fix" else "$bad to fix", ok = bad == 0, warn = bad > 0)
        }
        Spacer(Modifier.height(14.dp))
        Text("Setup check", style = MaterialTheme.typography.titleLarge, color = Look.ink.onCard)
        Text("Tries the mic, the glasses, Hermes and the voice, and tells you what to fix. By voice: \"check yourself\".", style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        // While it runs, each one as it's tried. Afterwards only what needs something, and the rest in one line, so the page stays short.
        val show = if (running || rows.isEmpty()) rows else rows.filter { it.ok != true } +
            listOfNotNull(rows.filter { it.ok == true }.takeIf { it.isNotEmpty() }?.let { fine -> Found(if (bad == 0) "Everything works" else "The rest works", true, fine.joinToString(", ") { it.what }) })
        show.forEach { CheckRow(it, enabled = !running) { fix -> fixing = true; mend(app, act, fix); if (fix == Fix.Reconnect || fix == Fix.Ears || fix == Fix.Wake) run() } }
        Spacer(Modifier.height(14.dp))
        PillAction(if (running) "Checking" else if (rows.isEmpty()) "Check everything" else "Check again", run, Modifier.fillMaxWidth(), icon = Icons.Outlined.Check, light = rows.isEmpty() || bad > 0, loading = running)
    }
}

private fun mend(app: GlassesApp, act: Actions, fix: Fix) = when (fix) {
    Fix.Reconnect -> app.refresh()
    Fix.Mic, Fix.Notes -> act.allowMic()
    Fix.Glasses -> act.connectGlasses()
    Fix.Camera -> act.allowCamera()
    Fix.Wake -> act.wake(true)
    Fix.Background -> act.allowBackground()
    Fix.OnTop -> act.allowOpening()
    Fix.Ears -> act.relisten()
}

@Composable
private fun CheckRow(f: Found, enabled: Boolean, fix: (Fix) -> Unit) {
    HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 10.dp))
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (f.ok == null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Look.ink.onCard)
        else Icon(if (f.ok) Icons.Outlined.Check else Icons.Outlined.ErrorOutline, contentDescription = if (f.ok) "Works" else "Needs something", tint = if (f.ok) Look.ink.tick else Look.ink.onCard, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(f.what, style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard)
            if (f.says.isNotEmpty()) Text(f.says, style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
            if (f.ok == false && f.fix != null) { Spacer(Modifier.height(8.dp)); GhostPill(f.fix.label, { fix(f.fix) }, enabled = enabled) }
        }
    }
}

/** Gmail, Calendar and the rest. They're connected in Hermes; Kish only shows what it found there. */
@Composable
internal fun AppsSection(app: GlassesApp, screen: MainActivity) {
    val scope = rememberCoroutineScope()
    val found by app.apps.found.collectAsState()
    val link by app.link.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val on = found.orEmpty().filter { it.works }
    val off = found.orEmpty().filter { !it.works }
    SectionLabel("Your apps")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Violet, from = GlowFrom.TopRight, strength = if (on.isNotEmpty()) 0.55f else 0.25f) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Extension, bg = Color.Black.copy(alpha = 0.35f))
            StatusPill(if (on.isNotEmpty()) "${on.size} connected" else if (found == null) "Not checked" else "None yet", ok = on.isNotEmpty())
        }
        Spacer(Modifier.height(14.dp))
        Text("Email, calendar and more", style = MaterialTheme.typography.titleLarge, color = Look.ink.onCard)
        Text("Say \"what's on tomorrow?\", \"any reply from the recruiter?\" or \"move my 3 pm to 4\". Kish uses the apps you connected in Hermes.", style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        if (on.isNotEmpty()) { Spacer(Modifier.height(10.dp)); Text(on.joinToString(", ") { AppWords.app(it.slug) }, style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard) }
        if (off.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Note("Signed out: ${off.joinToString(", ") { AppWords.app(it.slug) }}. Connect again in Hermes.") }
        Spacer(Modifier.height(10.dp))
        Text("Before anything is sent or changed you see it, and it waits for your yes. For that, Kish sets a rule in your Hermes, so your other Hermes chats ask first too.", style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostPill(if (busy) "Looking…" else "Find my apps", {
                busy = true
                scope.launch {
                    note = try { val all = app.apps.look(); if (all.isEmpty()) "None yet. Tap Connectors, connect Gmail or Google Calendar there, then come back." else null }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { "That didn't work: ${e.message}" } finally { busy = false }
                }
            }, Modifier.weight(1f), enabled = !busy && link != Link.Connecting)
            GhostPill("Connectors", { runCatching { screen.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://portal.nousresearch.com/connectors"))) } }, Modifier.weight(1f))
        }
        note?.let { Spacer(Modifier.height(8.dp)); Note(it) }
    }
}

/** What is being said, large enough for the other person to read along. */
@Composable
internal fun InterpretBar(app: GlassesApp) {
    val on by app.interpreting.collectAsState()
    val lines by app.subtitles.collectAsState()
    val i = on ?: return
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = 0.7f, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(Icons.Outlined.Translate, bg = Color.Black.copy(alpha = 0.35f))
            Column(Modifier.weight(1f)) {
                Text("Translating", style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard)
                Text(i.label, style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
            }
            GhostPill("Stop", { CallService.interpret(app, null) })
        }
        lines.takeLast(2).forEach { l ->
            Spacer(Modifier.height(10.dp))
            Text(l.text.takeLast(260), style = if (l.mine) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, color = if (l.mine) Look.ink.onCard2 else Look.ink.onCard)
        }
    }
}

/** Starting it with a tap. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun InterpretSection(app: GlassesApp, screen: MainActivity, act: Actions) {
    val on by app.interpreting.collectAsState()
    val language by app.settings.language.collectAsState()
    var theirs by remember { mutableStateOf("") }
    val mine = InterpretWords.mine(language)
    SectionLabel("Live translation")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.BottomLeft, strength = if (on != null) 0.6f else 0.25f, padding = 16.dp) {
        SettingRow(Icons.Outlined.Translate, "Talk with anyone", "They talk, and you hear it in $mine while they're talking. You answer, and the phone says it out loud in their language. Or say \"live translate\" and the language.")
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (InterpretWords.COMMON - mine).forEach { l -> Chip(l.ifEmpty { "Any language" }, l == theirs, { theirs = l }) }
        }
        Spacer(Modifier.height(12.dp))
        PillAction(if (on != null) "Stop translating" else "Start translating", {
            if (on != null) CallService.interpret(app, null)
            else if (screen.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) act.allowMic()
            else CallService.interpret(app, Interpreting(mine, theirs))?.let { Status.problem.value = it }
        }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Translate, light = on != null)
    }
}

/** Reading and answering WhatsApp, through its notifications. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun WhatsAppSection(app: GlassesApp, screen: MainActivity, act: Actions) {
    val on = remember(screen.version) { WhatsApp.canRead(screen) }
    val aloud by app.settings.aloud.collectAsState()
    SectionLabel("WhatsApp")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = if (on) 0.55f else 0.25f) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Forum, bg = Color.Black.copy(alpha = 0.35f))
            StatusPill(if (on) "Allowed" else "Not allowed", ok = on)
        }
        Spacer(Modifier.height(14.dp))
        Text("Messages in your ear", style = MaterialTheme.typography.titleLarge, color = Look.ink.onCard)
        Text(if (on) "Say \"read my WhatsApp\", \"what did Priya say?\" or \"tell her I'm on my way\". You hear the answer first, and it goes only after your yes."
            else "Kish reads your WhatsApp messages from the phone's notifications, and answers after your yes. Android can't limit that to one app, so Kish drops everything that isn't WhatsApp unread.",
            style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        Spacer(Modifier.height(14.dp))
        if (!on) {
            PillAction("Allow WhatsApp", act.allowWhatsApp, Modifier.fillMaxWidth(), light = true)
            Spacer(Modifier.height(8.dp))
            Note("If the switch is grey, open Kish in the phone's app settings, tap the three dots and allow restricted settings.")
        } else {
            Text("Read new ones out by itself", style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Aloud.entries.forEach { a -> Chip(a.label, a == aloud, { app.settings.setAloud(a) }) }
            }
            Spacer(Modifier.height(8.dp))
            Note("Only in your glasses, never from the phone's speaker, and not while the phone is on Do not disturb. Messages stay in the phone's memory for reading and aren't saved.")
        }
    }
}

@Composable
internal fun LightsSection(app: GlassesApp) {
    val scope = rememberCoroutineScope()
    val all by app.lights.all.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<Lamp?>(null) }
    var name by remember { mutableStateOf("") }
    var home by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf(app.lights.homeAddress) }
    var token by remember { mutableStateOf("") }
    SectionLabel("Lights and plugs")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Coral, from = GlowFrom.BottomLeft, strength = if (all.isNotEmpty()) 0.5f else 0.25f) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.Lightbulb, bg = Color.Black.copy(alpha = 0.35f))
            StatusPill(if (all.isEmpty()) "None yet" else "${all.size} found", ok = all.isNotEmpty())
        }
        Spacer(Modifier.height(14.dp))
        Text("Lights by voice", style = MaterialTheme.typography.titleLarge, color = Look.ink.onCard)
        Text("Say \"turn off the bedroom light\" or \"dim the lamp to 30 percent\". Works by itself with Philips Hue, WiZ, LIFX and TP-Link Kasa on your Wi-Fi, and with any other brand through Home Assistant.",
            style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        all.take(40).forEach { l ->
            HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 8.dp))
            if (naming == l) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RField(name, { name = it }, "Bedroom light", modifier = Modifier.weight(1f), typing = Typing.Name)
                GhostPill("Name it", { app.lights.rename(l, name); naming = null }, enabled = name.isNotBlank())
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (l.light) Icons.Outlined.Lightbulb else Icons.Outlined.Power, contentDescription = null, tint = Look.ink.onCard2, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(l.name, style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(l.kind.label, style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
                }
                GhostPill("Rename", { naming = l; name = l.name })
            }
        }
        Spacer(Modifier.height(14.dp))
        GhostPill(if (busy) "Looking on your Wi-Fi…" else "Find my lights", { busy = true; scope.launch { note = app.lights.find(); busy = false } }, Modifier.fillMaxWidth(), enabled = !busy)
        note?.let { Spacer(Modifier.height(8.dp)); Note(it) }
        Spacer(Modifier.height(8.dp))
        if (!home) GhostPill("Use Home Assistant", { home = true }, Modifier.fillMaxWidth()) else {
            RField(address, { address = it.trim() }, "homeassistant.local:8123", typing = Typing.Exact, label = "Home Assistant address")
            Spacer(Modifier.height(10.dp))
            RField(token, { token = it.trim() }, "From your Home Assistant profile, under Security", typing = Typing.Secret, label = "Access token")
            Spacer(Modifier.height(10.dp))
            PillAction("Connect Home Assistant", { busy = true; scope.launch { note = app.lights.connectHome(address, token); token = ""; busy = false } }, Modifier.fillMaxWidth(), light = true, loading = busy, enabled = address.isNotBlank() && token.isNotBlank())
        }
        if (all.isNotEmpty()) { Spacer(Modifier.height(8.dp)); SurePill("Forget these lights", { app.lights.clear(); note = null }, Modifier.fillMaxWidth()) }
    }
}

/** What was counted by looking at it. */
@Composable
internal fun StockSection(app: GlassesApp, screen: MainActivity) {
    val all by app.stock.all.collectAsState()
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) { if (sure) { delay(4_000); sure = false } }
    SectionLabel("Stocktake" + if (all.isEmpty()) "" else " · ${all.size}", if (all.isEmpty()) null else if (sure) SURE else "Start over") { if (sure) app.stock.clear(); sure = !sure }
    if (all.isEmpty()) return Note("Look at a shelf or a label and say \"count these\" or \"log this\". Kish reads it and keeps the list here.")
    GlowCard(Modifier.fillMaxWidth(), padding = 16.dp) {
        SettingRow(Icons.Outlined.Inventory2, "Counted by looking", "Say \"make it 14\" or \"undo\" right after. \"Put the stocktake in my Google Sheet\" sends it there, after your yes.")
        all.takeLast(30).asReversed().forEach { c ->
            HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${c.count}", style = MaterialTheme.typography.titleLarge, color = Look.ink.onCard, modifier = Modifier.padding(end = 14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.what, style = MaterialTheme.typography.bodyLarge, color = Look.ink.onCard)
                    if (c.code.isNotEmpty() || c.note.isNotEmpty()) Text(listOf(c.code, c.note).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
                }
                IconButton(onClick = andHideKeyboard { app.stock.forget(c) }) { Icon(Icons.Outlined.Close, contentDescription = "Remove this line", tint = Look.ink.onCard3, modifier = Modifier.size(18.dp)) }
            }
        }
        if (all.size > 30) { Spacer(Modifier.height(8.dp)); Note("${all.size - 30} more. All of them are in the file.") }
        Spacer(Modifier.height(12.dp))
        GhostPill("Share as a file", { runCatching { screen.startActivity(app.stock.sharing()) } }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Share)
    }
}

/** Starts or finishes the notes. */
private fun notesButton(app: GlassesApp, screen: MainActivity, act: Actions) {
    if (app.notes.on) { CallService.finishNotes(app); return }
    if (screen.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return act.allowMic()
    CallService.makeNotes(app)?.let { Status.problem.value = it }
}

/** Counts along while notes are being made. */
@Composable
private fun noteTime(n: Talk): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(n.id) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val s = ((now - n.at) / 1_000).coerceAtLeast(0)
    return if (s < 3_600) "%d:%02d".format(s / 60, s % 60) else "%d:%02d:%02d".format(s / 3_600, s / 60 % 60, s % 60)
}

/** On Home while notes are being made, so that nobody forgets. */
@Composable
internal fun NotesBar(app: GlassesApp, screen: MainActivity, act: Actions) {
    val on by app.notes.now.collectAsState()
    val n = on ?: return
    val mic by Mic.of.collectAsState()
    val loud by app.notes.loudAt.collectAsState()
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(n.id) { while (true) { time = System.currentTimeMillis(); delay(1_000) } }
    val silent = (time - maxOf(loud, n.at)) / 1_000
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = 0.7f, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(Icons.Outlined.EditNote, bg = Color.Black.copy(alpha = 0.35f))
            Column(Modifier.weight(1f)) {
                Text("Making notes", style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard)
                Text("${noteTime(n)}, ${if (mic == Mic.Of.Glasses) "through your glasses" else "through the phone"}${if (n.shots.isEmpty()) "" else ", ${n.shots.size} ${if (n.shots.size == 1) "photo" else "photos"}"}", style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
                Text(when { mic == Mic.Of.None -> "Getting the microphone"; loud == 0L && silent > 5 -> "Nothing heard yet"; silent > 15 -> "Quiet for $silent seconds"; else -> "Hearing you" }, style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostPill("Photo", { CallService.addPhoto(app) }, Modifier.weight(1f))
            GhostPill("Finish", { notesButton(app, screen, act) }, Modifier.weight(1f))
        }
    }
}

/** What people said, written down and summed up by Hermes. */
@Composable
internal fun NotesSection(app: GlassesApp, screen: MainActivity, act: Actions) {
    val all by app.notes.all.collectAsState()
    val on by app.notes.now.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }
    SectionLabel("Notes" + if (all.isEmpty()) "" else " · ${all.size}")
    GlowCard(Modifier.fillMaxWidth(), glow = Glows.Mint, from = GlowFrom.TopRight, strength = if (on != null) 0.6f else 0.25f, padding = 16.dp) {
        SettingRow(Icons.Outlined.EditNote, on?.let { "Making notes, ${noteTime(it)}" } ?: "Notes of what people say", "Say \"make notes\", and \"finish the notes\" when it's over. Hermes writes down what was said, with your to-dos on top. In between, \"take this photo\" puts a photo in the right place. " +
            "Your glasses only light up for a photo, not while they listen, so tell people you're doing it.")
        Spacer(Modifier.height(12.dp))
        PillAction(if (on != null) "Finish the notes" else "Make notes", { notesButton(app, screen, act) }, Modifier.fillMaxWidth(), icon = if (on != null) Icons.Outlined.Check else Icons.Outlined.EditNote, light = on != null)
        val hints by app.whisper.now.collectAsState()
        Spacer(Modifier.height(8.dp))
        GhostPill(if (hints != null) "Stop whispering" else "Notes with whispered hints", {
            if (hints != null) app.whisper.stop()
            else if (screen.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) act.allowMic()
            else CallService.whisper(app, "").let { if (!it.startsWith("Okay")) Status.problem.value = it }
        }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Hearing)
        Spacer(Modifier.height(8.dp))
        Note("Whispered hints: Kish listens along and puts a short hint in your ear and on your watch when it has one, such as a date you promised or a number you're looking for. It takes ten to thirty seconds, and more of your Hermes allowance than plain notes.")
        all.take(if (more) 200 else 5).forEach { n ->
            HorizontalDivider(color = Look.ink.line, modifier = Modifier.padding(vertical = 10.dp))
            NoteRow(app, screen, n, open == n.id) { open = if (open == n.id) null else n.id }
        }
        if (!more && all.size > 5) { Spacer(Modifier.height(10.dp)); GhostPill("Earlier notes", { more = true }, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun NoteRow(app: GlassesApp, screen: MainActivity, n: Talk, open: Boolean, toggle: () -> Unit) {
    val scope = rememberCoroutineScope()
    val playing by app.notes.playing.collectAsState()
    var text by remember(n.id, n.state) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = andHideKeyboard(toggle)).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(n.title.ifEmpty { "Conversation" }, style = MaterialTheme.typography.titleMedium, color = Look.ink.onCard)
            Text("${n.whenItWas()}, ${n.long}", style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
        }
        if (n.state == Talk.State.Waiting || n.state == Talk.State.Writing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Look.ink.onCard)
        else Icon(if (n.state == Talk.State.Stuck) Icons.Outlined.ErrorOutline else if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (open) "Close" else "Open", tint = Look.ink.onCard2, modifier = Modifier.size(20.dp))
    }
    if (n.state != Talk.State.Done) {
        Note(n.why.ifEmpty { "Hermes is writing it down." })
        if (n.state == Talk.State.Stuck || n.why.isNotEmpty()) { Spacer(Modifier.height(8.dp)); GhostPill("Try again", { app.notes.again(n) }) }
    }
    if (!open) return
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (n.summary.isNotEmpty()) Text(n.summary, style = MaterialTheme.typography.bodyLarge, color = Look.ink.onCard)
        if (n.tasks.isNotEmpty()) Points("For you", n.tasks)
        if (n.facts.isNotEmpty()) Points("Worth keeping", n.facts)
        if (n.unclear.isNotEmpty()) Note(n.unclear)
        // Every word has the photos where they were taken; until that's opened, they're here.
        if (text == null) n.shots.forEach { s -> NotePhoto(app, n, s) }
        else text?.let { all ->
            if (all.isEmpty()) Note("Nothing was written down.")
            NoteWords.parts(all).forEach { p ->
                when (p) {
                    is NoteWords.Part.Words -> SelectionContainer { Text(p.text, style = MaterialTheme.typography.bodyMedium, color = Look.ink.onCard2) }
                    is NoteWords.Part.Photo -> n.shots.firstOrNull { it.n == p.n }?.let { NotePhoto(app, n, it) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (n.state == Talk.State.Done) GhostPill(if (text == null) "Every word" else "Less", { if (text != null) text = null else scope.launch { text = app.notes.text(n) } }, Modifier.weight(1f))
            if (remember(n.id, n.state, playing) { app.notes.sound(n).isNotEmpty() }) GhostPill(if (playing == n.id) "Stop" else "Listen", { if (playing == n.id) app.notes.stopPlaying() else app.notes.play(n) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (n.state == Talk.State.Done) GhostPill("Document", { scope.launch { runCatching { screen.startActivity(app.notes.document(n)) } } }, Modifier.weight(1f))
            if (n.state == Talk.State.Done) GhostPill("Share", { scope.launch { runCatching { screen.startActivity(app.notes.sharing(n)) } } }, Modifier.weight(1f), icon = Icons.Outlined.Share)
        }
        SurePill("Delete", { app.notes.delete(n) }, Modifier.fillMaxWidth())
        if (n.shots.isNotEmpty()) Note("Document makes a Word file with the photos in it. Pick Drive to open it in Google Docs.")
        Note("The sound is kept for a week, in case you want to hear something again. The notes stay until you delete them.")
    }
}

@Composable
private fun NotePhoto(app: GlassesApp, n: Talk, s: Shot) {
    var seen by remember(n.id, s.n) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(n.id, s.n) {
        seen = app.notes.picture(n, s.n)?.let { b -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { runCatching { android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        seen?.let { Image(it, contentDescription = "Photo ${s.n}", modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.FillWidth) }
        Text(if (s.says.isEmpty()) "Photo ${s.n}" else "Photo ${s.n}: ${s.says}", style = MaterialTheme.typography.bodySmall, color = Look.ink.onCard2)
    }
}

@Composable
internal fun Points(title: String, all: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = Look.ink.onCard2)
    all.forEach { Row { Text("•", Modifier.padding(end = 8.dp), color = Look.ink.tick); Text(it, style = MaterialTheme.typography.bodyMedium, color = Look.ink.onCard) } }
}

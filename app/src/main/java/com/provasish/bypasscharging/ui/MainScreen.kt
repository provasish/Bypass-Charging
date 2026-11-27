// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.provasish.bypasscharging.core.ChargeState
import com.provasish.bypasscharging.core.CurrentUnit
import com.provasish.bypasscharging.core.Prefs
import com.provasish.bypasscharging.R
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

@Composable
fun MainScreen(vm: MainViewModel, state: UiState) {
    val hazeState = rememberHazeState()
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val t = state.telemetry
    val mode = when {
        state.bypassOn -> Mode.BYPASS
        t?.plugged == true -> Mode.CHARGING
        else -> Mode.BATTERY
    }

    Box(Modifier.fillMaxSize().background(Glass.Base)) {
        AuroraBackground(mode, Modifier.fillMaxSize().hazeSource(hazeState))

        androidx.compose.runtime.CompositionLocalProvider(LocalHaze provides hazeState) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp),
            ) {
                Header(state)
                Hero(state, mode)
                when (state.root) {
                    RootStatus.DENIED -> RootCard(onRetry = vm::retryRoot)
                    else -> {
                        BypassCard(state, mode, onToggle = vm::toggleBypass)
                        Spacer(Modifier.height(12.dp))
                        FlowCard(state, mode)
                    }
                }
                SectionLabel("Live")
                StatsGrid(state, mode)
                SectionLabel("Automation")
                AutomationCard(state, vm, onOpenPicker = { vm.loadApps(); showPicker = true })
                SectionLabel("Device")
                DeviceCard(state, vm)
                Footer()
                Spacer(Modifier.height(20.dp))
            }

            AnimatedVisibility(
                visible = showPicker,
                enter = slideInVertically { it / 3 } + fadeIn(),
                exit = slideOutVertically { it / 3 } + fadeOut(),
            ) {
                AppPicker(state, vm, onClose = { showPicker = false })
            }

            Toast(state.message, onDismiss = vm::clearMessage, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Header(state: UiState) {
    val context = LocalContext.current
    val deviceName = remember { deviceName(context) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 4.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Bypass Charging", color = Glass.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(deviceName, color = Glass.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when (state.root) {
            RootStatus.CHECKING -> Pill("Root…", Glass.Faint)
            RootStatus.GRANTED -> Pill("Root", Glass.Green)
            RootStatus.DENIED -> Pill("No root", Glass.Red)
        }
    }
}

@Composable
private fun Hero(state: UiState, mode: Mode) {
    val t = state.telemetry
    val headline = when {
        t == null -> "Reading…"
        mode == Mode.BYPASS && t.plugged -> "Bypassing"
        mode == Mode.BYPASS -> "Bypass armed"
        t.state == ChargeState.FULL -> "Full"
        t.state == ChargeState.CHARGING -> "Charging"
        t.plugged -> "Plugged in"
        else -> "On battery"
    }
    val capacity = state.battery?.fullMah ?: state.battery?.designMah
    val detail = when {
        t == null -> ""
        mode == Mode.BYPASS && t.plugged -> "Charger powers the phone"
        mode == Mode.BYPASS -> "Plug in to start"
        t.state == ChargeState.CHARGING -> {
            val eta = estimateHours(capacity, 100 - t.level, t.currentMa)
            if (eta != null) "${fmtW(t.powerW)} · full in ${fmtDuration(eta)}" else "${fmtW(t.powerW)} into battery"
        }
        t.plugged -> "${fmtW(t.powerW)} draw"
        else -> {
            val eta = estimateHours(capacity, t.level, t.currentMa)
            if (eta != null) "${fmtW(t.powerW)} · ${fmtDuration(eta)} left" else "${fmtW(t.powerW)} draw"
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp), contentAlignment = Alignment.Center) {
        BatteryRing(level = t?.level ?: -1, mode = mode, headline = headline, detail = detail)
    }
}

@Composable
private fun BypassCard(state: UiState, mode: Mode, onToggle: () -> Unit) {
    val t = state.telemetry
    val subtitle = when {
        state.root == RootStatus.CHECKING -> "Waiting for root access…"
        state.scanning -> "Looking for the charging control…"
        state.node == null -> "No Oplus charging control found on this kernel. See Device below."
        state.bypassOn && t?.plugged == true -> "Battery held at ${t.level}%. The charger runs the phone directly, so it stays cooler while gaming."
        state.bypassOn -> "Will bypass as soon as a charger is connected."
        else -> "Battery charges normally. Turn on to power the phone straight from the charger."
    }
    GlassCard(
        tint = if (state.bypassOn) mode.accent.copy(alpha = 0.22f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                enabled = state.ready && !state.toggling,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BoltBadge(active = state.bypassOn, color = mode.accent)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Bypass charging", color = Glass.Text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(if (state.bypassOn) "On" else "Off", color = if (state.bypassOn) mode.accent else Glass.Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            if (state.toggling || state.scanning || state.root == RootStatus.CHECKING) {
                CircularProgressIndicator(color = Glass.Text, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                Spacer(Modifier.size(12.dp))
            }
            GlassSwitch(
                checked = state.bypassOn,
                onCheckedChange = { onToggle() },
                enabled = state.ready && !state.toggling,
                accent = Glass.Green,
                width = 64.dp,
                height = 38.dp,
            )
        }
        Text(subtitle, color = Glass.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun BoltBadge(active: Boolean, color: Color) {
    val bg by animateColorAsState(if (active) color else Color.White.copy(alpha = 0.12f), tween(400), label = "badge")
    Box(
        Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_bolt),
            contentDescription = null,
            tint = if (active) Color.Black else Glass.Text,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun FlowCard(state: UiState, mode: Mode) {
    val t = state.telemetry ?: return
    val batteryFlow = when {
        state.bypassOn && t.plugged -> 0
        abs(t.currentMa) < 15 -> 0
        t.currentMa > 0 -> 1
        else -> -1
    }
    val batteryLabel = when (batteryFlow) {
        0 -> if (state.bypassOn && t.plugged) "Resting" else "Idle"
        1 -> "+${fmtMa(t.currentMa)}"
        else -> "−${fmtMa(t.currentMa)}"
    }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        PowerFlow(
            plugged = t.plugged,
            batteryFlow = batteryFlow,
            level = t.level,
            accent = mode.accent,
            labels = listOf(
                "Charger" to (if (t.plugged) t.source else "None"),
                "Phone" to (if (t.plugged) "On charger" else "On battery"),
                "Battery" to batteryLabel,
            ),
        )
    }
}

@Composable
private fun StatsGrid(state: UiState, mode: Mode) {
    val t = state.telemetry
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Power", t?.let { String.format(Locale.US, "%.2f", it.powerW) } ?: "--", "W", state.power, mode.accent, Modifier.weight(1f))
            StatTile("Current", t?.let { String.format(Locale.US, "%+.0f", it.currentMa) } ?: "--", "mA", state.current, Glass.Blue, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Voltage", t?.let { String.format(Locale.US, "%.3f", it.voltageV) } ?: "--", "V", state.voltage, Color(0xFFA78BFA), Modifier.weight(1f))
            val hot = (t?.tempC ?: 0.0) >= 42
            StatTile("Temperature", t?.let { String.format(Locale.US, "%.1f", it.tempC) } ?: "--", "°C", state.temp, if (hot) Glass.Red else Glass.Amber, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, unit: String, history: List<Float>, color: Color, modifier: Modifier) {
    GlassCard(modifier, shape = RoundedCornerShape(26.dp), contentPadding = 16.dp) {
        Text(label, color = Glass.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                value,
                color = Glass.Text,
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                style = androidx.compose.ui.text.TextStyle(fontFamily = AppFont, fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
            Text(unit, color = Glass.Muted, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        }
        Sparkline(history, color, Modifier.fillMaxWidth().height(38.dp).padding(top = 8.dp))
    }
}

@Composable
private fun AutomationCard(state: UiState, vm: MainViewModel, onOpenPicker: () -> Unit) {
    val context = LocalContext.current
    val s = state.settings
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    var limitDraft by remember(s.limitPercent) { mutableStateOf(s.limitPercent) }

    GlassCard(Modifier.fillMaxWidth()) {
        SwitchRow(
            title = "Off when unplugged",
            subtitle = "Restore normal charging when the cable comes out, so the next plug-in charges.",
            checked = s.autoOffOnUnplug,
            onCheckedChange = { askNotifications(); vm.setAutoOff(it) },
        )
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        SwitchRow(
            title = "Charge limit",
            subtitle = if (s.limitEnabled) "Bypass starts at $limitDraft% and charging resumes below ${limitDraft - 3}%." else "Stop charging at a set level to slow battery wear.",
            checked = s.limitEnabled,
            onCheckedChange = { askNotifications(); vm.setLimitEnabled(it) },
            enabled = state.ready,
        )
        AnimatedVisibility(
            visible = s.limitEnabled,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column {
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Limit", color = Glass.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("$limitDraft%", color = Glass.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
                GlassSlider(
                    value = limitDraft,
                    range = Prefs.MIN_LIMIT..Prefs.MAX_LIMIT,
                    step = 5,
                    onChange = { limitDraft = it },
                    label = "Charge limit",
                )
                // Persist after the finger settles rather than on every tick.
                LaunchedEffect(limitDraft) {
                    if (limitDraft != s.limitPercent) {
                        delay(450)
                        vm.setLimit(limitDraft)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        AppsRow(state, enabled = state.ready, onClick = { askNotifications(); onOpenPicker() })
        Text(
            "Automation runs a small background watcher with a silent notification.",
            color = Glass.Faint,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun AppsRow(state: UiState, enabled: Boolean, onClick: () -> Unit) {
    val apps = state.settings.autoApps
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Bypass for apps", color = Glass.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(
                when {
                    apps.isEmpty() -> "Pick games or apps that should run straight off the charger."
                    !state.usageAccess -> "Needs usage access. Tap to grant."
                    else -> "On while ${if (apps.size == 1) "this app is" else "these apps are"} open and charging."
                },
                color = if (apps.isNotEmpty() && !state.usageAccess) Glass.Amber else Glass.Muted,
                fontSize = 13.sp,
                lineHeight = 17.sp,
            )
            if (apps.isNotEmpty()) {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    apps.sorted().take(6).forEach { AppIcon(it, 30.dp) }
                    if (apps.size > 6) {
                        Box(
                            Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+${apps.size - 6}", color = Glass.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        Pill(if (apps.isEmpty()) "Add" else "${apps.size}", if (apps.isEmpty()) Glass.Blue else Glass.Green)
    }
}

@Composable
private fun DeviceCard(state: UiState, vm: MainViewModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val s = state.settings
    GlassCard(Modifier.fillMaxWidth()) {
        InfoRow("Control node", state.node?.substringAfterLast('/') ?: if (state.scanning) "Scanning…" else "Not found")
        state.battery?.let { b ->
            b.healthPercent?.let { InfoRow("Battery health", "$it%  (${b.fullMah} / ${b.designMah} mAh)") }
            if (b.healthPercent == null) b.designMah?.let { InfoRow("Design capacity", "$it mAh") }
            b.cycles?.let { InfoRow("Charge cycles", "$it") }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Advanced", color = Glass.Blue, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(if (expanded) "Hide" else "Show", color = Glass.Muted, fontSize = 13.sp)
        }
        AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column {
                state.node?.let {
                    Text(it, color = Glass.Faint, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(bottom = 10.dp))
                }
                if (state.candidates.size > 1) {
                    Text("Other controls found", color = Glass.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                    state.candidates.forEach { c ->
                        val selected = c.path == state.node
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) Glass.Green.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f))
                                .clickable(enabled = !selected) { vm.selectNode(c.path) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, color = Glass.Text, fontSize = 14.sp)
                                Text(c.path, color = Glass.Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (selected) Text("In use", color = Glass.Green, fontSize = 12.sp)
                        }
                    }
                }
                SwitchRow(
                    title = "Dual-cell battery",
                    subtitle = "Doubles the reported voltage on phones with two cells in series (many 100W+ models).",
                    checked = s.dualCell,
                    onCheckedChange = vm::setDualCell,
                    accent = Glass.Blue,
                )
                Text("Current unit", color = Glass.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
                Text("If current looks 1000× off, pick the unit by hand.", color = Glass.Muted, fontSize = 13.sp)
                Segmented(
                    options = listOf(CurrentUnit.AUTO to "Auto", CurrentUnit.MILLIAMPS to "mA", CurrentUnit.MICROAMPS to "µA"),
                    selected = s.currentUnit,
                    onSelect = vm::setCurrentUnit,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("Re-scan nodes", onClick = vm::rescan)
                    if (state.root != RootStatus.GRANTED) GlassButton("Retry root", onClick = vm::retryRoot)
                }
                if (state.log.isNotEmpty()) {
                    Text("Activity", color = Glass.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                    state.log.take(12).forEach {
                        Text(it, color = Glass.Faint, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
                    }
                }
            }
        }
    }
}

/**
 * Copyright, licence and source link: the "Appropriate Legal Notices" that
 * GPL-3.0 section 5(d) and the attribution term in NOTICE require.
 */
@Composable
private fun Footer() {
    val uri = LocalUriHandler.current
    Column(
        Modifier.fillMaxWidth().padding(top = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Bypass Charging by provasish", color = Glass.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(
            "Free software under GPL-3.0 · No warranty",
            color = Glass.Faint,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            "github.com/provasish/Bypass-Charging",
            color = Glass.Blue,
            fontSize = 12.sp,
            modifier = Modifier
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { uri.openUri(SOURCE_URL) }
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private const val SOURCE_URL = "https://github.com/provasish/Bypass-Charging"

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().hairline().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Glass.Muted, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(value, color = Glass.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val bg by animateColorAsState(if (on) Color.White.copy(alpha = 0.22f) else Color.Transparent, label = "seg")
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = Glass.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun GlassButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(text, color = Glass.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RootCard(onRetry: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Root access needed", color = Glass.Text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Bypass charging writes to a kernel switch, which needs root. Grant access in Magisk, KernelSU or APatch, then try again. Live readings below still work without it.",
            color = Glass.Muted,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        GlassButton("Try again", onClick = onRetry)
    }
}

@Composable
private fun Toast(message: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    // Keep showing the last text while the toast animates out.
    val last = remember { arrayOf("") }
    if (message != null) last[0] = message
    LaunchedEffect(message) {
        if (message != null) {
            delay(3500)
            onDismiss()
        }
    }
    AnimatedVisibility(
        visible = message != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier.navigationBarsPadding().padding(16.dp),
    ) {
        GlassCard(shape = RoundedCornerShape(20.dp), contentPadding = 14.dp) {
            Text(message ?: last[0], color = Glass.Text, fontSize = 14.sp)
        }
    }
}

private fun fmtW(w: Double) = String.format(Locale.US, "%.1f W", w)

/** Hours to move [percent] of [capacityMah] at [currentMa], or null if unknowable. */
private fun estimateHours(capacityMah: Int?, percent: Int, currentMa: Double): Double? {
    if (capacityMah == null || capacityMah <= 0 || abs(currentMa) < 50 || percent <= 0) return null
    val h = capacityMah * percent / 100.0 / abs(currentMa)
    return h.takeIf { it < 72 }
}

private fun fmtDuration(hours: Double): String {
    val mins = (hours * 60).toInt().coerceAtLeast(1)
    return if (mins < 60) "${mins}m" else "${mins / 60}h ${mins % 60}m"
}

/** The name the user sees in Settings (e.g. "realme GT Neo 3"), not the codename. */
private fun deviceName(context: android.content.Context): String {
    val named = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
    if (!named.isNullOrBlank()) return named
    return "${Build.MANUFACTURER.replaceFirstChar { it.titlecase(Locale.US) }} ${Build.MODEL}"
}
private fun fmtMa(ma: Double) = String.format(Locale.US, "%.0f mA", abs(ma))

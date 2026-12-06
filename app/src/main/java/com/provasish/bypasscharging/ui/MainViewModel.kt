// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.provasish.bypasscharging.core.BatteryInfo
import com.provasish.bypasscharging.core.BypassController
import com.provasish.bypasscharging.core.ControlNode
import com.provasish.bypasscharging.core.CurrentUnit
import com.provasish.bypasscharging.core.ForegroundApp
import com.provasish.bypasscharging.core.Log
import com.provasish.bypasscharging.core.Prefs
import com.provasish.bypasscharging.core.RootShell
import com.provasish.bypasscharging.core.Settings
import com.provasish.bypasscharging.core.Telemetry
import com.provasish.bypasscharging.core.TelemetryReader
import com.provasish.bypasscharging.service.BypassService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class RootStatus { CHECKING, GRANTED, DENIED }

data class AppEntry(val pkg: String, val label: String)

data class UiState(
    val root: RootStatus = RootStatus.CHECKING,
    val scanning: Boolean = true,
    val node: String? = null,
    val candidates: List<ControlNode> = emptyList(),
    val bypassOn: Boolean = false,
    val toggling: Boolean = false,
    val telemetry: Telemetry? = null,
    val power: List<Float> = emptyList(),
    val current: List<Float> = emptyList(),
    val voltage: List<Float> = emptyList(),
    val temp: List<Float> = emptyList(),
    val battery: BatteryInfo? = null,
    val settings: Settings = Settings(),
    val log: List<String> = emptyList(),
    val message: String? = null,
    val apps: List<AppEntry> = emptyList(),
    val loadingApps: Boolean = false,
    val usageAccess: Boolean = false,
) {
    val ready: Boolean get() = root == RootStatus.GRANTED && node != null
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application = app
    private val prefs = Prefs(app)
    private val _state = MutableStateFlow(UiState(settings = prefs.snapshot()))
    val state: StateFlow<UiState> = _state.asStateFlow()

    // Serialises root work so a toggle never interleaves with a poll.
    private val rootLock = Mutex()
    private var tick = 0

    init {
        viewModelScope.launch { setup(forceScan = false) }
    }

    private suspend fun setup(forceScan: Boolean) {
        _state.update { it.copy(scanning = true, root = if (it.root == RootStatus.DENIED) RootStatus.CHECKING else it.root) }
        val result = withContext(Dispatchers.IO) {
            rootLock.withLock {
                if (!RootShell.isRooted()) return@withLock null
                val candidates = BypassController.scan()
                val node = BypassController.resolve(prefs, forceScan)
                val on = BypassController.isOn(prefs) == true
                val info = TelemetryReader.readBatteryInfo()
                Setup(candidates, node, on, info)
            }
        }
        if (result == null) {
            Log.add("Root access denied or unavailable")
            _state.update { it.copy(root = RootStatus.DENIED, scanning = false, log = Log.recent()) }
            return
        }
        Log.add(result.node?.let { "Using ${it.substringAfterLast('/')}" } ?: "No charging control node found")
        _state.update {
            it.copy(
                root = RootStatus.GRANTED,
                scanning = false,
                candidates = result.candidates,
                node = result.node,
                bypassOn = result.on,
                battery = result.info,
                log = Log.recent(),
            )
        }
        withContext(Dispatchers.IO) { BypassService.sync(ctx, result.on) }
    }

    private class Setup(val candidates: List<ControlNode>, val node: String?, val on: Boolean, val info: BatteryInfo)

    /** Polls telemetry about once a second while the UI is visible. */
    suspend fun pollWhileVisible() {
        while (true) {
            refresh()
            delay(1000)
        }
    }

    private suspend fun refresh() {
        val s = _state.value
        val rooted = s.root == RootStatus.GRANTED
        val (t, on) = withContext(Dispatchers.IO) {
            rootLock.withLock {
                val t = TelemetryReader.read(ctx, prefs, rooted)
                val on = if (rooted && s.node != null && !s.toggling) BypassController.isOn(prefs) else null
                t to on
            }
        }
        tick++
        val info = if (rooted && tick % 30 == 0) withContext(Dispatchers.IO) {
            rootLock.withLock { TelemetryReader.readBatteryInfo() }
        } else null

        _state.update {
            it.copy(
                telemetry = t,
                bypassOn = if (it.toggling) it.bypassOn else on ?: it.bypassOn,
                power = it.power.push(t.powerW.toFloat()),
                current = it.current.push(t.currentMa.toFloat()),
                voltage = it.voltage.push(t.voltageV.toFloat()),
                temp = it.temp.push(t.tempC.toFloat()),
                battery = info ?: it.battery,
                log = Log.recent(),
                usageAccess = ForegroundApp.hasAccess(ctx),
            )
        }
    }

    private fun List<Float>.push(v: Float): List<Float> = (this + v).takeLast(HISTORY)

    fun toggleBypass() {
        val s = _state.value
        if (s.toggling || !s.ready) return
        val target = !s.bypassOn
        _state.update { it.copy(toggling = true, bypassOn = target) }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                rootLock.withLock {
                    val ok = BypassController.set(prefs, target)
                    // A manual toggle always wins over the charge limit and app rules.
                    prefs.clearEngagement()
                    ok
                }
            }
            _state.update {
                it.copy(
                    toggling = false,
                    bypassOn = if (ok) target else !target,
                    message = if (ok) null else "The kernel rejected the change. Try another control node in Device.",
                    log = Log.recent(),
                )
            }
            withContext(Dispatchers.IO) { BypassService.sync(ctx, _state.value.bypassOn) }
        }
    }

    fun setAutoOff(v: Boolean) = updateSetting { prefs.autoOffOnUnplug = v }
    fun setLimit(v: Int) = updateSetting { prefs.limitPercent = v }

    /**
     * Enabling or disabling the limit also updates bypass now, not on the next
     * battery tick: turning the limit off must stop the bypass it started.
     */
    fun setLimitEnabled(enabled: Boolean) {
        prefs.limitEnabled = enabled
        _state.update { it.copy(settings = prefs.snapshot()) }
        viewModelScope.launch {
            val on = withContext(Dispatchers.IO) {
                rootLock.withLock {
                    var on = _state.value.bypassOn
                    if (!enabled && prefs.limitEngaged) {
                        if (prefs.appEngaged) {
                            // The app rule still wants bypass; only forget ours.
                            prefs.limitEngaged = false
                        } else if (BypassController.set(prefs, false)) {
                            prefs.limitEngaged = false
                            on = false
                        }
                    }
                    on
                }
            }
            _state.update { it.copy(bypassOn = on, log = Log.recent()) }
            // Ask the watcher to evaluate the current node state: it starts only
            // transiently when settings are armed, and stays alive only while
            // bypass is actually on (see Automation.needsWatcher).
            withContext(Dispatchers.IO) { BypassService.sync(ctx, null) }
        }
    }
    fun setDualCell(v: Boolean) = updateSetting { prefs.dualCell = v }
    fun setCurrentUnit(v: CurrentUnit) = updateSetting { prefs.currentUnit = v }

    fun selectNode(path: String) {
        prefs.nodeOverride = path
        _state.update { it.copy(settings = prefs.snapshot()) }
        viewModelScope.launch { setup(forceScan = false) }
    }

    fun rescan() {
        prefs.nodeOverride = null
        _state.update { it.copy(settings = prefs.snapshot()) }
        viewModelScope.launch { setup(forceScan = true) }
    }

    fun retryRoot() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { RootShell.close() }
            setup(forceScan = false)
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    /** Loads launchable apps for the picker (once per screen session). */
    fun loadApps() {
        if (_state.value.apps.isNotEmpty() || _state.value.loadingApps) return
        _state.update { it.copy(loadingApps = true) }
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = ctx.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(launcher, 0)
                    .asSequence()
                    .map { it.activityInfo.packageName }
                    .filter { it != ctx.packageName }
                    .distinct()
                    .mapNotNull { pkg ->
                        runCatching {
                            AppEntry(pkg, pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString())
                        }.getOrNull()
                    }
                    .sortedBy { it.label.lowercase() }
                    .toList()
            }
            _state.update { it.copy(apps = apps, loadingApps = false) }
        }
    }

    fun setAppSelected(pkg: String, selected: Boolean) {
        val current = prefs.autoApps
        prefs.autoApps = if (selected) current + pkg else current - pkg
        _state.update { it.copy(settings = prefs.snapshot()) }
        viewModelScope.launch {
            val on = withContext(Dispatchers.IO) {
                rootLock.withLock {
                    if (selected && !ForegroundApp.hasAccess(ctx) && _state.value.root == RootStatus.GRANTED) {
                        ForegroundApp.grantWithRoot(ctx)
                    }
                    var on = _state.value.bypassOn
                    // Removing the app that opened the door should close it now,
                    // even if that app is still on screen.
                    val triggerRemoved = !selected && prefs.appEngaged &&
                        (prefs.appEngagedPkg == pkg || prefs.autoApps.isEmpty())
                    if (triggerRemoved) {
                        if (prefs.limitEngaged) {
                            // The charge limit still wants bypass; only forget the app rule.
                            prefs.clearAppEngagement()
                        } else if (BypassController.set(prefs, false)) {
                            prefs.clearAppEngagement()
                            on = false
                        }
                    }
                    ForegroundApp.reset()
                    on
                }
            }
            _state.update { it.copy(bypassOn = on, usageAccess = ForegroundApp.hasAccess(ctx), log = Log.recent()) }
            withContext(Dispatchers.IO) { BypassService.sync(ctx, on) }
        }
    }

    /** Tries root first; returns false if the user must grant it in Settings. */
    suspend fun grantUsageAccess(): Boolean {
        val ok = withContext(Dispatchers.IO) {
            if (_state.value.root == RootStatus.GRANTED) rootLock.withLock { ForegroundApp.grantWithRoot(ctx) }
            else ForegroundApp.hasAccess(ctx)
        }
        _state.update { it.copy(usageAccess = ok, log = Log.recent()) }
        return ok
    }

    private fun updateSetting(block: () -> Unit) {
        block()
        _state.update { it.copy(settings = prefs.snapshot()) }
        viewModelScope.launch(Dispatchers.IO) {
            // Re-run the rules right away (e.g. the limit was just lowered).
            BypassService.sync(ctx, _state.value.bypassOn)
        }
    }

    companion object {
        const val HISTORY = 60
    }
}

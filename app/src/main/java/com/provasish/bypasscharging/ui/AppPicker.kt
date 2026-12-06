// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.LruCache
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Decoded launcher icons, shared by the picker and the automation row. */
private object IconCache {
    val cache = LruCache<String, ImageBitmap>(160)

    fun load(context: Context, pkg: String): ImageBitmap? {
        cache.get(pkg)?.let { return it }
        return runCatching {
            context.packageManager.getApplicationIcon(pkg).toBitmap(128, 128).asImageBitmap()
        }.getOrNull()?.also { cache.put(pkg, it) }
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(IconCache.cache.get(pkg), pkg) {
        if (value == null) value = withContext(Dispatchers.IO) { IconCache.load(context, pkg) }
    }
    val shape = RoundedCornerShape(size * 0.26f)
    val bmp = icon
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = modifier.size(size).clip(shape))
    } else {
        Box(modifier.size(size).clip(shape).background(Color.White.copy(alpha = 0.08f)))
    }
}

/**
 * Full-screen sheet for choosing the apps that trigger bypass.
 *
 * It paints its own opaque backdrop (the mesh gradient under a frosted dark
 * layer) instead of a live blur: a screen-sized blur inside an animating
 * layer rendered translucent and offset, letting the main screen show
 * through. Its inner cards use the translucent fallback for the same reason.
 */
@Composable
fun AppPicker(state: UiState, vm: MainViewModel, mode: Mode, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    // Also covers the sheet being restored after the process was killed.
    LaunchedEffect(Unit) { vm.loadApps() }
    var query by remember { mutableStateOf("") }
    val selected = state.settings.autoApps
    // Selected apps first, then alphabetical; order frozen while the sheet is
    // open so rows don't jump around as you tick them.
    val ordered = remember(state.apps) {
        val (on, off) = state.apps.partition { it.pkg in selected }
        on + off
    }
    val shown = remember(ordered, query) {
        val q = query.trim()
        if (q.isEmpty()) ordered
        else ordered.filter { it.label.contains(q, ignoreCase = true) || it.pkg.contains(q, ignoreCase = true) }
    }
    Box(
        Modifier
            .fillMaxSize()
            // Swallow taps so they don't reach the screen underneath.
            .clickable(interactionSource = null, indication = null) {},
    ) {
        AuroraBackground(mode, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Glass.Base.copy(alpha = 0.72f)))
        CompositionLocalProvider(LocalHaze provides null) {
            PickerContent(state, vm, onClose, query, { query = it }, selected, shown)
        }
    }
}

@Composable
private fun PickerContent(
    state: UiState,
    vm: MainViewModel,
    onClose: () -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    selected: Set<String>,
    shown: List<AppEntry>,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            // With edge-to-edge the window no longer shrinks for the keyboard;
            // keep the end of the app list above it.
            .imePadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Choose apps", color = Glass.Text, fontSize = 28.sp, fontWeight = FontWeight.Medium, modifier = Modifier.semantics { heading() })
                Text(
                    if (selected.isEmpty()) "None selected" else "${selected.size} selected",
                    color = Glass.Muted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            // Primary action on dark: off-white from the ramp with dark text.
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Glass.Text)
                    .clickable(role = Role.Button, onClick = onClose)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Done", color = Glass.Base, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }

        Text(
            "Bypass turns on when one of these apps opens with the charger connected, and back off when you leave it",
            color = Glass.Muted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
        )

        if (!state.usageAccess) {
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(16.dp), contentPadding = 16.dp) {
                StatusLed("Usage access needed", Glass.Amber)
                Text(
                    "Lets the app see which app is on screen. Nothing leaves your phone.",
                    color = Glass.Muted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
                Box(
                    Modifier
                        .glassChip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) {
                            scope.launch {
                                if (!vm.grantUsageAccess()) {
                                    context.startActivity(
                                        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        }
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Grant access", color = Glass.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Search field.
        Box(
            Modifier
                .fillMaxWidth()
                .glassChip(RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = TextStyle(color = Glass.Text, fontSize = 15.sp, fontFamily = AppFont),
                cursorBrush = SolidColor(Glass.Text),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search apps" },
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Search", color = Glass.Faint, fontSize = 15.sp)
                    inner()
                },
            )
        }

        if (state.loadingApps) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Glass.Muted, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
            ) {
                items(shown, key = { it.pkg }) { app ->
                    val on = app.pkg in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) Glass.Raised else Color.Transparent)
                            // One control per row: the row toggles, the switch only shows it.
                            .toggleable(value = on, role = Role.Switch) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                vm.setAppSelected(app.pkg, it)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.pkg, 40.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(app.label, color = Glass.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.pkg, color = Glass.Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        GlassSwitch(checked = on, onCheckedChange = null, width = 48.dp, height = 28.dp)
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            "No apps match “$query”",
                            color = Glass.Muted,
                            fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                        )
                    }
                }
            }
        }
    }
}

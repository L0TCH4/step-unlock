package app.stepunlock

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay

object Pal {
    val Bg = Color(0xFF0B0F14)
    val Surface = Color(0xFF141A22)
    val Surface2 = Color(0xFF1E2733)
    val Accent = Color(0xFF5EEAD4)
    val Accent2 = Color(0xFF60A5FA)
    val Warn = Color(0xFFFBBF24)
    val Text = Color(0xFFE6EDF3)
    val Sub = Color(0xFF8B98A9)
}

@Composable
fun StepUnlockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Accent, onPrimary = Color(0xFF04201C),
            secondary = Pal.Accent2, background = Pal.Bg, onBackground = Pal.Text,
            surface = Pal.Surface, onSurface = Pal.Text,
            surfaceVariant = Pal.Surface2, onSurfaceVariant = Pal.Sub,
            error = Color(0xFFF87171),
        ),
        content = content,
    )
}

class Actions(
    val health: () -> Unit, val usage: () -> Unit, val overlay: () -> Unit, val vpn: () -> Unit,
    val notif: () -> Unit, val vpnSettings: () -> Unit, val appSettings: () -> Unit,
)

@Composable
fun StepUnlockApp(resumeTick: Int, a: Actions) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    var healthOk by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    LaunchedEffect(resumeTick) {
        healthOk = try { StepRepository.hasPermission(ctx) } catch (e: Exception) { false }
    }

    val checks = remember(tick, resumeTick, healthOk) {
        SetupState(healthOk, Perms.usage(ctx), Perms.overlay(ctx), DnsVpnService.running, Perms.notifications(ctx))
    }

    Scaffold(
        containerColor = Pal.Bg,
        bottomBar = {
            NavigationBar(containerColor = Pal.Surface) {
                val items = listOf("Home" to "🏠", "Blocklist" to "🚫", "Setup" to "⚙️")
                items.forEachIndexed { i, (label, emoji) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Text(emoji, fontSize = 20.sp) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Pal.Surface2, selectedTextColor = Pal.Accent, unselectedTextColor = Pal.Sub,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            @Suppress("UNUSED_VARIABLE") val observeTick = tick
            when (tab) {
                0 -> HomeScreen(
                    steps = Wallet.steps(ctx), balance = Wallet.balanceSec(ctx),
                    running = Wallet.isRunning(ctx), full = Wallet.isFull(ctx), next = Wallet.stepsToNext(ctx),
                    missing = checks.missing(), onSetup = { tab = 2 },
                    onToggle = {
                        if (Wallet.isRunning(ctx)) Wallet.stop(ctx)
                        else if (Wallet.start(ctx) && !GuardService.running) {
                            ctx.startForegroundService(Intent(ctx, GuardService::class.java))
                        }
                        tick++
                    },
                )
                1 -> BlocklistScreen(ctx, version) { version++ }
                else -> SetupScreen(checks, a)
            }
        }
    }
}

class SetupState(val health: Boolean, val usage: Boolean, val overlay: Boolean, val vpn: Boolean, val notif: Boolean) {
    fun missing() = listOf(health, usage, overlay, vpn, notif).count { !it }
}

// ---------------- shared pieces ----------------

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val base = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Pal.Surface)
    val m = if (onClick != null) base.clickable(onClick = onClick) else base
    Column(m.padding(20.dp), content = content)
}

@Composable
fun Chip(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Screen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
fun Header(title: String, sub: String) {
    Column(Modifier.padding(top = 8.dp)) {
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
        Text(sub, fontSize = 14.sp, color = Pal.Sub)
    }
}

// ---------------- Home ----------------

@Composable
fun BalanceRing(seconds: Int, running: Boolean) {
    val frac = (seconds / Config.MAX_BALANCE_SECONDS.toFloat()).coerceIn(0f, 1f)
    val anim by animateFloatAsState(frac, animationSpec = tween(600), label = "ring")
    val colors = if (running) listOf(Pal.Accent2, Pal.Accent, Pal.Accent2) else listOf(Pal.Sub, Pal.Sub)
    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val stroke = Stroke(width = 26.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color = Pal.Surface2, startAngle = -90f, sweepAngle = 360f, useCenter = false, style = stroke)
            if (anim > 0.001f) {
                drawArc(
                    brush = Brush.sweepGradient(colors),
                    startAngle = -90f, sweepAngle = 360f * anim, useCenter = false, style = stroke,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("%d:%02d".format(seconds / 60, seconds % 60), fontSize = 56.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
            Text(if (running) "counting down" else "saved", fontSize = 14.sp, color = if (running) Pal.Accent else Pal.Sub)
        }
    }
}

@Composable
fun HomeScreen(
    steps: Int, balance: Int, running: Boolean, full: Boolean, next: Int,
    missing: Int, onSetup: () -> Unit, onToggle: () -> Unit,
) {
    Screen {
        Header("StepUnlock", "Walk to scroll.")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { BalanceRing(balance, running) }

        val btnMod = Modifier.fillMaxWidth().height(60.dp)
        val btnShape = RoundedCornerShape(20.dp)
        if (running) {
            Button(
                onClick = onToggle, modifier = btnMod, shape = btnShape,
                colors = ButtonDefaults.buttonColors(containerColor = Pal.Surface2, contentColor = Pal.Text),
            ) { Text("Stop", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
        } else {
            Button(onClick = onToggle, modifier = btnMod, shape = btnShape, enabled = balance > 0) {
                Text(if (balance > 0) "Start" else "Walk to earn time", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            if (running) "Blocked apps and sites are open while the timer runs."
            else "Blocked apps and sites are locked until you press Start.",
            color = Pal.Sub, fontSize = 13.sp,
        )

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Steps today", color = Pal.Sub, fontSize = 13.sp)
                    Text("%,d".format(steps), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Pal.Text)
                }
                Chip(if (full) "Full" else "Max ${Config.MAX_BALANCE_SECONDS / 60} min", if (full) Pal.Warn else Pal.Accent)
            }
            Spacer(Modifier.height(14.dp))
            if (full) {
                Text("Balance is full. Extra steps are wasted until you spend some.", color = Pal.Warn, fontSize = 13.sp)
            } else {
                LinearProgressIndicator(
                    progress = { (steps % Config.STEPS_PER_BLOCK) / Config.STEPS_PER_BLOCK.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                    color = Pal.Accent, trackColor = Pal.Surface2,
                )
                Spacer(Modifier.height(8.dp))
                Text("$next steps to +${Config.SECONDS_PER_BLOCK / 60} min", color = Pal.Sub, fontSize = 13.sp)
            }
        }

        if (missing > 0) {
            Panel(onClick = onSetup) {
                Text("Finish setup", fontWeight = FontWeight.SemiBold, color = Pal.Warn)
                Text("$missing step${if (missing > 1) "s" else ""} left before blocking works. Tap to continue.", color = Pal.Sub, fontSize = 13.sp)
            }
        }
    }
}

// ---------------- Blocklist ----------------

fun appLabel(ctx: Context, pkg: String): String = try {
    val pm = ctx.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) { pkg }

@Composable
fun AppIcon(pkg: String, label: String) {
    val ctx = LocalContext.current
    val bmp = remember(pkg) {
        try { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() } catch (e: Exception) { null }
    }
    if (bmp != null) {
        Image(bmp, contentDescription = null, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
    } else {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Pal.Surface2), contentAlignment = Alignment.Center) {
            Text(label.take(1).uppercase(), color = Pal.Sub, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun TargetRow(
    leading: @Composable () -> Unit, title: String, subtitle: String?,
    pending: Boolean, onRemove: () -> Unit, onUndo: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Pal.Text, fontWeight = FontWeight.Medium, maxLines = 1)
            if (pending) Text("Unblocks tomorrow", color = Pal.Warn, fontSize = 12.sp)
            else if (subtitle != null) Text(subtitle, color = Pal.Sub, fontSize = 12.sp, maxLines = 1)
        }
        if (pending) TextButton(onClick = onUndo) { Text("Undo") }
        else TextButton(onClick = onRemove) { Text("Remove", color = Pal.Sub) }
    }
}

@Composable
fun BlocklistScreen(ctx: Context, version: Int, onChange: () -> Unit) {
    val apps = remember(version) { Targets.apps(ctx).sortedBy { appLabel(ctx, it).lowercase() } }
    val domains = remember(version) { Targets.domains(ctx) }
    val pendingApps = remember(version) { Targets.pendingApps(ctx) }
    val pendingDomains = remember(version) { Targets.pendingDomains(ctx) }

    var showAdd by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // (isApp, item)
    var domainText by remember { mutableStateOf("") }
    var domainError by remember { mutableStateOf(false) }

    Screen {
        Header("Blocklist", "Adding is instant. Removing takes effect tomorrow.")

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Apps", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Pal.Text)
                TextButton(onClick = { showAdd = true }) { Text("+ Add app") }
            }
            if (apps.isEmpty()) Text("No apps blocked.", color = Pal.Sub)
            apps.forEach { pkg ->
                val label = appLabel(ctx, pkg)
                TargetRow(
                    leading = { AppIcon(pkg, label) }, title = label, subtitle = if (label == pkg) null else pkg,
                    pending = pkg in pendingApps,
                    onRemove = { confirm = true to pkg },
                    onUndo = { Targets.cancelRemoveApp(ctx, pkg); onChange() },
                )
            }
        }

        Panel {
            Text("Websites", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Pal.Text)
            Text("Subdomains are included (m.youtube.com for youtube.com).", color = Pal.Sub, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = domainText, onValueChange = { domainText = it; domainError = false },
                    modifier = Modifier.weight(1f), singleLine = true, isError = domainError,
                    placeholder = { Text("example.com") }, shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    val d = Targets.normalizeDomain(domainText)
                    if (d == null) domainError = true
                    else { Targets.addDomain(ctx, d); domainText = ""; onChange() }
                }, shape = RoundedCornerShape(14.dp)) { Text("Add") }
            }
            Spacer(Modifier.height(8.dp))
            domains.forEach { d ->
                TargetRow(
                    leading = {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(Pal.Surface2), contentAlignment = Alignment.Center) { Text("🌐") }
                    },
                    title = d, subtitle = null, pending = d in pendingDomains,
                    onRemove = { confirm = false to d },
                    onUndo = { Targets.cancelRemoveDomain(ctx, d); onChange() },
                )
            }
        }
    }

    if (showAdd) {
        AddAppDialog(ctx, existing = apps.toSet(), onPick = { Targets.addApp(ctx, it); showAdd = false; onChange() }, onDismiss = { showAdd = false })
    }
    confirm?.let { (isApp, item) ->
        val name = if (isApp) appLabel(ctx, item) else item
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = Pal.Surface,
            title = { Text("Unblock $name?") },
            text = { Text("It stays blocked until tomorrow, then it is removed.") },
            confirmButton = {
                TextButton(onClick = {
                    if (isApp) Targets.requestRemoveApp(ctx, item) else Targets.requestRemoveDomain(ctx, item)
                    confirm = null; onChange()
                }) { Text("Unblock tomorrow") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Keep blocking") } },
        )
    }
}

@Suppress("DEPRECATION")
@Composable
fun AddAppDialog(ctx: Context, existing: Set<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val all = remember {
        val pm = ctx.packageManager
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != ctx.packageName }
            .sortedBy { it.second.lowercase() }
    }
    var query by remember { mutableStateOf("") }
    val shown = all.filter { it.second.contains(query, ignoreCase = true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Pal.Surface,
        title = { Text("Add app") },
        text = {
            Column {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(360.dp)) {
                    items(shown, key = { it.first }) { (pkg, label) ->
                        val already = pkg in existing
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !already) { onPick(pkg) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AppIcon(pkg, label)
                            Spacer(Modifier.width(12.dp))
                            Text(label, Modifier.weight(1f), color = if (already) Pal.Sub else Pal.Text, maxLines = 1)
                            if (already) Chip("Blocked", Pal.Accent)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---------------- Setup ----------------

@Composable
fun StepRow(n: Int, title: String, desc: String, done: Boolean, action: String, onClick: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(if (done) Pal.Accent else Pal.Surface2),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (done) "✓" else "$n", color = if (done) Color(0xFF04201C) else Pal.Sub, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Pal.Text, fontWeight = FontWeight.SemiBold)
                Text(desc, color = Pal.Sub, fontSize = 13.sp)
            }
        }
        if (!done) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onClick, shape = RoundedCornerShape(14.dp)) { Text(action) }
        }
    }
}

@Composable
fun SetupScreen(s: SetupState, a: Actions) {
    Screen {
        Header("Setup", if (s.missing() == 0) "All set. You're ready to walk." else "${s.missing()} left to do.")
        StepRow(1, "Step data", "Read your steps from Health Connect (manual entries are ignored).", s.health, "Allow Health Connect", a.health)
        StepRow(2, "Usage access", "Lets StepUnlock see which app is in front. It never reads screen content.", s.usage, "Open settings", a.usage)
        StepRow(3, "Display over other apps", "Shows the lock screen when the timer is stopped or out of time.", s.overlay, "Open settings", a.overlay)
        StepRow(4, "Website blocking (VPN)", "A local DNS-only VPN blocks sites in any browser. Nothing leaves your phone except DNS lookups.", s.vpn, "Start VPN", a.vpn)
        StepRow(5, "Notifications", "Android needs a notification for the background service.", s.notif, "Allow", a.notif)

        Panel {
            Text("Keep it running", fontWeight = FontWeight.SemiBold, color = Pal.Text)
            Text("Set battery to Unrestricted, and turn on Always-on VPN so blocking survives reboots.", color = Pal.Sub, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = a.appSettings, shape = RoundedCornerShape(14.dp)) { Text("App settings") }
                OutlinedButton(onClick = a.vpnSettings, shape = RoundedCornerShape(14.dp)) { Text("VPN settings") }
            }
        }
    }
}

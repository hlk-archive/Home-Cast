/*
 * Home Cast (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.litecast.tv

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.jqssun.airplay.Prefs
import io.github.jqssun.airplay.R
import io.github.jqssun.airplay.get
import io.github.jqssun.airplay.observe
import io.github.jqssun.airplay.service.AirPlayService
import io.github.litecast.AppLanguage
import io.github.litecast.LiteCast
import io.github.litecast.diagnostics.LanIpSelector
import io.github.litecast.diagnostics.QrCode
import io.github.litecast.transfer.FileTransferServer
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun HubCard(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    description: String,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(width * .021f)
    var focused by remember { mutableStateOf(false) }
    Column(modifier.height(height * .43f)
        .glass(shape, focused = focused, strong = true)
        .tvClickable(onClick = onClick) { focused = it }
        .padding(width * .019f)) {
        Box(Modifier.size(width * .057f).glass(RoundedCornerShape(width * .014f), strong = true, tint = Tv.Brand),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(width * .031f), tint = Tv.Brand)
        }
        Spacer(Modifier.height(width * .010f))
        Text(title, style = Tv.Title.copy(fontSize = (width.value * .023f).sp), maxLines = 2)
        Spacer(Modifier.height(width * .006f))
        Text(description, style = Tv.Body.copy(fontSize = (width.value * .015f).sp,
            lineHeight = (width.value * .020f).sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        Icon(Icons.Rounded.ArrowForward, contentDescription = null,
            tint = Tv.Brand, modifier = Modifier.align(Alignment.End).size(width * .022f))
    }
}

@Composable
private fun HubPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val backFocus = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        TechBackdrop()
        val shape = RoundedCornerShape(20.dp)
        Column(Modifier.width(maxWidth * .82f).height(maxHeight * .90f)
            .glass(shape, strong = true)
            .padding(horizontal = maxWidth * .027f, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = Tv.Title, modifier = Modifier.weight(1f))
                PillButton(stringResource(R.string.hc_back), TvSymbols.Back,
                    modifier = Modifier.focusRequester(backFocus), onClick = onBack)
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
    LaunchedEffect(Unit) { runCatching { backFocus.requestFocus() } }
}

@Composable
internal fun CastSetupScreen(svc: AirPlayService?, computer: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE) }
    val name by remember { prefs.observe { this[Prefs.SERVER_NAME] } }.collectAsState(prefs[Prefs.SERVER_NAME])
    val receiver by remember { prefs.observe { getBoolean(LiteCast.PREF_RECEIVER_ENABLED, true) } }
        .collectAsState(prefs.getBoolean(LiteCast.PREF_RECEIVER_ENABLED, true))
    val dlna by remember { prefs.observe { getBoolean(LiteCast.PREF_DLNA_ENABLED, true) } }.collectAsState(true)
    val mirroring by remember { prefs.observe { this[Prefs.ADVERTISE_MIRRORING] } }.collectAsState(prefs[Prefs.ADVERTISE_MIRRORING])
    val state = svc?.serverState.collectOr(AirPlayService.ServerState.STOPPED)
    fun toggleReceiver() {
        if (receiver) {
            if (svc != null) svc.stopServer() else prefs.edit { putBoolean(LiteCast.PREF_RECEIVER_ENABLED, false) }
        } else {
            if (svc != null) svc.startServer() else {
                prefs.edit { putBoolean(LiteCast.PREF_RECEIVER_ENABLED, true) }
                ServiceBinding.startReceiver(context)
            }
        }
    }
    val on = stringResource(R.string.lc_on)
    val off = stringResource(R.string.lc_off)
    HubPage(stringResource(if (computer) R.string.lc_hub_computer else R.string.lc_hub_phone), onBack) {
        Text(stringResource(R.string.lc_hub_cast_name, name), style = Tv.Body.copy(color = Tv.Brand))
        if (computer) {
            SettingRow(stringResource(R.string.lc_hub_mac_mirror), stringResource(R.string.lc_hub_mac_mirror_desc),
                if (mirroring && receiver) on else off, mirroring && receiver) {
                val enable = !(mirroring && receiver)
                Prefs.ADVERTISE_MIRRORING.write(prefs, enable)
                if (enable && !receiver) {
                    if (svc != null) svc.startServer() else {
                        prefs.edit { putBoolean(LiteCast.PREF_RECEIVER_ENABLED, true) }
                        ServiceBinding.startReceiver(context)
                    }
                }
            }
            Text(stringResource(R.string.lc_hub_win), style = Tv.Title)
            PillButton(stringResource(R.string.win_start), emphasized = true) {
                context.startActivity(Intent(context,WindowsCast::class.java))
            }
            Text(stringResource(R.string.lc_hub_win_unavailable), style = Tv.Body.copy(color = Tv.TextSecondary))
        } else {
            SettingRow(stringResource(R.string.lc_setting_receiver), stringResource(R.string.lc_setting_receiver_desc),
                if (receiver) on else off, receiver, onClick = ::toggleReceiver)
            SettingRow(stringResource(R.string.lc_setting_dlna), stringResource(R.string.lc_setting_dlna_desc),
                if (dlna) on else off, dlna) {
                svc?.setDlnaEnabled(!dlna) ?: prefs.edit { putBoolean(LiteCast.PREF_DLNA_ENABLED, !dlna) }
            }
            Text(stringResource(R.string.lc_card_apple_title), style = Tv.Title)
            Text(stringResource(R.string.lc_card_apple_body, name), style = Tv.Body)
            Text(stringResource(R.string.lc_card_apps_title), style = Tv.Title)
            Text(stringResource(R.string.lc_card_apps_body, name), style = Tv.Body)
        }
        Text(stringResource(when (state) {
            AirPlayService.ServerState.RUNNING -> R.string.lc_hub_service_running
            AirPlayService.ServerState.ERROR -> R.string.lc_status_airplay_error
            else -> R.string.lc_status_airplay_off
        }), style = Tv.Caption)
    }
}

private fun fileMediaType(file: File): String? {
    val ext=file.extension.lowercase(java.util.Locale.ROOT)
    return when (ext) {
        "jpg","jpeg","png","gif","webp","heic","heif","bmp","avif","tif","tiff" -> "image/*"
        "mp4","m4v","mov","mkv","avi","wmv","webm","mpg","mpeg","ts","m2ts","3gp","flv","rmvb","vob","mxf" -> "video/*"
        "mp3","wav","aac","m4a","flac","ogg","opus","wma","alac","aiff" -> "audio/*"
        else -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
    }
}

private fun launchFile(context: Context, file: File) {
    if (!file.extension.equals("apk", true)) {
        val mime=fileMediaType(file)
        if(mime?.startsWith("image/")==true || mime?.startsWith("video/")==true || mime?.startsWith("audio/")==true) {
            runCatching {
                context.startActivity(Intent(context, TransferViewerActivity::class.java).putExtra("filename", file.name))
            }.onFailure { Toast.makeText(context, R.string.lc_hub_open_failed, Toast.LENGTH_LONG).show() }
        } else {
            // Non-media files are saved as data. Open only by an explicit TV action.
            runCatching {
                val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",file)
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime ?: "application/octet-stream")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { Toast.makeText(context, R.string.hc_file_saved, Toast.LENGTH_LONG).show() }
        }
        return
    }
    val type = "application/vnd.android.package-archive"
    runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(file.name, uri) })
    }.onFailure { Toast.makeText(context, R.string.lc_hub_open_failed, Toast.LENGTH_LONG).show() }
}

@Composable
internal fun FileTransferScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val directory = remember { File(context.filesDir, "transfers").apply { mkdirs() } }
    fun files(): List<File> = directory.listFiles().orEmpty().filter { it.isFile && !it.name.startsWith(".") }
        .sortedByDescending { it.lastModified() }
    var received by remember { mutableStateOf(files()) }
    var deleting by remember { mutableStateOf<File?>(null) }
    var pendingApk by remember { mutableStateOf<File?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = pendingApk
        pendingApk = null
        if (file != null && (Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls())) {
            launchFile(context, file)
        }
    }
    fun open(file: File) {
        if (file.extension.equals("apk", true) && Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            pendingApk = file
            runCatching {
                permissionLauncher.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            }.onFailure {
                pendingApk = null
                Toast.makeText(context, R.string.lc_hub_install_permission, Toast.LENGTH_LONG).show()
            }
        } else launchFile(context, file)
    }
    val ip by produceState<String?>(null) {
        while (true) {
            val previous = value
            value = withContext(Dispatchers.IO) {
                val stillBound = previous != null && runCatching {
                    java.net.NetworkInterface.getByInetAddress(java.net.InetAddress.getByName(previous)) != null
                }.getOrDefault(false)
                if (stillBound) previous else LanIpSelector.findLanIpv4(context)
            }
            delay(5000)
        }
    }
    var enabled by remember { mutableStateOf(true) }
    var server by remember { mutableStateOf<FileTransferServer?>(null) }
    var failed by remember { mutableStateOf(false) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val chinese = remember { AppLanguage.current(context) == "zh" }
    val receivedAction by rememberUpdatedState<() -> Unit>({ received=files() })
    val openAction by rememberUpdatedState<(File) -> Unit>({ file ->
        val mime=fileMediaType(file)
        if (file.isFile && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            (file.extension.equals("apk",true) || mime?.startsWith("image/")==true ||
                mime?.startsWith("video/")==true || mime?.startsWith("audio/")==true)) open(file)
    })
    DisposableEffect(ip, enabled) {
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val session = if (enabled && !ip.isNullOrBlank()) runCatching {
            FileTransferServer.start(ip!!, directory, chinese,
                onReceived = { handler.post { if (active.get()) receivedAction() } },
                onOpen = { file -> handler.post { if (active.get()) openAction(file) } })
        }.getOrNull() else null
        server = session
        failed = enabled && !ip.isNullOrBlank() && session == null
        onDispose {
            active.set(false)
            session?.close()
            server = null
        }
    }
    val url = server?.url
    val progress by produceState("",server) {
        value = ""
        val active = server ?: return@produceState
        while (true) { value=active.progress; delay(400) }
    }
    DisposableEffect(server) {
        val lock = if (server == null) null else runCatching {
            val manager=context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            manager.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF,"HomeCast:Transfer").apply { acquire() }
        }.getOrNull()
        onDispose { runCatching { lock?.release() } }
    }
    LaunchedEffect(server) {
        val session = server ?: return@LaunchedEffect
        while (!session.idleExpired()) delay(15000)
        enabled = false
    }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view, server) {
        val previous = view.keepScreenOn
        if (server != null) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    val matrix = remember(url) { url?.let { runCatching { QrCode.encode(it) }.getOrNull() } }
    HubPage(stringResource(R.string.lc_hub_files), onBack) {
        val state = when {
            failed -> stringResource(R.string.lc_hub_transfer_failed)
            !enabled -> stringResource(R.string.lc_off)
            ip.isNullOrBlank() -> stringResource(R.string.lc_hub_no_lan)
            url == null -> stringResource(R.string.lc_hub_starting)
            else -> stringResource(R.string.lc_hub_waiting)
        }
        SettingRow(stringResource(R.string.lc_hub_transfer_session), state,
            stringResource(if (enabled) R.string.lc_on else R.string.lc_off), enabled) { enabled = !enabled }
        if (progress.isNotEmpty()) Text(progress,style=Tv.Body.copy(color=Tv.Brand),maxLines=1,overflow=TextOverflow.Ellipsis)
        if (matrix != null && url != null) {
            Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp), strong = true).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(176.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)) {
                    QrCodeCanvas(matrix, Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.lc_hub_scan), style = Tv.Title)
                    Spacer(Modifier.height(8.dp))
                    Text(url, style = Tv.Caption.copy(color = Tv.Brand, fontFamily = FontFamily.Monospace))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.lc_hub_transfer_help), style = Tv.Body)
                    Text(stringResource(R.string.hc_storage_available, android.text.format.Formatter.formatFileSize(context,directory.usableSpace)), style=Tv.Caption)
                }
            }
        }
        Text(stringResource(R.string.lc_hub_received), style = Tv.Title)
        if (received.isEmpty()) Text(stringResource(R.string.lc_hub_none), style = Tv.Caption)
        received.forEach { file ->
            key(file.path) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingRow(file.name, android.text.format.Formatter.formatFileSize(context, file.length()),
                        stringResource(R.string.lc_hub_open), modifier = Modifier.weight(1f)) { open(file) }
                    Spacer(Modifier.width(10.dp))
                    PillButton(stringResource(R.string.hc_delete), emphasized = true) { deleting = file }
                }
            }
        }
    }
    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = Tv.Surface,
            title = { Text(stringResource(R.string.hc_delete_question), style = Tv.Title) },
            text = { Text(file.name, style = Tv.Body) },
            dismissButton = { PillButton(stringResource(R.string.lc_cancel)) { deleting = null } },
            confirmButton = {
                PillButton(stringResource(R.string.hc_delete)) {
                    deleting = null
                    if (file.parentFile == directory && file.isFile && file.delete()) {
                        if (pendingApk == file) pendingApk = null
                    } else Toast.makeText(context, R.string.hc_delete_error, Toast.LENGTH_LONG).show()
                    received = files()
                }
            },
        )
    }
}

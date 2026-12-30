package com.sintonia.iptv.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sintonia.iptv.BuildConfig
import com.sintonia.iptv.data.remote.update.AppUpdateInfo
import com.sintonia.iptv.ui.theme.LocalIsTv
import com.sintonia.iptv.ui.theme.SintoniaColors
import com.sintonia.iptv.update.ApkInstaller
import com.sintonia.iptv.update.AppUpdatePhase
import com.sintonia.iptv.update.AppUpdateUiState
import java.io.File
import java.util.Locale

@Composable
fun UpdateDialog(
    state: AppUpdateUiState,
    onStartDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onSkipVersion: (String) -> Unit,
    onDismiss: () -> Unit,
    onRecheckPermission: () -> Unit
) {
    if (!state.dialogVisible) return

    val phase = state.phase
    val shouldShow = phase is AppUpdatePhase.Available ||
        phase is AppUpdatePhase.Downloading ||
        phase is AppUpdatePhase.Verifying ||
        phase is AppUpdatePhase.NeedsInstallPermission ||
        phase is AppUpdatePhase.ReadyToInstall ||
        (phase is AppUpdatePhase.Error && phase.info != null)

    if (!shouldShow) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTv = LocalIsTv.current
    val primaryFocusRequester = remember { FocusRequester() }
    var installLaunchError by remember(phase) { mutableStateOf<String?>(null) }

    // Automatically re-check permission when returning from Android "Install unknown apps" settings
    DisposableEffect(lifecycleOwner, phase) {
        if (phase !is AppUpdatePhase.NeedsInstallPermission) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRecheckPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Auto-launch Android package installer once verified & permitted
    LaunchedEffect(phase) {
        if (phase is AppUpdatePhase.ReadyToInstall) {
            installLaunchError = launchApkInstaller(context, phase.apkFile)
        }
    }

    val dismissable = phase !is AppUpdatePhase.Verifying

    Dialog(
        onDismissRequest = { if (dismissable) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissable,
            dismissOnClickOutside = phase is AppUpdatePhase.Available || phase is AppUpdatePhase.Error
        )
    ) {
        BackHandler(enabled = dismissable, onBack = onDismiss)
        if (isTv && dismissable) {
            LaunchedEffect(phase::class) { primaryFocusRequester.requestFocus() }
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SintoniaColors.SurfaceGlass,
            border = BorderStroke(1.dp, SintoniaColors.Border)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .widthIn(min = 320.dp, max = 480.dp)
                    .focusGroup()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                when (phase) {
                    is AppUpdatePhase.Available -> {
                        UpdateHeader(
                            icon = Icons.Rounded.SystemUpdate,
                            iconTint = SintoniaColors.Secondary,
                            title = "Nova versão disponível",
                            subtitle = "${phase.info.title} • Instalada: v${BuildConfig.VERSION_NAME}"
                        )
                        if (phase.info.apkSizeBytes > 0L) {
                            Text(
                                text = "Tamanho do download: ${formatBytes(phase.info.apkSizeBytes)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = SintoniaColors.TextSecondary
                            )
                        }
                        if (phase.info.releaseNotes.isNotBlank()) {
                            ReleaseNotesBox(notes = phase.info.releaseNotes)
                        }
                        TvPrimaryButton(
                            label = "Atualizar agora",
                            icon = Icons.Rounded.Download,
                            onClick = { onStartDownload(phase.info) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(primaryFocusRequester)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TvSecondaryButton(
                                label = "Depois",
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            )
                            TvSecondaryButton(
                                label = "Ignorar versão",
                                onClick = { onSkipVersion(phase.info.tagName) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    is AppUpdatePhase.Downloading -> {
                        UpdateHeader(
                            icon = Icons.Rounded.Download,
                            iconTint = SintoniaColors.Secondary,
                            title = "Baixando ${phase.info.tagName}",
                            subtitle = if (phase.totalBytes > 0L) {
                                "${formatBytes(phase.downloadedBytes)} / ${formatBytes(phase.totalBytes)} (${phase.percent}%)"
                            } else {
                                "${formatBytes(phase.downloadedBytes)} baixados…"
                            }
                        )
                        if (phase.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (phase.percent / 100f).coerceIn(0f, 1f) },
                                color = SintoniaColors.Secondary,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            LinearProgressIndicator(
                                color = SintoniaColors.Secondary,
                                trackColor = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                        TvSecondaryButton(
                            label = "Cancelar download",
                            icon = Icons.Rounded.Close,
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(primaryFocusRequester)
                        )
                    }

                    is AppUpdatePhase.Verifying -> {
                        UpdateHeader(
                            icon = Icons.Rounded.Security,
                            iconTint = SintoniaColors.Secondary,
                            title = "Verificando arquivo…",
                            subtitle = "Conferindo o SHA-256 do APK."
                        )
                        LinearProgressIndicator(
                            color = SintoniaColors.Secondary,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }

                    is AppUpdatePhase.NeedsInstallPermission -> {
                        UpdateHeader(
                            icon = Icons.Rounded.Security,
                            iconTint = SintoniaColors.Warning,
                            title = "Permissão necessária",
                            subtitle = "Download concluído (${phase.info.tagName})."
                        )
                        Text(
                            text = "Para concluir a atualização, permita que o Sintonia instale aplicativos desconhecidos nas configurações do Android. Ao voltar para o app, a instalação continuará automaticamente.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary
                        )
                        TvPrimaryButton(
                            label = "Abrir permissões",
                            icon = Icons.Rounded.Security,
                            onClick = {
                                runCatching {
                                    context.startActivity(ApkInstaller.createUnknownSourcesSettingsIntent(context))
                                }.onFailure { err ->
                                    installLaunchError = err.message ?: "Não foi possível abrir as configurações."
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(primaryFocusRequester)
                        )
                        installLaunchError?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = SintoniaColors.LiveRed)
                        }
                        TvSecondaryButton(
                            label = "Cancelar",
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is AppUpdatePhase.ReadyToInstall -> {
                        UpdateHeader(
                            icon = Icons.Rounded.CheckCircle,
                            iconTint = SintoniaColors.Success,
                            title = "Pronto para instalar",
                            subtitle = "${phase.info.title} verificado com sucesso."
                        )
                        Text(
                            text = "Confirme a instalação na janela do Android para atualizar mantendo seus dados.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary
                        )
                        installLaunchError?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = SintoniaColors.LiveRed)
                        }
                        TvPrimaryButton(
                            label = "Instalar agora",
                            icon = Icons.Rounded.SystemUpdate,
                            onClick = {
                                installLaunchError = launchApkInstaller(context, phase.apkFile)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(primaryFocusRequester)
                        )
                        TvSecondaryButton(
                            label = "Fechar",
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is AppUpdatePhase.Error -> {
                        UpdateHeader(
                            icon = Icons.Rounded.ErrorOutline,
                            iconTint = SintoniaColors.LiveRed,
                            title = "Erro na atualização",
                            subtitle = phase.info?.title ?: "Não foi possível concluir"
                        )
                        Text(
                            text = phase.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SintoniaColors.TextSecondary
                        )
                        if (phase.info != null) {
                            TvPrimaryButton(
                                label = "Tentar novamente",
                                icon = Icons.Rounded.Download,
                                onClick = { onStartDownload(phase.info) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(primaryFocusRequester)
                            )
                        }
                        TvSecondaryButton(
                            label = "Fechar",
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (phase.info == null) Modifier.focusRequester(primaryFocusRequester)
                                    else Modifier
                                )
                        )
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(30.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = SintoniaColors.TextSecondary)
        }
    }
}

@Composable
private fun ReleaseNotesBox(notes: String) {
    val readable = remember(notes) { cleanMarkdownForDisplay(notes) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SintoniaColors.SurfaceElevated,
        border = BorderStroke(1.dp, SintoniaColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 170.dp)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                text = "Novidades",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = readable,
                style = MaterialTheme.typography.bodyMedium,
                color = SintoniaColors.TextSecondary
            )
        }
    }
}

private fun launchApkInstaller(context: Context, apkFile: File): String? {
    if (!apkFile.exists()) return "Arquivo APK não encontrado. Tente baixar novamente."
    return runCatching {
        val intent = ApkInstaller.createInstallIntent(context, apkFile)
        context.startActivity(intent)
        null
    }.getOrElse { err ->
        err.message ?: "Não foi possível abrir o instalador do Android."
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale("pt", "BR"), "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale("pt", "BR"), "%.1f MB", mb)
}

private fun cleanMarkdownForDisplay(raw: String): String = raw
    .lines()
    .map { line ->
        line.trim()
            .removePrefix("### ")
            .removePrefix("## ")
            .removePrefix("# ")
            .removePrefix("> ")
            .replace("**", "")
            .replace("`", "")
    }
    .filter { it.isNotBlank() }
    .joinToString("\n")

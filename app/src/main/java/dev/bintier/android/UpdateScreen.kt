package dev.bintier.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/** 检查更新：查 GitHub Latest，有新版本就下载并拉起系统安装器。 */
@Composable
fun UpdateScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val nav = LocalNavController.current
    val vm: UpdateViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()

    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { nav?.popBackStack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.update_back), tint = TextPrimary)
            }
            Text(stringResource(R.string.update_title), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    when (val s = state) {
                        UpdateState.Checking -> {
                            Text(stringResource(R.string.update_checking), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.update_current_version, UpdateChecker.currentVersion()),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }

                        is UpdateState.UpToDate -> {
                            Text(stringResource(R.string.update_up_to_date), style = MaterialTheme.typography.titleMedium, color = OkGreen)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.update_current_v, s.version),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }

                        is UpdateState.Available -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.update_found_new, s.latest.version),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Spacer(Modifier.height(0.dp))
                                Surface(
                                    color = AccentSoft,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.padding(start = 8.dp),
                                ) {
                                    Text(
                                        s.latest.channel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OnAccentSoft,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(
                                    R.string.update_meta,
                                    UpdateChecker.currentVersion(),
                                    s.latest.apk?.let { "${it.size / 1024 / 1024} MB" } ?: stringResource(R.string.update_no_apk),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            if (s.latest.notes.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    s.latest.notes.take(600),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            if (s.latest.apk == null) {
                                Text(
                                    stringResource(R.string.update_page_no_apk),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        runCatching {
                                            ctx.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(s.latest.pageUrl),
                                                ),
                                            )
                                        }.onFailure { EtState.log("打不开发布页") }
                                    },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                ) { Text(stringResource(R.string.update_open_page), style = MaterialTheme.typography.labelLarge) }
                            } else Button(
                                onClick = {
                                    if (state is UpdateState.Downloading) return@Button
                                    val apk = s.latest.apk ?: return@Button
                                    vm.download(apk, s.latest.version)
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) { Text(stringResource(R.string.update_download_install), style = MaterialTheme.typography.labelLarge) }
                        }

                        is UpdateState.Downloading -> {
                            Text(stringResource(R.string.update_downloading, s.percent), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { s.percent / 100f },
                                color = Accent,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        is UpdateState.Ready -> {
                            Text(
                                stringResource(R.string.update_downloaded, s.version),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.update_install_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    runCatching { UpdateChecker.install(ctx, s.file) }
                                        .onFailure { EtState.log("打不开安装器：${it.message}") }
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) { Text(stringResource(R.string.update_install), style = MaterialTheme.typography.labelLarge) }
                        }

                        is UpdateState.Failed -> {
                            Text(stringResource(R.string.update_failed), style = MaterialTheme.typography.titleMedium, color = Danger)
                            Spacer(Modifier.height(8.dp))
                            Text(s.message, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Spacer(Modifier.height(16.dp))
                            TextButton(onClick = { vm.check() }) { Text(stringResource(R.string.update_retry), color = Accent) }
                        }
                    }

                    if (state !is UpdateState.Downloading) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { vm.check() }) {
                            Text(stringResource(R.string.update_recheck), color = Accent, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.update_footer),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                fontFamily = FontFamily.Default,
            )
        }
    }
}
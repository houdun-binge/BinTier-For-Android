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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface UpdateState {
    data object Checking : UpdateState
    data class UpToDate(val version: String) : UpdateState
    data class Available(val latest: UpdateChecker.Latest) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Ready(val file: File, val version: String) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** 检查更新：查 GitHub Latest，有新版本就下载并拉起系统安装器。 */
@Composable
fun UpdateScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Checking) }
    var tick by remember { mutableStateOf(0) }

    LaunchedEffect(tick) {
        state = UpdateState.Checking
        val result = withContext(Dispatchers.IO) { runCatching { UpdateChecker.best() } }
        state = result.fold(
            onSuccess = { list ->
                val newest = list.first()
                if (UpdateChecker.newer(newest.version, UpdateChecker.currentVersion())) {
                    UpdateState.Available(newest)
                } else {
                    UpdateState.UpToDate(UpdateChecker.currentVersion())
                }
            },
            onFailure = { UpdateState.Failed(it.message ?: "网络错误") },
        )
    }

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
            TextButton(onClick = { EtState.showUpdate = false }) {
                Text("←", fontSize = 20.sp, color = TextPrimary)
            }
            Text("检查更新", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(20.dp)) {
                    when (val s = state) {
                        UpdateState.Checking -> {
                            Text("正在检查…", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "当前版本 v${UpdateChecker.currentVersion()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }

                        is UpdateState.UpToDate -> {
                            Text("已是最新版本", style = MaterialTheme.typography.titleMedium, color = OkGreen)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "当前 v${s.version}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }

                        is UpdateState.Available -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "发现新版本 v${s.latest.version}",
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
                                        color = Color(0xFF0B57D0),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "当前 v${UpdateChecker.currentVersion()} · ${s.latest.apk?.let { "${it.size / 1024 / 1024} MB" } ?: "无安装包"}",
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
                                    "这个通道的发布页还没有附带安装包，打开网页手动下载。",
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
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp),
                                ) { Text("打开发布页", style = MaterialTheme.typography.labelLarge) }
                            } else Button(
                                onClick = {
                                    val apk = s.latest.apk ?: return@Button
                                    state = UpdateState.Downloading(0)
                                    Thread {
                                        runCatching {
                                            UpdateChecker.download(ctx, apk) { p ->
                                                state = UpdateState.Downloading(p)
                                            }
                                        }.onSuccess { file ->
                                            state = UpdateState.Ready(file, s.latest.version)
                                        }.onFailure { e ->
                                            state = UpdateState.Failed(e.message ?: "下载失败")
                                        }
                                    }.start()
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) { Text("下载并安装", style = MaterialTheme.typography.labelLarge) }
                        }

                        is UpdateState.Downloading -> {
                            Text("正在下载… ${s.percent}%", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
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
                                "v${s.version} 已下载",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "点安装会打开系统安装器；如果提示「未知来源」，允许 BinTier 安装应用即可。",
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
                                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) { Text("安装", style = MaterialTheme.typography.labelLarge) }
                        }

                        is UpdateState.Failed -> {
                            Text("检查失败", style = MaterialTheme.typography.titleMedium, color = Color(0xFFB3261E))
                            Spacer(Modifier.height(8.dp))
                            Text(s.message, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Spacer(Modifier.height(16.dp))
                            TextButton(onClick = { tick += 1 }) { Text("重试", color = Accent) }
                        }
                    }

                    if (state !is UpdateState.Downloading) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { tick += 1 }) {
                            Text("重新检查", color = Accent, fontSize = 13.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "同时查询 GitHub 与 Gitee 的发布，取版本更高的那条；安装包由同一套签名密钥签名。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                fontFamily = FontFamily.Default,
            )
        }
    }
}

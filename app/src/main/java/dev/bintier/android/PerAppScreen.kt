package dev.bintier.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * 分应用代理：决定哪些 App 的流量进入组网 TUN。
 *
 * 这是桌面端「安全 ACL」在手机上的等价物：桌面管 Windows 防火墙，
 * 手机管的是 VPN 路由边界。
 */
@Composable
fun PerAppScreen(
    modifier: Modifier,
    initialMode: String,
    initialAllowed: Set<String>,
    onPersist: (String, Set<String>) -> Unit,
) {
    val ctx = LocalContext.current
    val nav = LocalNavController.current
    val vm: PerAppViewModel = viewModel()
    val apps = vm.apps
    val loading = vm.loading
    var mode by remember { mutableStateOf(initialMode) }
    var selected by remember { mutableStateOf(initialAllowed) }
    val settingsFailedNotice = stringResource(R.string.per_app_settings_failed)

    // 首次进入页面时加载；旋转重建时 ViewModel 缓存仍在，不重读图标。
    LaunchedEffect(Unit) { vm.ensureLoaded() }
    // 从系统应用设置返回后重读一次：用户可能刚放开读取已安装应用的权限。
    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { vm.reload() }

    fun persist(newMode: String, newSelected: Set<String>) {
        mode = newMode
        selected = newSelected
        onPersist(newMode, newSelected)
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
            IconButton(onClick = { nav?.popBackStack() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.per_app_back), tint = TextPrimary)
            }
            Text(
                stringResource(R.string.per_app_title),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
        }

        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                stringResource(R.string.per_app_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModePill(stringResource(R.string.per_app_mode_all), mode == "all") { persist("all", selected) }
                ModePill(stringResource(R.string.per_app_mode_selected), mode == "selected") { persist("selected", selected) }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.per_app_reconnect_hint),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
        }

        if (loading) {
            Row(
                Modifier.padding(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Accent,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.per_app_loading), style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        } else if (apps.isEmpty()) {
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.per_app_no_apps),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = {
                    runCatching { settingsLauncher.launch(appSettingsIntent(ctx)) }
                        .onFailure { EtState.notice(settingsFailedNotice) }
                },
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Text(stringResource(R.string.per_app_open_settings), color = Accent)
            }
        } else {
            // 全部应用模式下也把列表列出来，只是置灰：用户能先看到可选范围。
            LazyColumn(Modifier.weight(1f).alpha(if (mode == "all") 0.45f else 1f)) {
                items(apps, key = { it.pkg }) { app ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (mode == "all") return@clickable
                                val next = if (app.pkg in selected) selected - app.pkg else selected + app.pkg
                                persist("selected", next)
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (app.icon != null) {
                            Image(
                                app.icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Outlined.Android,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = 12.dp),
                        ) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                            Text(app.pkg, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Checkbox(
                            checked = app.pkg in selected,
                            onCheckedChange = { checked ->
                                if (mode == "all") return@Checkbox
                                val next = if (checked) selected + app.pkg else selected - app.pkg
                                persist("selected", next)
                            },
                            enabled = mode == "selected",
                            colors = CheckboxDefaults.colors(
                                checkedColor = Accent,
                                uncheckedColor = TextSecondary,
                            ),
                        )
                    }
                }
            }
        }
    }
}

private fun appSettingsIntent(ctx: Context): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", ctx.packageName, null),
    )

@Composable
private fun ModePill(text: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (active) Accent else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(50),
        border = if (active) null else androidx.compose.foundation.BorderStroke(1.dp, Divider),
        modifier = Modifier.selectable(
            selected = active,
            role = Role.RadioButton,
            onClick = onClick,
        ),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (active) OnAccent else TextPrimary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

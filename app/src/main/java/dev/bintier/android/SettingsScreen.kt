package dev.bintier.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------- 设置

@Composable
fun SettingsScreen(
    modifier: Modifier,
    themeMode: String,
    language: String,
    perAppMode: String,
    allowedCount: Int,
    logsExpanded: Boolean,
    logs: List<String>,
    onTheme: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onToggleLogs: () -> Unit,
) {
    val logsOpen = logsExpanded
    val nav = LocalNavController.current

    PageScaffoldLazy(modifier, stringResource(R.string.settings_title), null) {
        item {
            SettingsSection(stringResource(R.string.settings_section_appearance), first = true) {
                Text(
                    stringResource(R.string.settings_theme_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(10.dp))
                val modes = listOf(
                    "system" to stringResource(R.string.settings_theme_system),
                    "light" to stringResource(R.string.settings_theme_light),
                    "dark" to stringResource(R.string.settings_theme_dark),
                )
                ChoiceRow(options = modes, selected = themeMode, onSelect = onTheme)
            }
        }

        item {
            SettingsSection(stringResource(R.string.settings_section_language)) {
                val languages = listOf(
                    AppLanguage.ZH to stringResource(R.string.settings_language_zh),
                    AppLanguage.EN to stringResource(R.string.settings_language_en),
                )
                ChoiceRow(
                    options = languages,
                    selected = AppLanguage.normalize(language),
                    onSelect = onLanguage,
                )
            }
        }

        item {
            SettingsSection(stringResource(R.string.settings_section_connection)) {
                SettingRow(
                    title = stringResource(R.string.settings_per_app_title),
                    subtitle = if (perAppMode == "selected") {
                        pluralStringResource(R.plurals.settings_per_app_selected, allowedCount, allowedCount)
                    } else {
                        stringResource(R.string.settings_per_app_all)
                    },
                    onClickLabel = stringResource(R.string.settings_per_app_open),
                ) { nav?.navigatePage(PerAppRoute) }
                HorizontalDivider(color = Divider, modifier = Modifier.padding(vertical = 14.dp))
                InfoRow(
                    stringResource(R.string.settings_auto_reconnect),
                    stringResource(R.string.settings_auto_reconnect_value),
                )
            }
        }

        item {
            SettingsSection(stringResource(R.string.settings_section_core)) {
                InfoRow(
                    stringResource(R.string.settings_core_version),
                    stringResource(R.string.settings_core_version_value),
                )
                HorizontalDivider(color = Divider, modifier = Modifier.padding(vertical = 14.dp))
                InfoRow(
                    stringResource(R.string.settings_run_mode),
                    stringResource(R.string.settings_run_mode_value),
                )
            }
        }

        item {
            SettingsSection(stringResource(R.string.settings_section_diagnostics)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(
                            onClickLabel = stringResource(
                                if (logsOpen) R.string.settings_logs_collapse_label
                                else R.string.settings_logs_expand_label,
                            ),
                            role = Role.Button,
                        ) { onToggleLogs() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.settings_logs_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(
                            if (logsOpen) R.string.settings_logs_collapse
                            else R.string.settings_logs_expand,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Accent,
                    )
                }
                AnimatedVisibility(
                    visible = logsOpen,
                    enter = fadeIn(animationSpec = tween(Motion.ExpandMs, easing = Motion.Standard)) +
                        expandVertically(
                            animationSpec = tween(Motion.ExpandMs, easing = Motion.Standard),
                            expandFrom = Alignment.Top,
                        ),
                    exit = fadeOut(animationSpec = tween(Motion.CollapseMs, easing = Motion.Exit)) +
                        shrinkVertically(
                            animationSpec = tween(Motion.CollapseMs, easing = Motion.Exit),
                            shrinkTowards = Alignment.Top,
                        ),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .heightIn(max = 240.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Track)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        logs.forEach { line ->
                            Text(
                                line,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = TextSecondary,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            SettingsSection(stringResource(R.string.settings_section_about)) {
                SettingRow(
                    title = stringResource(R.string.settings_check_update),
                    subtitle = stringResource(R.string.settings_version_current, BuildConfig.VERSION_NAME),
                    onClickLabel = stringResource(R.string.settings_check_update),
                ) { nav?.navigatePage(UpdateRoute) }
                HorizontalDivider(color = Divider, modifier = Modifier.padding(vertical = 14.dp))
                InfoRow("BinTier Android", stringResource(R.string.settings_app_desc))
                HorizontalDivider(color = Divider, modifier = Modifier.padding(vertical = 14.dp))
                InfoRow(
                    stringResource(R.string.settings_data_storage),
                    stringResource(R.string.settings_data_storage_value),
                )
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val active = selected == value
            Surface(
                color = if (active) Accent else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .weight(1f)
                    .selectable(
                        selected = active,
                        role = Role.RadioButton,
                    ) { onSelect(value) },
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) OnAccent else TextPrimary,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}

/** 设置页的分组：小标题 + 卡片，懒加载列表里每个分组是一个 item。 */
@Composable
private fun SettingsSection(
    label: String,
    first: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(Modifier.padding(top = if (first) 0.dp else 14.dp)) {
        SectionLabel(label)
        CardSurface(content = content)
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    onClickLabel: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(2f),
        )
    }
}

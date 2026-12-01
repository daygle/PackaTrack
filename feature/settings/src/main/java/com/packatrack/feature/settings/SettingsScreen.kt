@file:OptIn(ExperimentalMaterial3Api::class)

package com.packatrack.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.packatrack.feature.common.R
import com.packatrack.feature.common.theme.PackaTrackTheme

/** The settings categories, each opening its own page. */
enum class SettingsSection(val key: String) {
    SYSTEM_STATUS("system"),
    TRACKING("tracking"),
    APP_LOCK("lock"),
    NOTIFICATIONS("notifications"),
    COURIERS("couriers"),
    TRANSIT("transit"),
    SMART_IMPORT("import"),
    APPEARANCE("appearance"),
    BACKUP("backup"),
    ABOUT("about");

    companion object {
        fun fromKey(key: String?): SettingsSection? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Settings landing page: a short menu of category rows rather than one long scroll of every
 * control, matching the LocaPeer settings menu. Each row opens a focused page
 * (see [SettingsSectionScreen]) that owns just its own card, dialogs and state.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenSection: (SettingsSection) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsMenuCard(onOpenSection)
            }
        }
    }
}

@Composable
private fun SettingsMenuCard(onOpenSection: (SettingsSection) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            settingsMenu.forEachIndexed { index, item ->
                if (index > 0) CardDivider()
                CategoryRow(
                    icon = item.icon,
                    title = stringResource(item.titleRes),
                    subtitle = stringResource(item.subtitleRes),
                    onClick = { onOpenSection(item.section) },
                )
            }
        }
    }
}

/** One landing-page entry; the list below is the menu's order. */
private class SettingsMenuItem(
    val section: SettingsSection,
    val icon: ImageVector,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
)

// System status had the same Info icon as About, so the two rows looked like one feature.
private val settingsMenu = listOf(
    SettingsMenuItem(SettingsSection.SYSTEM_STATUS, Icons.Default.HealthAndSafety, R.string.system_status, R.string.settings_menu_system_subtitle),
    SettingsMenuItem(SettingsSection.TRACKING, Icons.Default.CloudSync, R.string.tracking_refresh, R.string.settings_menu_tracking_subtitle),
    SettingsMenuItem(SettingsSection.APP_LOCK, Icons.Default.Security, R.string.biometric_lock, R.string.settings_menu_lock_subtitle),
    SettingsMenuItem(SettingsSection.NOTIFICATIONS, Icons.Default.Notifications, R.string.notifications_group, R.string.settings_menu_notifications_subtitle),
    SettingsMenuItem(SettingsSection.COURIERS, Icons.Default.VpnKey, R.string.courier_access, R.string.settings_menu_couriers_subtitle),
    SettingsMenuItem(SettingsSection.TRANSIT, Icons.Default.CalendarToday, R.string.transit_thresholds, R.string.settings_menu_transit_subtitle),
    SettingsMenuItem(SettingsSection.SMART_IMPORT, Icons.Default.Email, R.string.smart_import, R.string.settings_menu_import_subtitle),
    SettingsMenuItem(SettingsSection.APPEARANCE, Icons.Default.Palette, R.string.appearance, R.string.settings_menu_appearance_subtitle),
    SettingsMenuItem(SettingsSection.BACKUP, Icons.Default.SettingsBackupRestore, R.string.backup_restore, R.string.settings_menu_backup_subtitle),
    SettingsMenuItem(SettingsSection.ABOUT, Icons.Default.Info, R.string.about, R.string.settings_menu_about_subtitle),
)

@Preview(showBackground = true)
@Composable
fun SettingsMenuPreview() {
    PackaTrackTheme(themeMode = "light") {
        SettingsMenuCard {}
    }
}

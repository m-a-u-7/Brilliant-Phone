package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.brilliant.BrilliantApiClient
import com.example.data.CallDirection
import com.example.data.CallSourceType
import com.example.data.DeviceContact
import com.example.data.UnifiedCallLogItem
import com.example.data.local.FavoriteContactEntity
import com.example.ui.RecentFilter
import com.example.ui.theme.BrilliantTeal
import com.example.ui.theme.BrilliantTealLight
import com.example.ui.theme.CallGreen
import com.example.ui.theme.CallRedBright
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun FavoritesTab(
    localFavorites: List<FavoriteContactEntity>,
    contacts: List<DeviceContact>,
    hasContactsPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onCall: (number: String, name: String?) -> Unit,
    onOpenContactsTab: () -> Unit
) {
    val starredFromDevice = contacts.filter { it.isStarred }
    val combined = buildList {
        localFavorites.forEach { add(it.name to it.number) }
        starredFromDevice.forEach { dc ->
            if (none { it.second == dc.number }) add(dc.name to dc.number)
        }
    }

    if (combined.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Call your favorite people in one tap",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Star contacts from the Contacts tab to pin them here for quick SIM or Brilliant Out calling.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!hasContactsPermission) {
                    Button(
                        onClick = onRequestPermissions,
                        modifier = Modifier.testTag("grant_contacts_favorites_button")
                    ) {
                        Text("Allow Contacts")
                    }
                }
                OutlinedButton(
                    onClick = onOpenContactsTab,
                    modifier = Modifier.testTag("browse_contacts_button")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add favorite")
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(combined, key = { "${it.first}_${it.second}" }) { (name, number) ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onCall(number, name) }
                        .testTag("favorite_card_${number.takeLast(4)}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        ContactAvatar(nameOrNumber = name, size = 56.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = BrilliantApiClient.formatDisplayNumber(number),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecentsTab(
    logs: List<UnifiedCallLogItem>,
    selectedFilter: RecentFilter,
    onSelectFilter: (RecentFilter) -> Unit,
    isSyncing: Boolean,
    isDefaultDialer: Boolean,
    hasCallLogPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onSyncAll: () -> Unit,
    onCall: (number: String, name: String?) -> Unit,
    onOpenBrilliantConnect: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (isSyncing) {
            LinearProgressIndicator(
                color = BrilliantTeal,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RecentFilter.entries.forEach { filter ->
                val selected = selectedFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { onSelectFilter(filter) },
                    label = { Text(filter.label) },
                    colors = if (filter == RecentFilter.BRILLIANT && selected) {
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BrilliantTealLight,
                            selectedLabelColor = BrilliantTeal
                        )
                    } else {
                        FilterChipDefaults.filterChipColors()
                    },
                    modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                )
            }
            AssistChip(
                onClick = onSyncAll,
                label = { Text("Sync") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = "Sync calls",
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("recents_sync_button")
            )
        }

        if (!isDefaultDialer) {
            PermissionBannerCard(
                title = "Keep SIM calls in this app",
                body = "Set Brilliant Phone as Default Phone App so SIM calls use this call screen.",
                buttonText = "Set Default",
                onClick = onRequestDefaultDialer,
                tag = "recents_set_default_dialer_button"
            )
        }

        if (!hasCallLogPermission) {
            PermissionBannerCard(
                title = "Show device SIM call history",
                body = "Grant Call Log & Phone access to merge SIM calls alongside Brilliant Out calls.",
                buttonText = "Allow Access",
                onClick = onRequestPermissions,
                tag = "grant_call_log_button"
            )
        }

        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.PhoneInTalk,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No recent calls yet",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap the keypad button below to dial via SIM or Brilliant Out.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onOpenBrilliantConnect,
                    modifier = Modifier.testTag("empty_open_brilliant_button")
                ) {
                    Text("Set up Brilliant Connect")
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 104.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(logs, key = { it.id }) { item ->
                    CallLogRow(
                        item = item,
                        onCall = { onCall(item.number, item.displayName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CallLogRow(
    item: UnifiedCallLogItem,
    onCall: () -> Unit
) {
    val isBrilliant = item.source != CallSourceType.SIM_CALL
    val title = item.displayName ?: BrilliantApiClient.formatDisplayNumber(item.number)
    val isMissed = item.direction == CallDirection.MISSED || item.direction == CallDirection.REJECTED

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCall)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("call_log_row_${item.id}")
    ) {
        ContactAvatar(
            nameOrNumber = title,
            size = 46.dp,
            isBrilliant = isBrilliant
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isMissed) CallRedBright else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (dirIcon, dirTint) = when (item.direction) {
                    CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived to CallGreen
                    CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade to MaterialTheme.colorScheme.primary
                    CallDirection.MISSED, CallDirection.REJECTED -> Icons.AutoMirrored.Filled.CallMissed to CallRedBright
                }
                Icon(
                    imageVector = dirIcon,
                    contentDescription = item.direction.name,
                    tint = dirTint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = formatCallTimestamp(item.timestamp) +
                        if (item.durationSec > 0) " • ${formatDurationShort(item.durationSec)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isBrilliant) BrilliantTealLight else MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = if (isBrilliant) Icons.Default.PhoneInTalk else Icons.Default.SimCard,
                        contentDescription = null,
                        tint = if (isBrilliant) BrilliantTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = item.accountLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBrilliant) BrilliantTeal else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        IconButton(
            onClick = onCall,
            modifier = Modifier.testTag("call_log_call_btn_${item.id}")
        ) {
            Icon(
                imageVector = Icons.Default.Call,
                contentDescription = "Call $title",
                tint = if (isBrilliant) BrilliantTeal else MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun ContactsTab(
    contacts: List<DeviceContact>,
    favoriteKeys: Set<String>,
    isSyncing: Boolean,
    hasContactsPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onSyncGoogleContacts: () -> Unit,
    onCall: (number: String, name: String) -> Unit,
    onToggleFavorite: (DeviceContact) -> Unit
) {
    if (!hasContactsPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Contacts,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Contacts permission needed",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Allow access to view your Google & device contacts and search by name or T9 digits.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRequestPermissions,
                modifier = Modifier.testTag("grant_contacts_button")
            ) {
                Text("Allow Contacts")
            }
        }
        return
    }

    val googleCount = contacts.count { it.isGoogleContact }

    Column(modifier = Modifier.fillMaxSize()) {
        if (isSyncing) {
            LinearProgressIndicator(
                color = BrilliantTeal,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (googleCount > 0) {
                    "Google Contacts: $googleCount • Total: ${contacts.size}"
                } else {
                    "Phone Contacts: ${contacts.size}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onSyncGoogleContacts,
                modifier = Modifier.testTag("sync_google_contacts_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Sync,
                    contentDescription = "Sync Google Contacts",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Sync Google")
            }
        }

        if (contacts.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Text(
                    text = "No matching contacts found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 104.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(contacts, key = { "${it.id}_${it.normalizedKey}_${it.number}_${it.name}" }) { contact ->
                val isFav = contact.isStarred || favoriteKeys.contains(contact.normalizedKey)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCall(contact.number, contact.name) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("contact_row_${contact.normalizedKey}")
                ) {
                    ContactAvatar(nameOrNumber = contact.name, size = 44.dp)
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = contact.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append(contact.label)
                                if (contact.isGoogleContact) append(" (Google)")
                                append(" • ")
                                append(contact.number)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onToggleFavorite(contact) },
                        modifier = Modifier.testTag("fav_toggle_${contact.normalizedKey}")
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (isFav) "Remove favorite" else "Add favorite",
                            tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { onCall(contact.number, contact.name) },
                        modifier = Modifier.testTag("contact_call_${contact.normalizedKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = "Call ${contact.name}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionBannerCard(
    title: String,
    body: String,
    buttonText: String,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(onClick = onClick, modifier = Modifier.testTag(tag)) {
                Text(buttonText)
            }
        }
    }
}

private fun formatCallTimestamp(ts: Long): String {
    if (ts <= 0L) return ""
    val now = Calendar.getInstance()
    val cal = Calendar.getInstance().apply { timeInMillis = ts }
    val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts))
    return when {
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR) -> "Today, $timeStr"
        now.get(Calendar.YEAR) == cal.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR) == 1 -> "Yesterday, $timeStr"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(ts))
    }
}

private fun formatDurationShort(sec: Long): String {
    val m = sec / 60
    val s = sec % 60
    return if (m > 0) "${m}m ${s}s" else "${s}s"
}

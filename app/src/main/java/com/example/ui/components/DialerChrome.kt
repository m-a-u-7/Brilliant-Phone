package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.brilliant.BrilliantAccountState
import com.example.brilliant.EngineRegistrationState
import com.example.ui.DialerTab
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.BrilliantTeal
import com.example.ui.theme.BrilliantTealLight
import com.example.ui.theme.CallGreenBright
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MonoFontFamily

@Composable
fun GooglePhoneSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    brilliantAccount: BrilliantAccountState,
    engineRegState: EngineRegistrationState,
    onOpenBrilliantConnect: () -> Unit,
    onOpenCallSettings: () -> Unit,
    onRefreshLogs: () -> Unit,
    onClearBrilliantLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, end = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search contacts & numbers",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_input")
                    )
                }

                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.testTag("clear_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (brilliantAccount.isLoggedIn) {
                    // Subtle live status pill for Brilliant Connect right in the search bar
                    Surface(
                        onClick = onOpenBrilliantConnect,
                        shape = RoundedCornerShape(16.dp),
                        color = BrilliantTealLight,
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .testTag("brilliant_status_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (engineRegState == EngineRegistrationState.REGISTERED) {
                                            CallGreenBright
                                        } else {
                                            BrilliantTeal
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = brilliantAccount.formattedBalance,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = BrilliantTeal,
                                maxLines = 1
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("overflow_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.width(240.dp)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = "Brilliant Connect",
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                    Text(
                                        text = if (brilliantAccount.isLoggedIn) {
                                            "${brilliantAccount.formattedNumber} • ${brilliantAccount.formattedBalance}"
                                        } else {
                                            "Sign in with OTP for VoIP calls"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (brilliantAccount.isLoggedIn) {
                                            BrilliantTeal
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.PhoneInTalk,
                                    contentDescription = null,
                                    tint = BrilliantTeal
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenBrilliantConnect()
                            },
                            modifier = Modifier.testTag("menu_brilliant_connect")
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        DropdownMenuItem(
                            text = { Text("Call settings") },
                            leadingIcon = {
                                Icon(Icons.Default.Settings, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenCallSettings()
                            },
                            modifier = Modifier.testTag("menu_call_settings")
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh call history") },
                            leadingIcon = {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onRefreshLogs()
                            },
                            modifier = Modifier.testTag("menu_refresh_logs")
                        )
                        DropdownMenuItem(
                            text = { Text("Clear Brilliant history") },
                            leadingIcon = {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onClearBrilliantLogs()
                            },
                            modifier = Modifier.testTag("menu_clear_brilliant_logs")
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GooglePhoneBottomBar(
    selectedTab: DialerTab,
    onSelectTab: (DialerTab) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp
    ) {
        NavigationBarItem(
            selected = selectedTab == DialerTab.FAVORITES,
            onClick = { onSelectTab(DialerTab.FAVORITES) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == DialerTab.FAVORITES) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "Favorites"
                )
            },
            label = { Text("Favorites") },
            modifier = Modifier.testTag("tab_favorites")
        )
        NavigationBarItem(
            selected = selectedTab == DialerTab.RECENTS,
            onClick = { onSelectTab(DialerTab.RECENTS) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == DialerTab.RECENTS) Icons.Filled.Schedule else Icons.Outlined.Schedule,
                    contentDescription = "Recents"
                )
            },
            label = { Text("Recents") },
            modifier = Modifier.testTag("tab_recents")
        )
        NavigationBarItem(
            selected = selectedTab == DialerTab.CONTACTS,
            onClick = { onSelectTab(DialerTab.CONTACTS) },
            icon = {
                Icon(
                    imageVector = if (selectedTab == DialerTab.CONTACTS) Icons.Filled.Contacts else Icons.Outlined.Contacts,
                    contentDescription = "Contacts"
                )
            },
            label = { Text("Contacts") },
            modifier = Modifier.testTag("tab_contacts")
        )
    }
}

@Composable
fun ContactAvatar(
    nameOrNumber: String,
    size: Dp = 44.dp,
    isBrilliant: Boolean = false
) {
    val clean = nameOrNumber.trim()
    val firstChar = clean.firstOrNull { it.isLetter() }?.uppercaseChar()
        ?: clean.firstOrNull { it.isDigit() }
        ?: '?'
    val color = if (isBrilliant) {
        BrilliantTeal
    } else {
        AvatarPalette[kotlin.math.abs(clean.hashCode()) % AvatarPalette.size]
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
    ) {
        Text(
            text = firstChar.toString(),
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = color
        )
    }
}

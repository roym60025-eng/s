package com.example.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.AuditActionType
import com.example.domain.model.AuditCategory
import com.example.domain.model.AuditLogEntry
import com.example.domain.model.UiState
import com.example.domain.model.UserProfile
import com.example.presentation.components.EmptyIllustrationState
import com.example.presentation.components.ErrorBannerCard
import com.example.presentation.components.LoadingStateBox
import com.example.presentation.components.UserAvatar
import com.example.ui.theme.AppThemeTokens
import com.example.ui.theme.OnlineEmerald
import com.example.utils.DateTimeUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    viewModel: AdminViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isAdminState by viewModel.isAdminState.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val usersState by viewModel.usersState.collectAsStateWithLifecycle()
    val adminMembers by viewModel.adminMembers.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val filteredLogs by viewModel.filteredLogs.collectAsStateWithLifecycle()
    val filteredUsers by viewModel.filteredUsers.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isActionError by viewModel.isActionError.collectAsStateWithLifecycle()

    var logPendingDelete by remember { mutableStateOf<AuditLogEntry?>(null) }

    val palette = AppThemeTokens.current
    val adminUidSet = remember(adminMembers) { adminMembers.map { it.uid }.toSet() }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.headerColor,
                    navigationIconContentColor = Color.White,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.admin_panel_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.admin_panel_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    Icon(
                        imageVector = Icons.Default.AdminPanelSettings,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 14.dp)
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            when (isAdminState) {
                null -> {
                    LoadingStateBox(label = "Verifying admin permissions...")
                }

                false -> {
                    AdminRestrictedView(
                        superAdminEmail = viewModel.superAdminEmail,
                        currentEmail = viewModel.currentUserEmail,
                        currentUid = viewModel.currentUserId,
                        onCopyUid = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Admin UID", viewModel.currentUserId))
                            Toast.makeText(context, "UID copied", Toast.LENGTH_SHORT).show()
                        },
                        onBack = onBack
                    )
                }

                true -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp)
                    ) {
                        if (actionMessage != null) {
                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                if (isActionError) {
                                    ErrorBannerCard(
                                        message = actionMessage.orEmpty(),
                                        onRetry = viewModel::clearActionMessage
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = actionMessage.orEmpty(),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(onClick = viewModel::clearActionMessage) {
                                                Icon(Icons.Default.Close, contentDescription = "Dismiss")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // KPI summary cards
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AdminMetricCard(
                                label = "Logins",
                                count = summary.totalLogins,
                                icon = Icons.AutoMirrored.Filled.Login,
                                tint = OnlineEmerald,
                                selected = selectedTab == AdminTab.LOGINS,
                                onClick = { viewModel.selectTab(AdminTab.LOGINS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_kpi_logins")
                            )
                            AdminMetricCard(
                                label = "Deletions",
                                count = summary.totalDeletions,
                                icon = Icons.Default.DeleteSweep,
                                tint = MaterialTheme.colorScheme.error,
                                selected = selectedTab == AdminTab.DELETIONS,
                                onClick = { viewModel.selectTab(AdminTab.DELETIONS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_kpi_deletions")
                            )
                            AdminMetricCard(
                                label = "Users (${summary.onlineUsers} on)",
                                count = summary.totalUsers,
                                icon = Icons.Default.Group,
                                tint = palette.accentColor,
                                selected = selectedTab == AdminTab.USERS,
                                onClick = { viewModel.selectTab(AdminTab.USERS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_kpi_users")
                            )
                        }

                        // Search bar
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = viewModel::onSearchQueryChanged,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.admin_search_hint),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .testTag("admin_search_input")
                        )

                        // Filter tabs
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = selectedTab == AdminTab.ALL,
                                    onClick = { viewModel.selectTab(AdminTab.ALL) },
                                    label = {
                                        Text("${stringResource(R.string.admin_tab_all)} (${summary.totalLogins + summary.totalDeletions})")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.accentColor.copy(alpha = 0.16f),
                                        selectedLabelColor = palette.accentColor
                                    ),
                                    modifier = Modifier.testTag("admin_tab_all")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedTab == AdminTab.LOGINS,
                                    onClick = { viewModel.selectTab(AdminTab.LOGINS) },
                                    label = {
                                        Text("${stringResource(R.string.admin_tab_logins)} (${summary.totalLogins})")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = OnlineEmerald.copy(alpha = 0.16f),
                                        selectedLabelColor = OnlineEmerald
                                    ),
                                    modifier = Modifier.testTag("admin_tab_logins")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedTab == AdminTab.DELETIONS,
                                    onClick = { viewModel.selectTab(AdminTab.DELETIONS) },
                                    label = {
                                        Text("${stringResource(R.string.admin_tab_deletions)} (${summary.totalDeletions})")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier.testTag("admin_tab_deletions")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = selectedTab == AdminTab.USERS,
                                    onClick = { viewModel.selectTab(AdminTab.USERS) },
                                    label = {
                                        Text("${stringResource(R.string.admin_tab_users)} (${summary.totalUsers})")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.accentColor.copy(alpha = 0.16f),
                                        selectedLabelColor = palette.accentColor
                                    ),
                                    modifier = Modifier.testTag("admin_tab_users")
                                )
                            }
                        }

                        if (selectedTab == AdminTab.USERS) {
                            when (val state = usersState) {
                                is UiState.Loading -> LoadingStateBox("Loading users...")
                                is UiState.Error -> ErrorBannerCard(
                                    message = state.message,
                                    modifier = Modifier.padding(16.dp)
                                )
                                is UiState.Success -> {
                                    if (filteredUsers.isEmpty()) {
                                        EmptyIllustrationState(
                                            title = "No matching users",
                                            subtitle = "Registered users appear here with online status and role controls."
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(filteredUsers, key = { it.uid }) { user ->
                                                AdminUserRowCard(
                                                    user = user,
                                                    isSelf = user.uid == viewModel.currentUserId,
                                                    isSuperAdminViewer = viewModel.isSuperAdmin,
                                                    isDelegatedAdmin = user.uid in adminUidSet,
                                                    onToggleAdmin = { makeAdmin ->
                                                        viewModel.toggleAdminAccess(user, makeAdmin)
                                                    },
                                                    onCopyUid = {
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        cm.setPrimaryClip(ClipData.newPlainText("User UID", user.uid))
                                                        Toast.makeText(context, "Copied UID", Toast.LENGTH_SHORT).show()
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            when (val state = auditLogsState) {
                                is UiState.Loading -> LoadingStateBox("Loading activity logs...")
                                is UiState.Error -> ErrorBannerCard(
                                    message = state.message,
                                    modifier = Modifier.padding(16.dp)
                                )
                                is UiState.Success -> {
                                    if (filteredLogs.isEmpty()) {
                                        EmptyIllustrationState(
                                            title = stringResource(R.string.admin_empty_logs_title),
                                            subtitle = stringResource(R.string.admin_empty_logs_subtitle)
                                        )
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(filteredLogs, key = { it.id }) { entry ->
                                                AuditLogEntryCard(
                                                    entry = entry,
                                                    onRequestDelete = { logPendingDelete = entry }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    logPendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { logPendingDelete = null },
            title = { Text("Remove audit log entry?") },
            text = {
                Text("${entry.actorName} • ${entry.actionTypeEnum.label}\n${DateTimeUtils.formatAuditDateTime(entry.timestamp)}")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = entry.id
                        logPendingDelete = null
                        if (id.isNotBlank()) viewModel.deleteAuditLog(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { logPendingDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AdminMetricCard(
    label: String,
    count: Int,
    icon: ImageVector,
    tint: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) tint.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) tint else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
        ),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = tint
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AuditLogEntryCard(
    entry: AuditLogEntry,
    onRequestDelete: () -> Unit
) {
    val isLogin = entry.categoryEnum == AuditCategory.LOGIN
    val badgeColor = if (isLogin) OnlineEmerald else MaterialTheme.colorScheme.error
    val badgeBg = if (isLogin) OnlineEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer
    val actionIcon = when (entry.actionTypeEnum) {
        AuditActionType.GOOGLE_SIGN_IN,
        AuditActionType.GOOGLE_AUTO_SIGN_IN,
        AuditActionType.PHONE_SIGN_IN,
        AuditActionType.SESSION_OPENED -> Icons.AutoMirrored.Filled.Login
        AuditActionType.DELETE_CHAT_PHOTO,
        AuditActionType.DELETE_GROUP_PHOTO_EVERYONE,
        AuditActionType.DELETE_GROUP_PHOTO_FOR_ME,
        AuditActionType.DELETE_PROFILE_PHOTO -> Icons.Default.Photo
        else -> Icons.Default.DeleteSweep
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audit_log_card_${entry.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                UserAvatar(
                    name = entry.actorName,
                    photoUrl = entry.actorPhotoUrl,
                    size = 42.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.actorName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val identityLine = listOfNotNull(
                        entry.actorEmail?.takeIf { it.isNotBlank() },
                        entry.actorPhone?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ").ifBlank { "UID: ${entry.actorUid.take(12)}…" }
                    Text(
                        text = identityLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = DateTimeUtils.formatAuditDateTime(entry.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete log entry",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = entry.actionTypeEnum.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = badgeColor
                        )
                    }
                }

                if (!entry.targetName.isNullOrBlank()) {
                    Text(
                        text = entry.targetName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            if (!entry.previewText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = entry.previewText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (!entry.deviceInfo.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Devices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = entry.deviceInfo,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminUserRowCard(
    user: UserProfile,
    isSelf: Boolean,
    isSuperAdminViewer: Boolean,
    isDelegatedAdmin: Boolean,
    onToggleAdmin: (Boolean) -> Unit,
    onCopyUid: () -> Unit
) {
    val palette = AppThemeTokens.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_user_card_${user.uid}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(
                name = user.displayName.ifBlank { "Member" },
                photoUrl = user.photoUrl,
                size = 46.dp,
                isOnline = user.online
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = user.displayName.ifBlank { "Unnamed Member" },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSelf && isSuperAdminViewer) {
                        RoleBadge(text = "Owner", color = palette.accentColor)
                    } else if (isDelegatedAdmin) {
                        RoleBadge(text = "Admin", color = OnlineEmerald)
                    }
                }
                Text(
                    text = if (user.online) {
                        "Online now"
                    } else {
                        "Last seen ${DateTimeUtils.formatLastSeen(user.lastSeen)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (user.online) OnlineEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onCopyUid)
                        .padding(vertical = 2.dp)
                ) {
                    Text(
                        text = "UID: ${user.uid.take(16)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy UID",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            if (isSuperAdminViewer && !isSelf) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = isDelegatedAdmin,
                        onCheckedChange = onToggleAdmin,
                        modifier = Modifier.testTag("toggle_admin_switch_${user.uid}")
                    )
                    Text(
                        text = "Admin",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RoleBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = color
            )
        }
    }
}

@Composable
private fun AdminRestrictedView(
    superAdminEmail: String,
    currentEmail: String?,
    currentUid: String,
    onCopyUid: () -> Unit,
    onBack: () -> Unit
) {
    val palette = AppThemeTokens.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 520.dp)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.admin_restricted_title),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.admin_restricted_body, superAdminEmail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!currentEmail.isNullOrBlank()) {
                    Text(
                        text = "Signed in as: $currentEmail",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = "Your UID: $currentUid",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onCopyUid) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy UID")
            }
            Button(
                onClick = onBack,
                colors = ButtonDefaults.buttonColors(containerColor = palette.buttonColor)
            ) {
                Text("Go Back")
            }
        }
    }
}

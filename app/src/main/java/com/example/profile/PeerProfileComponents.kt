package com.example.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.GroupChat
import com.example.domain.model.SavedContact
import com.example.domain.model.UserProfile
import com.example.presentation.components.UserAvatar
import com.example.ui.theme.AppThemeTokens
import com.example.ui.theme.OnlineEmerald
import com.example.utils.DateTimeUtils
import com.google.firebase.Timestamp

data class PeerProfileTarget(
    val uid: String = "",
    val displayName: String,
    val photoUrl: String? = null,
    val about: String? = null,
    val online: Boolean = false,
    val lastSeen: Timestamp? = null,
    val phoneNumber: String? = null,
    val isGroup: Boolean = false,
    val groupMemberCount: Int = 0,
    val userProfile: UserProfile? = null
) {
    companion object {
        fun fromUserProfile(
            user: UserProfile,
            savedContact: SavedContact? = null
        ): PeerProfileTarget = PeerProfileTarget(
            uid = user.uid,
            displayName = user.displayName.ifBlank { savedContact?.displayName ?: "Contact" },
            photoUrl = user.photoUrl ?: savedContact?.photoUrl,
            about = user.about.ifBlank { savedContact?.about },
            online = user.online,
            lastSeen = user.lastSeen,
            phoneNumber = savedContact?.phoneNumber,
            userProfile = user
        )

        fun fromSavedContact(contact: SavedContact): PeerProfileTarget = PeerProfileTarget(
            uid = contact.contactUid,
            displayName = contact.displayName.ifBlank { "Contact" },
            photoUrl = contact.photoUrl,
            about = contact.about,
            phoneNumber = contact.phoneNumber,
            userProfile = UserProfile(
                uid = contact.contactUid,
                displayName = contact.displayName,
                photoUrl = contact.photoUrl,
                about = contact.about
            )
        )

        fun fromGroupChat(group: GroupChat): PeerProfileTarget = PeerProfileTarget(
            uid = group.id,
            displayName = group.name.ifBlank { "Group" },
            photoUrl = group.imageUrl,
            about = group.description,
            isGroup = true,
            groupMemberCount = group.memberIds.size
        )
    }
}

/**
 * WhatsApp-style full-screen black zoomable profile photo viewer for contacts and groups.
 */
@Composable
fun PeerFullScreenPhotoDialog(
    displayName: String,
    photoUrl: String?,
    subtitle: String? = null,
    onDismiss: () -> Unit
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val palette = AppThemeTokens.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("peer_full_screen_photo_dialog")
        ) {
            if (!photoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = photoUrl,
                    contentDescription = "$displayName profile photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (zoom > 1.1f) {
                                        zoom = 1f
                                        offset = Offset.Zero
                                    } else {
                                        zoom = 2.2f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                zoom = nextZoom
                                offset = if (nextZoom <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-800f, 800f),
                                        y = (offset.y + pan.y).coerceIn(-800f, 800f)
                                    )
                                }
                            }
                        }
                        .graphicsLayer {
                            scaleX = zoom
                            scaleY = zoom
                            translationX = offset.x
                            translationY = offset.y
                        }
                        .testTag("peer_full_screen_photo_image")
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(palette.headerColor, palette.accentColor)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            fontSize = 72.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = stringResource(R.string.no_profile_photo_set),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.58f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("peer_photo_viewer_close")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp, end = 12.dp)
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * WhatsApp-style floating quick profile card when tapping a user or group avatar in lists.
 * Tapping the square portrait opens the full-screen photo viewer.
 */
@Composable
fun PeerQuickProfileDialog(
    target: PeerProfileTarget,
    onDismiss: () -> Unit,
    onViewFullPhoto: () -> Unit,
    onOpenChat: (() -> Unit)? = null,
    onVoiceCall: (() -> Unit)? = null,
    onVideoCall: (() -> Unit)? = null,
    onOpenInfo: (() -> Unit)? = null
) {
    val palette = AppThemeTokens.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .testTag("peer_quick_profile_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { onViewFullPhoto() }
                        .testTag("quick_profile_photo_area"),
                    contentAlignment = Alignment.Center
                ) {
                    if (!target.photoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = target.photoUrl,
                            contentDescription = "${target.displayName} profile photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(palette.headerColor, palette.accentColor)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (target.isGroup) Icons.Default.Groups else Icons.Default.Person,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.22f),
                                modifier = Modifier.size(130.dp)
                            )
                            Text(
                                text = target.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                fontSize = 64.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    // Top translucent gradient bar with contact/group name
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.62f),
                                        Color.Black.copy(alpha = 0.25f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = target.displayName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (target.online) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(OnlineEmerald)
                                )
                            }
                        }
                    }
                }

                // Bottom WhatsApp-style action bar
                if (onOpenChat != null || onVoiceCall != null || onVideoCall != null || onOpenInfo != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onOpenChat != null) {
                            IconButton(
                                onClick = onOpenChat,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("quick_profile_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Chat,
                                    contentDescription = "Message",
                                    tint = palette.buttonColor
                                )
                            }
                        }
                        if (onVoiceCall != null) {
                            IconButton(
                                onClick = onVoiceCall,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("quick_profile_voice_call_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Call,
                                    contentDescription = "Voice call",
                                    tint = palette.buttonColor
                                )
                            }
                        }
                        if (onVideoCall != null) {
                            IconButton(
                                onClick = onVideoCall,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("quick_profile_video_call_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Videocam,
                                    contentDescription = "Video call",
                                    tint = palette.buttonColor
                                )
                            }
                        }
                        if (onOpenInfo != null) {
                            IconButton(
                                onClick = onOpenInfo,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("quick_profile_info_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = "View info",
                                    tint = palette.buttonColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full WhatsApp-style Contact Info screen shown when tapping a contact's header in chat
 * or selecting View Contact. Tapping the large avatar opens PeerFullScreenPhotoDialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeerProfileInfoDialog(
    target: PeerProfileTarget,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onMessage: (() -> Unit)? = null,
    onVoiceCall: (() -> Unit)? = null,
    onVideoCall: (() -> Unit)? = null
) {
    val palette = AppThemeTokens.current
    var showFullPhoto by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = palette.headerColor,
                        navigationIconContentColor = Color.White,
                        titleContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("peer_info_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(
                                if (target.isGroup) R.string.group_info_title else R.string.contact_info_title
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showFullPhoto = true }
                                .testTag("peer_info_avatar_button")
                        ) {
                            UserAvatar(
                                name = target.displayName,
                                photoUrl = target.photoUrl,
                                size = 148.dp,
                                isOnline = target.online
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = target.displayName,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            textAlign = TextAlign.Center
                        )

                        val statusText = when {
                            target.isGroup -> "${target.groupMemberCount} members"
                            target.online -> "online"
                            target.lastSeen != null -> "last seen ${DateTimeUtils.formatLastSeen(target.lastSeen)}"
                            !target.phoneNumber.isNullOrBlank() -> target.phoneNumber
                            else -> "Manoj & Sonali member"
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (target.online) OnlineEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!target.phoneNumber.isNullOrBlank() && (target.online || target.lastSeen != null)) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Phone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = target.phoneNumber,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (onMessage != null || onVoiceCall != null || onVideoCall != null) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (onMessage != null) {
                                    PeerInfoActionButton(
                                        icon = Icons.AutoMirrored.Filled.Chat,
                                        label = "Message",
                                        accentColor = palette.buttonColor,
                                        onClick = onMessage,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (onVoiceCall != null) {
                                    PeerInfoActionButton(
                                        icon = Icons.Default.Call,
                                        label = "Audio",
                                        accentColor = palette.buttonColor,
                                        onClick = onVoiceCall,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (onVideoCall != null) {
                                    PeerInfoActionButton(
                                        icon = Icons.Default.Videocam,
                                        label = "Video",
                                        accentColor = palette.buttonColor,
                                        onClick = onVideoCall,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                        Text(
                            text = if (target.isGroup) "Description" else "About",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accentColor
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = target.about?.takeIf { it.isNotBlank() }
                                ?: if (target.isGroup) "Group conversation" else "Hey there! I am on Manoj & Sonali.",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                if (onToggleMute != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onToggleMute)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Default.NotificationsOff else Icons.Default.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMuted) "Notifications muted" else "Mute notifications",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (isMuted) "Tap to unmute alerts for this chat" else "Tap to silence alerts for this chat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }
            }
        }
    }

    if (showFullPhoto) {
        PeerFullScreenPhotoDialog(
            displayName = target.displayName,
            photoUrl = target.photoUrl,
            subtitle = when {
                target.isGroup -> "${target.groupMemberCount} members"
                target.online -> "online"
                target.lastSeen != null -> "last seen ${DateTimeUtils.formatLastSeen(target.lastSeen)}"
                else -> null
            },
            onDismiss = { showFullPhoto = false }
        )
    }
}

@Composable
private fun PeerInfoActionButton(
    icon: ImageVector,
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

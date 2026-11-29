package com.example.groups

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.domain.model.CallSession
import com.example.domain.model.GroupChat
import com.example.domain.model.GroupMessage
import com.example.domain.model.MessageType
import com.example.domain.model.UiState
import com.example.messaging.CameraCaptureScreen
import com.example.messaging.ChatMediaSendPreviewDialog
import com.example.messaging.FullScreenChatImageViewerDialog
import com.example.messaging.MessageReactionActionMenu
import com.example.messaging.MessageReactionsRow
import com.example.messaging.PendingChatMediaPreview
import com.example.messaging.RichMessageTextWithLinkCard
import com.example.messaging.ViewerMediaItem
import com.example.presentation.components.ChatDoodleWallpaper
import com.example.presentation.components.DeliveryTickIcon
import com.example.presentation.components.ErrorBannerCard
import com.example.presentation.components.LoadingStateBox
import com.example.presentation.components.OfflineQueueBanner
import com.example.presentation.components.UserAvatar
import com.example.presentation.components.VoiceMessageBubbleContent
import com.example.presentation.components.VoiceRecordingBar
import com.example.ui.theme.AppThemeTokens
import com.example.ui.theme.DeepIndigoInk
import com.example.ui.theme.MutedSlateDark
import com.example.ui.theme.MutedSlateLight
import com.example.ui.theme.OnlineEmerald
import com.example.utils.DateTimeUtils
import com.example.utils.VoicePlaybackState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateGroupScreen(
    viewModel: GroupsViewModel,
    onBack: () -> Unit,
    onGroupCreated: (String) -> Unit
) {
    val usersMap by viewModel.allUsers.collectAsStateWithLifecycle()
    val uploadedPhoto by viewModel.uploadedGroupPhotoUrl.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val error by viewModel.errorMessage.collectAsStateWithLifecycle()

    var groupName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.uploadGroupAvatar(uri) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppThemeTokens.current.headerColor,
                    navigationIconContentColor = Color.White,
                    titleContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Create Group") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            if (uploadProgress != null) {
                LinearProgressIndicator(progress = { uploadProgress ?: 0f }, modifier = Modifier.fillMaxWidth())
            }
            if (error != null) {
                ErrorBannerCard(error!!, onRetry = viewModel::clearError)
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (uploadedPhoto != null) {
                        AsyncImage(
                            model = uploadedPhoto,
                            contentDescription = "Group avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.AddAPhoto, contentDescription = "Pick group photo")
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name *") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).testTag("create_group_name_input")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Group Description") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text("Select Members (${selectedIds.size})", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(modifier = Modifier.weight(1f)) {
                val peers = usersMap.values.filter { it.uid != viewModel.currentUserId }
                items(peers, key = { it.uid }) { user ->
                    val checked = user.uid in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selectedIds.remove(user.uid) else selectedIds.add(user.uid)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        UserAvatar(user.displayName, user.photoUrl, size = 40.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(user.displayName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }

            Button(
                onClick = {
                    viewModel.createGroup(groupName, description, selectedIds.toList(), onGroupCreated)
                },
                enabled = groupName.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("create_group_submit_button"),
                shape = RoundedCornerShape(18.dp)
            ) {
                Text("Create Group")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupChatScreen(
    groupId: String,
    viewModel: GroupsViewModel,
    onBack: () -> Unit,
    onOpenInfo: () -> Unit,
    activeGroupCall: CallSession? = null,
    onStartGroupVideoCall: ((GroupChat) -> Unit)? = null,
    onStartGroupVoiceCall: ((GroupChat) -> Unit)? = null,
    onJoinGroupCall: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val app = context.applicationContext as? com.example.ManojSonaliApp
    androidx.compose.runtime.DisposableEffect(groupId) {
        app?.container?.notificationMonitor?.setActiveGroup(groupId)
        onDispose {
            app?.container?.notificationMonitor?.setActiveGroup(null)
            viewModel.cancelVoiceRecording()
            app?.container?.voiceRecorderPlayer?.stopPlayback()
        }
    }

    val groupFlow = remember(groupId) { viewModel.observeGroup(groupId) }
    val messagesFlow = remember(groupId) { viewModel.observeGroupMessages(groupId) }

    val group by groupFlow.collectAsStateWithLifecycle()
    val messagesState by messagesFlow.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val uploadingPreviewUri by viewModel.uploadingPreviewUri.collectAsStateWithLifecycle()
    val error by viewModel.errorMessage.collectAsStateWithLifecycle()
    val recordingState by viewModel.voiceRecordingState.collectAsStateWithLifecycle()
    val playbackState by viewModel.voicePlaybackState.collectAsStateWithLifecycle()
    val isOnline by (app?.container?.connectivityObserver?.isOnline
        ?: kotlinx.coroutines.flow.MutableStateFlow(true)).collectAsStateWithLifecycle()

    LaunchedEffect(playbackState.errorMessage) {
        val msg = playbackState.errorMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearVoicePlaybackError()
    }

    var composer by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<GroupMessage?>(null) }
    var showCamera by remember { mutableStateOf(false) }
    var previewImageMessage by remember { mutableStateOf<GroupMessage?>(null) }
    var pendingSendPreview by remember { mutableStateOf<PendingChatMediaPreview?>(null) }
    val listState = rememberLazyListState()

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingSendPreview = PendingChatMediaPreview(uri, MessageType.IMAGE)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showCamera = true
        else Toast.makeText(context, "Camera permission required", Toast.LENGTH_SHORT).show()
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startVoiceRecording()
        else Toast.makeText(context, "Microphone permission required", Toast.LENGTH_SHORT).show()
    }

    if (showCamera) {
        CameraCaptureScreen(
            onCaptured = { uri ->
                showCamera = false
                pendingSendPreview = PendingChatMediaPreview(uri, MessageType.IMAGE)
            },
            onClose = { showCamera = false }
        )
        return
    }

    pendingSendPreview?.let { preview ->
        ChatMediaSendPreviewDialog(
            preview = preview,
            recipientName = group?.name ?: "Group",
            onDismiss = { pendingSendPreview = null },
            onConfirmSend = { caption ->
                viewModel.sendGroupMedia(groupId, group, preview.uri, preview.type, caption)
                pendingSendPreview = null
            },
            onChangeMedia = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onConfirmSendUri = { rotatedUri, caption ->
                viewModel.sendGroupMedia(groupId, group, rotatedUri, preview.type, caption)
                pendingSendPreview = null
            }
        )
        return
    }

    previewImageMessage?.let { mediaMsg ->
        FullScreenChatImageViewerDialog(
            item = ViewerMediaItem(
                mediaUrl = mediaMsg.mediaUrl,
                type = MessageType.IMAGE,
                title = mediaMsg.senderName ?: group?.name ?: "Group Photo",
                subtitle = DateTimeUtils.formatMessageTime(mediaMsg.timestamp),
                caption = mediaMsg.text
            ),
            onDismiss = { previewImageMessage = null }
        )
        return
    }

    val palette = AppThemeTokens.current
    val headerColor = palette.headerColor

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = headerColor,
                    navigationIconContentColor = Color.White,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        modifier = Modifier.clickable(onClick = onOpenInfo),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(group?.name ?: "Group", group?.imageUrl, size = 38.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = group?.name ?: "Group",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${group?.memberIds?.size ?: 0} members · Tap for info",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                },
                actions = {
                    group?.let { currentGroup ->
                        if (onStartGroupVideoCall != null) {
                            IconButton(
                                onClick = { onStartGroupVideoCall(currentGroup) },
                                modifier = Modifier.testTag("group_video_call_button")
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = "Group video call")
                            }
                        }
                        if (onStartGroupVoiceCall != null) {
                            IconButton(
                                onClick = { onStartGroupVoiceCall(currentGroup) },
                                modifier = Modifier.testTag("group_voice_call_button")
                            ) {
                                Icon(Icons.Default.Call, contentDescription = "Group voice call")
                            }
                        }
                    }
                    IconButton(onClick = onOpenInfo, modifier = Modifier.testTag("group_info_button")) {
                        Icon(Icons.Default.Info, contentDescription = "Group info")
                    }
                }
            )
        }
    ) { innerPadding ->
        ChatDoodleWallpaper(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (activeGroupCall != null && onJoinGroupCall != null) {
                Surface(
                    color = OnlineEmerald,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJoinGroupCall(activeGroupCall.id) }
                        .testTag("group_live_call_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, tint = Color.White)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live group ${activeGroupCall.typeEnum.name.lowercase()} call",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "${activeGroupCall.activeParticipantIds.size.coerceAtLeast(1)} active · Tap to join",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.22f)
                        ) {
                            Text(
                                text = "JOIN",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(visible = !isOnline) {
                OfflineQueueBanner()
            }
            if (uploadProgress != null) {
                LinearProgressIndicator(progress = { uploadProgress ?: 0f }, color = palette.accentColor, modifier = Modifier.fillMaxWidth())
            }
            if (error != null) {
                ErrorBannerCard(error!!, onRetry = viewModel::clearError, modifier = Modifier.padding(12.dp))
            }

            Box(modifier = Modifier.weight(1f)) {
                when (val state = messagesState) {
                    is UiState.Loading -> LoadingStateBox("Loading group messages...")
                    is UiState.Error -> ErrorBannerCard(state.message, modifier = Modifier.padding(16.dp))
                    is UiState.Success -> {
                        val list = state.data
                        val readReceiptsEnabled = privateSettings?.readReceiptsEnabled ?: true
                        val unreadGroupReceiptCount = list.count {
                            it.senderId != viewModel.currentUserId &&
                                readReceiptsEnabled &&
                                viewModel.currentUserId !in it.readBy
                        }
                        LaunchedEffect(list.size, uploadingPreviewUri) {
                            if (list.isNotEmpty()) listState.animateScrollToItem(list.lastIndex)
                        }
                        LaunchedEffect(groupId, list.lastOrNull()?.id, unreadGroupReceiptCount, readReceiptsEnabled) {
                            if (list.isNotEmpty()) {
                                viewModel.markGroupMessagesAsRead(groupId, list)
                            }
                        }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(list, key = { it.id }) { msg ->
                                GroupMessageBubble(
                                    message = msg,
                                    currentUserId = viewModel.currentUserId,
                                    isMine = msg.senderId == viewModel.currentUserId,
                                    playbackState = playbackState,
                                    onOpenImage = { previewImageMessage = msg },
                                    onPlayVoice = { viewModel.toggleVoicePlayback(msg) },
                                    onSeekVoice = { fraction -> viewModel.seekVoicePlayback(msg, fraction) },
                                    onCycleVoiceSpeed = { viewModel.cycleVoicePlaybackSpeed() },
                                    onReply = { replyTarget = msg },
                                    onReact = { emoji -> viewModel.toggleReaction(groupId, msg, emoji) }
                                )
                            }
                            if (uploadingPreviewUri != null) {
                                item(key = "group_uploading_photo_preview") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp),
                                            color = palette.outgoingBubbleColor,
                                            modifier = Modifier.widthIn(max = 260.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = uploadingPreviewUri,
                                                    contentDescription = "Uploading group photo",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(180.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .matchParentSize()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color.Black.copy(alpha = 0.35f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    CircularProgressIndicator(
                                                        progress = { uploadProgress ?: 0.25f },
                                                        color = Color.White,
                                                        strokeWidth = 3.dp,
                                                        modifier = Modifier.size(36.dp)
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

            AnimatedVisibility(visible = replyTarget != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Replying to ${replyTarget?.senderName ?: "member"}", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = replyTarget?.text.orEmpty().ifBlank { "Media attachment" },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1
                            )
                        }
                        IconButton(onClick = { replyTarget = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel reply")
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                if (recordingState.isRecording) {
                    VoiceRecordingBar(
                        recordingState = recordingState,
                        onDiscard = viewModel::cancelVoiceRecording,
                        onPauseResume = {
                            if (recordingState.isPaused) {
                                viewModel.resumeVoiceRecording()
                            } else {
                                viewModel.pauseVoiceRecording()
                            }
                        },
                        onStopAndSend = {
                            val g = group
                            if (g != null) {
                                viewModel.stopAndSendVoiceRecording(g, replyTarget)
                                replyTarget = null
                            } else {
                                viewModel.cancelVoiceRecording()
                            }
                        }
                    )
                } else {
                    Surface(
                        tonalElevation = 3.dp,
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.testTag("group_attach_button")
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = "Share image")
                            }
                            IconButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) showCamera = true
                                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                },
                                modifier = Modifier.testTag("group_camera_button")
                            ) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = "Take photo")
                            }
                            OutlinedTextField(
                                value = composer,
                                onValueChange = { composer = it },
                                placeholder = { Text("Message group...") },
                                maxLines = 4,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.weight(1f).testTag("group_message_input")
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            if (composer.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        val g = group ?: return@IconButton
                                        viewModel.sendGroupMessage(g, composer, replyTarget)
                                        composer = ""
                                        replyTarget = null
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(palette.buttonColor)
                                        .testTag("group_send_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.RECORD_AUDIO
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) viewModel.startVoiceRecording()
                                        else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(palette.buttonColor)
                                        .testTag("group_voice_record_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Mic,
                                        contentDescription = "Record voice message",
                                        tint = Color.White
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupMessageBubble(
    message: GroupMessage,
    currentUserId: String,
    isMine: Boolean,
    playbackState: VoicePlaybackState,
    onOpenImage: () -> Unit,
    onPlayVoice: () -> Unit,
    onSeekVoice: (Float) -> Unit,
    onCycleVoiceSpeed: () -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit
) {
    val palette = AppThemeTokens.current
    val isDark = palette.isDark
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }
    val shape = if (isMine) {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp)
    }
    val bubbleColor = if (isMine) palette.outgoingBubbleColor else palette.incomingBubbleColor
    val textColor = if (isDark) Color(0xFFE9EDEF) else DeepIndigoInk
    val metaColor = if (isDark) MutedSlateDark else MutedSlateLight
    val isCaptionlessImage = !message.isDeleted && message.messageType == MessageType.IMAGE && message.text.isBlank()
    val padH = if (!message.isDeleted && message.messageType == MessageType.IMAGE) 4.dp else 14.dp
    val padV = if (!message.isDeleted && message.messageType == MessageType.IMAGE) 4.dp else 10.dp

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Box {
            Surface(
                shape = shape,
                shadowElevation = 0.8.dp,
                color = bubbleColor,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(shape)
                    .combinedClickable(
                        onClick = {
                            if (message.messageType == MessageType.IMAGE) {
                                onOpenImage()
                            } else if (message.messageType == MessageType.VOICE || message.messageType == MessageType.AUDIO) {
                                onPlayVoice()
                            }
                        },
                        onLongClick = {
                            if (!message.isDeleted) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                showMenu = true
                            }
                        }
                    )
            ) {
                Column(modifier = Modifier.padding(horizontal = padH, vertical = padV)) {
                    if (!isMine && !message.senderName.isNullOrBlank()) {
                        Text(
                            text = message.senderName,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accentColor,
                            modifier = if (padH == 4.dp) Modifier.padding(horizontal = 8.dp, vertical = 2.dp) else Modifier
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    if (!message.replyToText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = if (padH == 4.dp) 4.dp else 0.dp,
                                    end = if (padH == 4.dp) 4.dp else 0.dp,
                                    bottom = 6.dp
                                )
                        ) {
                            Text(
                                text = "${message.replyToSender ?: ""}: ${message.replyToText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor,
                                maxLines = 2,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                    when (message.messageType) {
                        MessageType.IMAGE -> {
                            if (!message.mediaUrl.isNullOrBlank()) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    AsyncImage(
                                        model = message.mediaUrl,
                                        contentDescription = "Group photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 160.dp, max = 240.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    if (isCaptionlessImage) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color.Black.copy(alpha = 0.52f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            ) {
                                                Text(
                                                    text = DateTimeUtils.formatMessageTime(message.timestamp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White
                                                )
                                                if (isMine) {
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    DeliveryTickIcon(
                                                        status = message.status,
                                                        tintDefault = Color.White,
                                                        pendingSync = message.pendingSync,
                                                        modifier = Modifier.testTag("group_message_delivery_status_${message.id}")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (message.text.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    RichMessageTextWithLinkCard(
                                        text = message.text,
                                        textColor = textColor,
                                        metaColor = metaColor,
                                        accentColor = palette.accentColor,
                                        isDark = isDark,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                }
                            }
                        }
                        MessageType.VOICE, MessageType.AUDIO -> {
                            VoiceMessageBubbleContent(
                                messageId = message.id,
                                durationMs = message.voiceDurationMs,
                                label = if (message.messageType == MessageType.AUDIO) message.mediaName else null,
                                playbackState = playbackState,
                                textColor = textColor,
                                metaColor = metaColor,
                                onTogglePlay = onPlayVoice,
                                onSeek = onSeekVoice,
                                onCycleSpeed = onCycleVoiceSpeed
                            )
                        }
                        else -> {
                            RichMessageTextWithLinkCard(
                                text = message.text,
                                textColor = textColor,
                                metaColor = metaColor,
                                accentColor = palette.accentColor,
                                isDark = isDark
                            )
                        }
                    }
                    if (!isCaptionlessImage) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(horizontal = if (padH == 4.dp) 6.dp else 0.dp)
                        ) {
                            Text(
                                text = DateTimeUtils.formatMessageTime(message.timestamp),
                                style = MaterialTheme.typography.labelSmall,
                                color = metaColor
                            )
                            if (isMine) {
                                DeliveryTickIcon(
                                    status = message.status,
                                    tintDefault = metaColor,
                                    pendingSync = message.pendingSync,
                                    modifier = Modifier.testTag("group_message_delivery_status_${message.id}")
                                )
                            }
                        }
                    }
                }
            }

            MessageReactionActionMenu(
                expanded = showMenu,
                messageId = message.id,
                selectedEmoji = message.reactions[currentUserId],
                onDismiss = { showMenu = false },
                onReact = onReact
            ) {
                DropdownMenuItem(
                    text = { Text("Reply") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, null) },
                    onClick = { showMenu = false; onReply() }
                )
            }
        }

        if (!message.isDeleted && message.reactions.isNotEmpty()) {
            MessageReactionsRow(
                messageId = message.id,
                reactions = message.reactions,
                currentUserId = currentUserId,
                isMine = isMine,
                onToggleReaction = onReact
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInfoScreen(
    groupId: String,
    viewModel: GroupsViewModel,
    onBack: () -> Unit,
    onExitedGroup: () -> Unit,
    onStartGroupVideoCall: ((GroupChat) -> Unit)? = null,
    onStartGroupVoiceCall: ((GroupChat) -> Unit)? = null
) {
    val groupFlow = remember(groupId) { viewModel.observeGroup(groupId) }
    val group by groupFlow.collectAsStateWithLifecycle()
    val usersMap by viewModel.allUsers.collectAsStateWithLifecycle()

    var showAddMember by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }

    val g = group
    val isAdmin = g != null && viewModel.currentUserId in g.adminIds

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = AppThemeTokens.current.headerColor,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Group Info") }
            )
        }
    ) { innerPadding ->
        if (g == null) {
            LoadingStateBox("Loading group details...", modifier = Modifier.padding(innerPadding))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        UserAvatar(g.name, g.imageUrl, size = 86.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(g.name, style = MaterialTheme.typography.headlineMedium)
                        if (!g.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(g.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (onStartGroupVideoCall != null || onStartGroupVoiceCall != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (onStartGroupVideoCall != null) {
                                    Button(
                                        onClick = { onStartGroupVideoCall(g) },
                                        modifier = Modifier.weight(1f).testTag("group_info_video_call_button")
                                    ) {
                                        Icon(Icons.Default.Videocam, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Video Call")
                                    }
                                }
                                if (onStartGroupVoiceCall != null) {
                                    OutlinedButton(
                                        onClick = { onStartGroupVoiceCall(g) },
                                        modifier = Modifier.weight(1f).testTag("group_info_voice_call_button")
                                    ) {
                                        Icon(Icons.Default.Call, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Voice Call")
                                    }
                                }
                            }
                        }
                        if (isAdmin) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(onClick = { showEditDialog = true }) {
                                Text("Edit Group Details")
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Members (${g.memberIds.size})", style = MaterialTheme.typography.titleMedium)
                        if (isAdmin) {
                            TextButton(onClick = { showAddMember = true }) {
                                Icon(Icons.Default.PersonAdd, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add")
                            }
                        }
                    }
                }

                items(g.memberIds, key = { it }) { memberId ->
                    val member = usersMap[memberId]
                    val memberIsAdmin = memberId in g.adminIds
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatar(member?.displayName ?: "Member", member?.photoUrl, size = 44.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (memberId == viewModel.currentUserId) "You" else (member?.displayName ?: memberId),
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (memberIsAdmin) {
                                Text("Admin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        if (isAdmin && memberId != viewModel.currentUserId) {
                            IconButton(onClick = { viewModel.toggleAdmin(g.id, memberId, !memberIsAdmin) }) {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = "Toggle admin")
                            }
                            IconButton(onClick = { viewModel.removeMember(g.id, memberId) }) {
                                Icon(Icons.Default.PersonRemove, contentDescription = "Remove member", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { viewModel.leaveGroup(g, onExitedGroup) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Leave Group")
                    }
                    if (isAdmin) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { viewModel.deleteGroup(g.id, onExitedGroup) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Delete Group")
                        }
                    }
                }
            }
        }
    }

    if (showAddMember && g != null) {
        val candidates = usersMap.values.filter { it.uid !in g.memberIds }
        AlertDialog(
            onDismissRequest = { showAddMember = false },
            title = { Text("Add Member") },
            text = {
                LazyColumn(modifier = Modifier.height(220.dp)) {
                    items(candidates, key = { it.uid }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.addMember(g.id, user.uid)
                                    showAddMember = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(user.displayName, user.photoUrl, size = 38.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(user.displayName)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddMember = false }) { Text("Done") } }
        )
    }

    if (showEditDialog && g != null) {
        var newName by remember { mutableStateOf(g.name) }
        var newDesc by remember { mutableStateOf(g.description.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Name") })
                    OutlinedTextField(value = newDesc, onValueChange = { newDesc = it }, label = { Text("Description") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateGroupInfo(g.id, newName, newDesc)
                    showEditDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditDialog = false }) { Text("Cancel") } }
        )
    }
}

package com.example.messaging

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ManojSonaliApp
import com.example.R
import com.example.domain.model.ChatMessage
import com.example.domain.model.DeliveryStatus
import com.example.domain.model.MessageType
import com.example.domain.model.UiState
import com.example.domain.model.UserProfile
import com.example.presentation.components.AnimatedTypingDots
import com.example.presentation.components.ChatDoodleWallpaper
import com.example.presentation.components.DeliveryTickIcon
import com.example.presentation.components.ErrorBannerCard
import com.example.presentation.components.LoadingStateBox
import com.example.presentation.components.OfflineQueueBanner
import com.example.presentation.components.TypingIndicatorBubble
import com.example.presentation.components.UserAvatar
import com.example.presentation.components.VoiceMessageBubbleContent
import com.example.presentation.components.VoiceRecordingBar
import com.example.profile.PeerFullScreenPhotoDialog
import com.example.profile.PeerProfileInfoDialog
import com.example.profile.PeerProfileTarget
import com.example.ui.theme.AppThemeTokens
import com.example.ui.theme.DeepIndigoInk
import com.example.ui.theme.MutedSlateDark
import com.example.ui.theme.MutedSlateLight
import com.example.utils.DateTimeUtils
import com.example.utils.VoicePlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatDetailScreen(
    viewModel: ChatDetailViewModel,
    onBack: () -> Unit,
    onStartVoiceCall: (UserProfile) -> Unit,
    onStartVideoCall: (UserProfile) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as? ManojSonaliApp
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel.chatId) {
        app?.container?.notificationMonitor?.setActiveChat(viewModel.chatId)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.clearTyping()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.clearTyping(detached = true)
            app?.container?.notificationMonitor?.setActiveChat(null)
            viewModel.cancelVoiceRecording()
            app?.container?.voiceRecorderPlayer?.stopPlayback()
        }
    }
    val chatRoom by viewModel.chatRoom.collectAsStateWithLifecycle()
    val peerUser by viewModel.peerUser.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val isPeerTyping by viewModel.isPeerTyping.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()
    val editingMessage by viewModel.editingMessage.collectAsStateWithLifecycle()
    val uploadProgress by viewModel.uploadProgress.collectAsStateWithLifecycle()
    val uploadingPreviewUri by viewModel.uploadingPreviewUri.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val recordingState by viewModel.voiceRecordingState.collectAsStateWithLifecycle()
    val playbackState by viewModel.voicePlaybackState.collectAsStateWithLifecycle()
    val isOnline by (app?.container?.connectivityObserver?.isOnline
        ?: kotlinx.coroutines.flow.MutableStateFlow(true)).collectAsStateWithLifecycle()

    LaunchedEffect(playbackState.errorMessage) {
        val msg = playbackState.errorMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.clearVoicePlaybackError()
    }

    var showAttachSheet by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    var showPeerInfoDialog by remember { mutableStateOf(false) }
    var showPeerFullPhoto by remember { mutableStateOf(false) }
    var forwardTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var previewMediaMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var pendingPreviewUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPreviewTypeName by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingSendPreview = remember(pendingPreviewUriString, pendingPreviewTypeName) {
        val uriStr = pendingPreviewUriString ?: return@remember null
        val parsedUri = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return@remember null
        val type = pendingPreviewTypeName?.let { runCatching { MessageType.valueOf(it) }.getOrNull() }
            ?: MessageType.IMAGE
        PendingChatMediaPreview(parsedUri, type)
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val composerFocusRequester = remember { FocusRequester() }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(replyingTo?.id, editingMessage?.id) {
        if (replyingTo != null || editingMessage != null) {
            runCatching { composerFocusRequester.requestFocus() }
        }
    }

    val palette = AppThemeTokens.current
    val isDark = palette.isDark
    val headerColor = palette.headerColor

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingPreviewUriString = uri.toString()
            pendingPreviewTypeName = MessageType.IMAGE.name
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingPreviewUriString = uri.toString()
            pendingPreviewTypeName = MessageType.VIDEO.name
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.sendMediaUri(uri, MessageType.DOCUMENT)
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.sendMediaUri(uri, MessageType.AUDIO)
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
                pendingPreviewUriString = uri.toString()
                pendingPreviewTypeName = MessageType.IMAGE.name
            },
            onClose = { showCamera = false }
        )
        return
    }

    pendingSendPreview?.let { preview ->
        ChatMediaSendPreviewDialog(
            preview = preview,
            recipientName = peerUser?.displayName ?: "Conversation",
            onDismiss = {
                pendingPreviewUriString = null
                pendingPreviewTypeName = null
            },
            onConfirmSend = { caption ->
                viewModel.sendMediaUri(preview.uri, preview.type, caption)
                pendingPreviewUriString = null
                pendingPreviewTypeName = null
            },
            onChangeMedia = {
                if (preview.type == MessageType.VIDEO) {
                    videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                } else {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            },
            onConfirmSendUri = { rotatedUri, caption ->
                viewModel.sendMediaUri(rotatedUri, preview.type, caption)
                pendingPreviewUriString = null
                pendingPreviewTypeName = null
            }
        )
        return
    }

    previewMediaMessage?.let { mediaMsg ->
        val senderLabel = if (mediaMsg.senderId == viewModel.currentUserId) {
            "You"
        } else {
            peerUser?.displayName ?: mediaMsg.senderName ?: "Media"
        }
        FullScreenChatImageViewerDialog(
            item = ViewerMediaItem(
                mediaUrl = mediaMsg.mediaUrl,
                type = mediaMsg.messageType,
                title = senderLabel,
                subtitle = DateTimeUtils.formatMessageTime(mediaMsg.timestamp),
                caption = mediaMsg.text
            ),
            onDismiss = { previewMediaMessage = null },
            onDownload = {
                viewModel.downloadMediaToCache(mediaMsg) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDelete = if (mediaMsg.senderId == viewModel.currentUserId && !mediaMsg.isDeleted) {
                {
                    val target = mediaMsg
                    previewMediaMessage = null
                    viewModel.deleteMessage(target)
                }
            } else null
        )
        return
    }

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
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showPeerFullPhoto = true }
                                .testTag("chat_header_avatar_button")
                        ) {
                            UserAvatar(
                                name = peerUser?.displayName ?: "Contact",
                                photoUrl = peerUser?.photoUrl,
                                size = 38.dp,
                                isOnline = peerUser?.online == true
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showPeerInfoDialog = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("chat_header_profile_button")
                        ) {
                            Text(
                                text = peerUser?.displayName ?: "Conversation",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isPeerTyping) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.testTag("chat_typing_status")
                                ) {
                                    AnimatedTypingDots(
                                        color = Color.White,
                                        dotSize = 4.dp,
                                        spacing = 3.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.chat_typing_label),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = Color.White.copy(alpha = 0.95f)
                                    )
                                }
                            } else {
                                Text(
                                    text = when {
                                        peerUser?.online == true -> "online"
                                        peerUser?.lastSeen != null -> "last seen ${DateTimeUtils.formatLastSeen(peerUser?.lastSeen)}"
                                        else -> "Manoj & Sonali"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                },
                actions = {
                    peerUser?.let { peer ->
                        IconButton(
                            onClick = { onStartVideoCall(peer) },
                            modifier = Modifier.testTag("chat_video_call_button")
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = "Video call")
                        }
                        IconButton(
                            onClick = { onStartVoiceCall(peer) },
                            modifier = Modifier.testTag("chat_voice_call_button")
                        ) {
                            Icon(Icons.Default.Call, contentDescription = "Voice call")
                        }
                    }
                    Box {
                        IconButton(onClick = { showTopMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Chat options")
                        }
                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.view_contact_menu)) },
                                onClick = {
                                    showTopMenu = false
                                    showPeerInfoDialog = true
                                },
                                modifier = Modifier.testTag("chat_menu_view_contact")
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.view_profile_photo_menu)) },
                                onClick = {
                                    showTopMenu = false
                                    showPeerFullPhoto = true
                                },
                                modifier = Modifier.testTag("chat_menu_view_photo")
                            )
                            DropdownMenuItem(
                                text = { Text("Attach Media") },
                                onClick = {
                                    showTopMenu = false
                                    showAttachSheet = true
                                }
                            )
                            peerUser?.let { peer ->
                                DropdownMenuItem(
                                    text = { Text("Voice Call") },
                                    onClick = {
                                        showTopMenu = false
                                        onStartVoiceCall(peer)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Video Call") },
                                    onClick = {
                                        showTopMenu = false
                                        onStartVideoCall(peer)
                                    }
                                )
                            }
                        }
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
                AnimatedVisibility(visible = !isOnline) {
                    OfflineQueueBanner()
                }
                if (uploadProgress != null) {
                    LinearProgressIndicator(
                        progress = { uploadProgress ?: 0f },
                        color = palette.accentColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (actionError != null) {
                    ErrorBannerCard(
                        message = actionError!!,
                        onRetry = viewModel::clearError,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (val state = messagesState) {
                        is UiState.Loading -> LoadingStateBox("Loading chat history...")
                        is UiState.Error -> ErrorBannerCard(state.message, modifier = Modifier.padding(16.dp))
                        is UiState.Success -> {
                            val msgs = state.data
                            val hasOlderButton = msgs.size >= 40
                            val bottomScrollIndex = ((if (hasOlderButton) 1 else 0) + msgs.size - if (isPeerTyping) 0 else 1).coerceAtLeast(0)
                            val lastMessageId = msgs.lastOrNull()?.id
                            val readReceiptsEnabled = privateSettings?.readReceiptsEnabled ?: true
                            val pendingReceiptCount = msgs.count {
                                it.senderId != viewModel.currentUserId &&
                                    (it.status != DeliveryStatus.READ || (readReceiptsEnabled && viewModel.currentUserId !in it.readBy))
                            }
                            val unreadCount = chatRoom?.unreadFor(viewModel.currentUserId) ?: 0

                            LaunchedEffect(msgs.size, lastMessageId, uploadingPreviewUri) {
                                if (msgs.isNotEmpty() || uploadingPreviewUri != null) {
                                    listState.animateScrollToItem(bottomScrollIndex)
                                }
                            }

                            LaunchedEffect(lastMessageId, pendingReceiptCount, unreadCount, readReceiptsEnabled) {
                                if (msgs.isNotEmpty()) {
                                    viewModel.markMessagesAsRead(msgs)
                                }
                            }

                            LaunchedEffect(isPeerTyping) {
                                if (isPeerTyping && msgs.isNotEmpty()) {
                                    val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                    val totalItems = listState.layoutInfo.totalItemsCount
                                    if (totalItems <= 10 || lastVisible >= (totalItems - 3)) {
                                        listState.animateScrollToItem(bottomScrollIndex)
                                    }
                                }
                            }

                            if (msgs.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                        tonalElevation = 1.dp,
                                        modifier = Modifier.align(Alignment.Center)
                                    ) {
                                        Text(
                                            text = "Say hello to start this conversation.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                                        )
                                    }
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = isPeerTyping,
                                        enter = fadeIn() + expandVertically(),
                                        exit = fadeOut() + shrinkVertically(),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(horizontal = 10.dp, vertical = 10.dp)
                                    ) {
                                        TypingIndicatorBubble(
                                            peerName = peerUser?.displayName ?: "Contact",
                                            peerPhotoUrl = peerUser?.photoUrl
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (hasOlderButton) {
                                        item {
                                            TextButton(
                                                onClick = viewModel::loadOlderMessages,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text("Load older messages")
                                            }
                                        }
                                    }

                                    itemsIndexed(msgs, key = { _, m -> m.id }) { index, msg ->
                                        val dateLabel = formatDaySeparator(msg.timestamp?.toDate())
                                        val prevLabel = if (index > 0) formatDaySeparator(msgs[index - 1].timestamp?.toDate()) else null
                                        if (dateLabel != null && dateLabel != prevLabel) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White.copy(alpha = 0.92f),
                                                    shadowElevation = 0.5.dp
                                                ) {
                                                    Text(
                                                        text = dateLabel,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }

                                        val isMine = msg.senderId == viewModel.currentUserId
                                        ChatMessageBubble(
                                            message = msg,
                                            currentUserId = viewModel.currentUserId,
                                            isMine = isMine,
                                            isHighlighted = highlightedMessageId == msg.id,
                                            playbackState = playbackState,
                                            onPlayVoice = { viewModel.toggleVoicePlayback(msg) },
                                            onSeekVoice = { fraction -> viewModel.seekVoicePlayback(msg, fraction) },
                                            onCycleVoiceSpeed = { viewModel.cycleVoicePlaybackSpeed() },
                                            onOpenMedia = { previewMediaMessage = msg },
                                            onJumpToReplySource = { replyId ->
                                                val targetIndex = msgs.indexOfFirst { it.id == replyId }
                                                if (targetIndex >= 0) {
                                                    val scrollPos = (if (hasOlderButton) 1 else 0) + targetIndex
                                                    coroutineScope.launch {
                                                        listState.animateScrollToItem(scrollPos)
                                                        highlightedMessageId = replyId
                                                        delay(1400L)
                                                        if (highlightedMessageId == replyId) {
                                                            highlightedMessageId = null
                                                        }
                                                    }
                                                }
                                            },
                                            onReply = { viewModel.startReply(msg) },
                                            onForward = { forwardTargetMessage = msg },
                                            onEdit = { viewModel.startEdit(msg) },
                                            onDelete = { viewModel.deleteMessage(msg) },
                                            onReact = { emoji -> viewModel.toggleReaction(msg, emoji) },
                                            onCopy = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Message", msg.text))
                                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }

                                    if (uploadingPreviewUri != null) {
                                        item(key = "uploading_photo_preview") {
                                            Box(
                                                modifier = Modifier.fillMaxWidth(),
                                                contentAlignment = Alignment.CenterEnd
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(
                                                        topStart = 16.dp,
                                                        topEnd = 16.dp,
                                                        bottomStart = 16.dp,
                                                        bottomEnd = 4.dp
                                                    ),
                                                    color = palette.outgoingBubbleColor,
                                                    shadowElevation = 0.8.dp,
                                                    modifier = Modifier.widthIn(max = 260.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier.padding(4.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        AsyncImage(
                                                            model = uploadingPreviewUri,
                                                            contentDescription = "Uploading photo preview",
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(190.dp)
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
                                                                modifier = Modifier.size(38.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    item(key = "typing_indicator_footer") {
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = isPeerTyping,
                                            enter = fadeIn() + expandVertically(),
                                            exit = fadeOut() + shrinkVertically()
                                        ) {
                                            TypingIndicatorBubble(
                                                peerName = peerUser?.displayName ?: "Contact",
                                                peerPhotoUrl = peerUser?.photoUrl,
                                                modifier = Modifier.padding(top = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Reply or Edit bar anchored above text input field
                val activeReply = replyingTo
                val activeEdit = editingMessage
                val anchorTitle = when {
                    activeEdit != null -> "Editing message"
                    activeReply != null -> stringResource(
                        R.string.replying_to_prefix,
                        ReplyQuoteHelper.resolveAnchorSenderLabel(
                            senderId = activeReply.senderId,
                            senderName = activeReply.senderName,
                            currentUserId = viewModel.currentUserId,
                            fallbackPeerName = peerUser?.displayName
                        )
                    )
                    else -> ""
                }
                val anchorSnippet = when {
                    activeEdit != null -> activeEdit.text
                    activeReply != null -> ReplyQuoteHelper.fromChatMessage(activeReply)
                    else -> ""
                }
                val anchorThumbnail = activeReply?.takeIf { it.messageType == MessageType.IMAGE }?.mediaUrl

                ReplyAnchorBar(
                    visible = activeReply != null || activeEdit != null,
                    title = anchorTitle,
                    snippet = anchorSnippet,
                    thumbnailUrl = anchorThumbnail,
                    isEditing = activeEdit != null,
                    bannerTestTag = "chat_reply_preview_banner",
                    cancelButtonTestTag = "chat_cancel_reply_button",
                    onCancel = viewModel::cancelReplyOrEdit
                )

                // Quick Emoji Strip
                AnimatedVisibility(visible = showEmojiBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("😀", "❤️", "🙏", "👍", "🔥", "🎉", "🥳", "✨").forEach { emoji ->
                            Text(
                                text = emoji,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { viewModel.onComposerChanged(composerText + emoji) }
                                    .padding(6.dp)
                            )
                        }
                    }
                }

                // Showcase #5 floating pill composer + emerald Mic/Send circular button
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
                            onStopAndSend = viewModel::stopAndSendVoiceRecording
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Surface(
                                shape = RoundedCornerShape(26.dp),
                                color = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White,
                                shadowElevation = 1.5.dp,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = { showEmojiBar = !showEmojiBar },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.SentimentSatisfiedAlt,
                                            contentDescription = "Emojis",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (composerText.isEmpty()) {
                                            Text(
                                                text = "Type a message...",
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            )
                                        }
                                        BasicTextField(
                                            value = composerText,
                                            onValueChange = viewModel::onComposerChanged,
                                            maxLines = 4,
                                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorBrush = SolidColor(palette.accentColor),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(composerFocusRequester)
                                                .testTag("chat_message_input")
                                        )
                                    }

                                    IconButton(
                                        onClick = { showAttachSheet = true },
                                        modifier = Modifier.size(40.dp).testTag("chat_attach_button")
                                    ) {
                                        Icon(
                                            Icons.Default.AttachFile,
                                            contentDescription = "Attach media",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context, Manifest.permission.CAMERA
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) showCamera = true
                                            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        },
                                        modifier = Modifier.size(40.dp).testTag("chat_camera_button")
                                    ) {
                                        Icon(
                                            Icons.Default.PhotoCamera,
                                            contentDescription = "Take photo",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            if (composerText.isNotBlank()) {
                                IconButton(
                                    onClick = viewModel::sendTextMessage,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(palette.buttonColor)
                                        .testTag("chat_send_button")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Send",
                                        tint = Color.White
                                    )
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
                                        .testTag("chat_voice_record_button")
                                ) {
                                    Icon(
                                        Icons.Default.Mic,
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

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Share Media & Files", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachOptionItem(Icons.Default.CameraAlt, "Camera") {
                        showAttachSheet = false
                        val granted = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) showCamera = true
                        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                    AttachOptionItem(Icons.Default.Image, "Photo") {
                        showAttachSheet = false
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    AttachOptionItem(Icons.Default.VideoLibrary, "Video") {
                        showAttachSheet = false
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachOptionItem(Icons.Default.Description, "Document") {
                        showAttachSheet = false
                        documentPicker.launch(arrayOf("application/pdf", "text/plain", "application/*"))
                    }
                    AttachOptionItem(Icons.Default.AudioFile, "Audio") {
                        showAttachSheet = false
                        audioPicker.launch(arrayOf("audio/*"))
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    forwardTargetMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { forwardTargetMessage = null },
            title = { Text("Forward message to") },
            text = {
                LazyColumn(modifier = Modifier.height(260.dp)) {
                    itemsIndexed(allUsers.filter { it.uid != viewModel.currentUserId }, key = { _, u -> u.uid }) { _, user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.forwardMessage(msg, user)
                                    forwardTargetMessage = null
                                    Toast.makeText(context, "Forwarded to ${user.displayName}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UserAvatar(user.displayName, user.photoUrl, size = 38.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(user.displayName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardTargetMessage = null }) { Text("Cancel") }
            }
        )
    }

    val peerTarget = peerUser?.let { PeerProfileTarget.fromUserProfile(it) }
        ?: PeerProfileTarget(
            uid = chatRoom?.peerId(viewModel.currentUserId).orEmpty(),
            displayName = "Conversation"
        )

    if (showPeerInfoDialog) {
        PeerProfileInfoDialog(
            target = peerTarget,
            onDismiss = { showPeerInfoDialog = false },
            onVoiceCall = peerUser?.let { peer ->
                {
                    showPeerInfoDialog = false
                    onStartVoiceCall(peer)
                }
            },
            onVideoCall = peerUser?.let { peer ->
                {
                    showPeerInfoDialog = false
                    onStartVideoCall(peer)
                }
            }
        )
    }

    if (showPeerFullPhoto) {
        PeerFullScreenPhotoDialog(
            displayName = peerTarget.displayName,
            photoUrl = peerTarget.photoUrl,
            subtitle = when {
                peerTarget.online -> "online"
                peerTarget.lastSeen != null -> "last seen ${DateTimeUtils.formatLastSeen(peerTarget.lastSeen)}"
                else -> null
            },
            onDismiss = { showPeerFullPhoto = false }
        )
    }
}

private fun formatDaySeparator(date: Date?): String? {
    date ?: return null
    val cal = Calendar.getInstance().apply { time = date }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    return when {
        cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "Today"
        cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
        else -> SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(date)
    }
}

@Composable
private fun AttachOptionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(54.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    currentUserId: String,
    isMine: Boolean,
    isHighlighted: Boolean = false,
    playbackState: VoicePlaybackState,
    onPlayVoice: () -> Unit,
    onSeekVoice: (Float) -> Unit,
    onCycleVoiceSpeed: () -> Unit,
    onOpenMedia: () -> Unit,
    onJumpToReplySource: (String) -> Unit,
    onReply: () -> Unit,
    onForward: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReact: (String) -> Unit,
    onCopy: () -> Unit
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

    SwipeToReplyContainer(
        enabled = !message.isDeleted,
        onReply = onReply,
        modifier = Modifier.testTag("chat_swipe_reply_${message.id}")
    ) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Box {
            val isCaptionlessImage = !message.isDeleted &&
                message.messageType == MessageType.IMAGE &&
                message.text.isBlank()

            Surface(
                shape = shape,
                shadowElevation = 0.8.dp,
                color = bubbleColor,
                border = if (isHighlighted) BorderStroke(2.dp, palette.accentColor) else null,
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(shape)
                    .combinedClickable(
                        onClick = {
                            if (!message.isDeleted) {
                                if (message.messageType == MessageType.IMAGE || message.messageType == MessageType.VIDEO) {
                                    onOpenMedia()
                                } else if (message.messageType == MessageType.VOICE || message.messageType == MessageType.AUDIO) {
                                    onPlayVoice()
                                }
                            }
                        },
                        onLongClick = {
                            if (!message.isDeleted) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                showMenu = true
                            }
                        }
                    )
                    .testTag("chat_message_bubble_${message.id}")
            ) {
                val outerPadH = if (!message.isDeleted && message.messageType == MessageType.IMAGE) 4.dp else 12.dp
                val outerPadV = if (!message.isDeleted && message.messageType == MessageType.IMAGE) 4.dp else 8.dp
                Column(modifier = Modifier.padding(horizontal = outerPadH, vertical = outerPadV)) {
                    if (message.forwarded) {
                        Text(
                            text = "Forwarded",
                            style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
                            color = metaColor,
                            modifier = if (outerPadH == 4.dp) Modifier.padding(horizontal = 8.dp, vertical = 2.dp) else Modifier
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }

                    if (!message.isDeleted && !message.replyToText.isNullOrBlank()) {
                        QuotedReplyBubbleBlock(
                            senderName = if (message.replyToId != null && message.senderId == currentUserId && message.replyToSender.isNullOrBlank()) {
                                "Reply"
                            } else {
                                message.replyToSender
                            },
                            replyText = message.replyToText,
                            textColor = textColor,
                            isDark = isDark,
                            accentColor = palette.accentColor,
                            onClick = message.replyToId?.let { sourceId -> { onJumpToReplySource(sourceId) } },
                            modifier = Modifier
                                .padding(
                                    start = if (outerPadH == 4.dp) 4.dp else 0.dp,
                                    end = if (outerPadH == 4.dp) 4.dp else 0.dp,
                                    bottom = 6.dp
                                )
                                .testTag("chat_message_quoted_reply_${message.id}")
                        )
                    }

                    if (message.isDeleted) {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = metaColor
                        )
                    } else {
                        when (message.messageType) {
                            MessageType.IMAGE -> {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    AsyncImage(
                                        model = message.mediaUrl,
                                        contentDescription = "Shared image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 165.dp, max = 250.dp)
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
                                                        modifier = Modifier.testTag("message_delivery_status_${message.id}")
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
                            MessageType.VIDEO -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.Black.copy(alpha = 0.28f),
                                    modifier = Modifier.fillMaxWidth().height(124.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Play video", tint = Color.White, modifier = Modifier.size(44.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = message.text.ifBlank { message.mediaName ?: "Video" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = textColor
                                )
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
                            MessageType.DOCUMENT -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable(onClick = onOpenMedia)
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, tint = palette.accentColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = message.mediaName ?: "Document",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = textColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = DateTimeUtils.formatBytes(message.mediaSizeBytes ?: 0L),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor
                                        )
                                    }
                                }
                            }
                            MessageType.TEXT -> {
                                RichMessageTextWithLinkCard(
                                    text = message.text,
                                    textColor = textColor,
                                    metaColor = metaColor,
                                    accentColor = palette.accentColor,
                                    isDark = isDark
                                )
                            }
                        }
                    }

                    if (!isCaptionlessImage) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(horizontal = if (outerPadH == 4.dp) 6.dp else 0.dp)
                        ) {
                            if (message.editedAt != null && !message.isDeleted) {
                                Text(
                                    text = "edited · ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaColor
                                )
                            }
                            Text(
                                text = DateTimeUtils.formatMessageTime(message.timestamp),
                                style = MaterialTheme.typography.labelSmall,
                                color = metaColor
                            )
                            if (isMine) {
                                Spacer(modifier = Modifier.width(4.dp))
                                DeliveryTickIcon(
                                    status = message.status,
                                    tintDefault = metaColor,
                                    pendingSync = message.pendingSync,
                                    modifier = Modifier.testTag("message_delivery_status_${message.id}")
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
                    text = { Text(stringResource(R.string.reply_action)) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, null) },
                    onClick = { showMenu = false; onReply() },
                    modifier = Modifier.testTag("chat_message_reply_action_${message.id}")
                )
                DropdownMenuItem(
                    text = { Text("Forward") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, null) },
                    onClick = { showMenu = false; onForward() }
                )
                if (message.text.isNotBlank()) {
                    DropdownMenuItem(
                        text = { Text("Copy") },
                        onClick = { showMenu = false; onCopy() }
                    )
                }
                if (isMine && message.messageType == MessageType.TEXT) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { showMenu = false; onEdit() }
                    )
                }
                if (isMine) {
                    DropdownMenuItem(
                        text = { Text("Delete for everyone") },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { showMenu = false; onDelete() }
                    )
                }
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
}

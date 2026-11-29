package com.example.calls

import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.CallSession
import com.example.domain.model.CallStatus
import com.example.domain.model.CallType
import com.example.domain.model.UserProfile
import com.example.presentation.components.UserAvatar
import com.example.ui.theme.AppThemeTokens
import com.example.ui.theme.DangerRose
import com.example.ui.theme.OnlineEmerald
import com.example.utils.DateTimeUtils
import kotlinx.coroutines.delay
import org.webrtc.SurfaceViewRenderer

@Composable
fun GroupActiveCallContent(
    session: CallSession,
    viewModel: CallsViewModel,
    hasAudioPermission: Boolean,
    hasCameraPermission: Boolean,
    onLeaveOrClose: () -> Unit
) {
    val usersMap by viewModel.usersMap.collectAsStateWithLifecycle()
    val signalsFlow = remember(session.id) { viewModel.observeGroupSignals(session.id) }
    val signals by signalsFlow.collectAsStateWithLifecycle()
    val isMuted by viewModel.isGroupMuted.collectAsStateWithLifecycle()
    val isCameraEnabled by viewModel.isGroupCameraEnabled.collectAsStateWithLifecycle()
    val isSpeaker by viewModel.isGroupSpeakerOn.collectAsStateWithLifecycle()
    val connState by viewModel.groupConnectionState.collectAsStateWithLifecycle()
    val remoteTrackAvailability by viewModel.groupRemoteTrackAvailability.collectAsStateWithLifecycle()

    val isVideo = session.typeEnum == CallType.VIDEO
    val isJoined = viewModel.currentUserId in session.activeParticipantIds ||
        session.callerId == viewModel.currentUserId
    val isIncomingPrompt = !isJoined &&
        (session.statusEnum == CallStatus.RINGING || session.statusEnum == CallStatus.ACCEPTED)

    var localRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var elapsedSeconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isIncomingPrompt, session.id) {
        if (isIncomingPrompt) {
            viewModel.startIncomingRingtone(session.id)
        } else {
            viewModel.stopIncomingRingtone(session.id)
        }
    }

    LaunchedEffect(session.statusEnum, isJoined) {
        if (isJoined && session.statusEnum == CallStatus.ACCEPTED) {
            while (true) {
                delay(1000L)
                elapsedSeconds++
            }
        }
    }

    LaunchedEffect(
        session.id,
        session.activeParticipantIds,
        signals,
        hasAudioPermission,
        hasCameraPermission,
        isJoined
    ) {
        if (isJoined) {
            viewModel.startWebRtcIfReady(session, hasAudioPermission, hasCameraPermission)
            viewModel.syncGroupMesh(session, signals)
        }
    }

    DisposableEffect(session.id) {
        onDispose {
            viewModel.stopIncomingRingtone(session.id)
            viewModel.detachGroupLocalRenderer(localRenderer)
            localRenderer = null
        }
    }

    val palette = AppThemeTokens.current
    val remoteParticipants = remember(session.activeParticipantIds, session.participantIds, viewModel.currentUserId) {
        val activeRemotes = session.activeParticipantIds.filter { it != viewModel.currentUserId }
        if (activeRemotes.isNotEmpty()) activeRemotes
        else session.participantIds.filter { it != viewModel.currentUserId }.take(5)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        palette.voiceCallGradientTop,
                        palette.voiceCallGradientMid,
                        palette.voiceCallGradientBottom
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    UserAvatar(
                        name = session.groupName ?: session.receiverName ?: "Group",
                        photoUrl = session.receiverPhotoUrl,
                        size = 40.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = session.groupName ?: session.receiverName ?: "Group Call",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val activeCount = session.activeParticipantIds.size.coerceAtLeast(1)
                        val subtitle = when {
                            isIncomingPrompt -> "${session.callerName ?: "Member"} invited you · ${if (isVideo) "Group Video" else "Group Voice"}"
                            session.statusEnum == CallStatus.ACCEPTED -> "$activeCount in call · ${DateTimeUtils.formatDurationMs(elapsedSeconds * 1000L)}"
                            else -> "$activeCount in call · $connState"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onLeaveOrClose,
                    modifier = Modifier.testTag("group_call_close_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Leave group call", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main participant stage / grid
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isIncomingPrompt) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(132.dp)
                                .clip(CircleShape)
                                .border(3.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                                .padding(3.dp)
                        ) {
                            UserAvatar(
                                name = session.groupName ?: "Group",
                                photoUrl = session.receiverPhotoUrl,
                                size = 126.dp
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = session.groupName ?: "Group Video Call",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Started by ${session.callerName ?: "Member"} · ${session.activeParticipantIds.size} joined",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.84f),
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    val columns = when {
                        remoteParticipants.size <= 1 -> 1
                        else -> 2
                    }
                    val tileHeight = when {
                        remoteParticipants.size <= 1 -> 420.dp
                        remoteParticipants.size <= 2 -> 240.dp
                        else -> 200.dp
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(remoteParticipants, key = { it }) { peerUid ->
                            val isActiveInCall = peerUid in session.activeParticipantIds
                            val hasVideoTrack = isVideo && isActiveInCall && (remoteTrackAvailability[peerUid] == true)
                            val peerProfile: UserProfile? = usersMap[peerUid]
                            val peerName = peerProfile?.displayName
                                ?: if (peerUid == session.callerId) (session.callerName ?: "Caller") else "Member"

                            GroupParticipantTile(
                                peerUid = peerUid,
                                peerName = peerName,
                                peerPhotoUrl = peerProfile?.photoUrl
                                    ?: if (peerUid == session.callerId) session.callerPhotoUrl else null,
                                isActiveInCall = isActiveInCall,
                                showVideoRenderer = isVideo && isActiveInCall,
                                hasRemoteVideoTrack = hasVideoTrack,
                                viewModel = viewModel,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(tileHeight)
                            )
                        }
                    }

                    // Self PiP preview
                    if (isVideo && isCameraEnabled && hasCameraPermission) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(width = 104.dp, height = 144.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.5.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.55f))
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    val renderer = LayoutInflater.from(ctx)
                                        .inflate(R.layout.view_local_video_renderer, null, false) as SurfaceViewRenderer
                                    localRenderer = renderer
                                    viewModel.attachGroupLocalRenderer(renderer)
                                    renderer
                                },
                                onRelease = { renderer ->
                                    if (localRenderer === renderer) localRenderer = null
                                    viewModel.detachGroupLocalRenderer(renderer)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.Black.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                            ) {
                                Text(
                                    text = "You",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Controls bar
            if (isIncomingPrompt) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(
                        onClick = {
                            viewModel.rejectCall(session.id, isGroupCall = true)
                            onLeaveOrClose()
                        },
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(DangerRose)
                            .testTag("group_decline_call_button")
                    ) {
                        Icon(Icons.Default.CallEnd, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    IconButton(
                        onClick = {
                            viewModel.acceptIncomingCall(session, hasAudioPermission, hasCameraPermission)
                        },
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(OnlineEmerald)
                            .testTag("group_accept_call_button")
                    ) {
                        Icon(
                            if (isVideo) Icons.Default.Videocam else Icons.Default.Call,
                            contentDescription = "Join call",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isVideo) {
                        IconButton(
                            onClick = viewModel::switchGroupCamera,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
                        }
                        IconButton(
                            onClick = viewModel::toggleGroupCamera,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (!isCameraEnabled) Color.White else Color.Black.copy(alpha = 0.45f))
                        ) {
                            Icon(
                                if (isCameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                contentDescription = "Toggle camera",
                                tint = if (!isCameraEnabled) Color.Black else Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = viewModel::toggleGroupMute,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (isMuted) Color.White else Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = "Mute",
                            tint = if (isMuted) Color.Black else Color.White
                        )
                    }

                    IconButton(
                        onClick = viewModel::toggleGroupSpeaker,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (isSpeaker) Color.White else Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Speaker",
                            tint = if (isSpeaker) Color.Black else Color.White
                        )
                    }

                    IconButton(
                        onClick = onLeaveOrClose,
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(DangerRose)
                            .testTag("group_end_call_button")
                    ) {
                        Icon(Icons.Default.CallEnd, contentDescription = "Leave call", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupParticipantTile(
    peerUid: String,
    peerName: String,
    peerPhotoUrl: String?,
    isActiveInCall: Boolean,
    showVideoRenderer: Boolean,
    hasRemoteVideoTrack: Boolean,
    viewModel: CallsViewModel,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.34f),
        modifier = modifier.border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (showVideoRenderer) {
                key(peerUid) {
                    AndroidView(
                        factory = { ctx ->
                            val renderer = LayoutInflater.from(ctx)
                                .inflate(R.layout.view_remote_video_renderer, null, false) as SurfaceViewRenderer
                            viewModel.attachGroupPeerRenderer(peerUid, renderer)
                            renderer
                        },
                        onRelease = { renderer ->
                            viewModel.detachGroupPeerRenderer(peerUid, renderer)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (!hasRemoteVideoTrack) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    UserAvatar(peerName, peerPhotoUrl, size = 66.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (isActiveInCall) "Connected" else "Ringing...",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.52f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = null,
                        tint = if (isActiveInCall) OnlineEmerald else Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = peerName,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

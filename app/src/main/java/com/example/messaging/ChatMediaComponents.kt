package com.example.messaging

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.media.ExifInterface
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.MessageType
import com.example.ui.theme.AppThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class PendingChatMediaPreview(
    val uri: Uri,
    val type: MessageType
)

data class ViewerMediaItem(
    val mediaUrl: String?,
    val type: MessageType,
    val title: String,
    val subtitle: String? = null,
    val caption: String = ""
)

/**
 * WhatsApp-style full-screen pre-send photo/video preview composer with caption input,
 * safe edge-to-edge insets, image rotation, and replace-media action.
 */
@Composable
fun ChatMediaSendPreviewDialog(
    preview: PendingChatMediaPreview,
    recipientName: String,
    onDismiss: () -> Unit,
    onConfirmSend: (caption: String) -> Unit,
    onChangeMedia: (() -> Unit)? = null,
    onConfirmSendUri: ((uri: Uri, caption: String) -> Unit)? = null
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var caption by remember(preview.uri) { mutableStateOf("") }
    var rotationDegrees by remember(preview.uri) { mutableIntStateOf(0) }
    var isPreparing by remember(preview.uri) { mutableStateOf(false) }
    val palette = AppThemeTokens.current
    val sendButtonColor = remember(palette.buttonColor, palette.accentColor) {
        if (palette.buttonColor.luminance() < 0.06f) palette.accentColor else palette.buttonColor
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Black,
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        topBar = {
            Surface(
                color = Color(0xFF0B141A).copy(alpha = 0.94f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isPreparing,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("media_preview_close_button")
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.media_preview_cancel),
                            tint = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = recipientName.ifBlank { stringResource(R.string.media_preview_title) },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (preview.type == MessageType.VIDEO) "Video preview" else "Photo preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }

                    if (preview.type == MessageType.IMAGE) {
                        IconButton(
                            onClick = { rotationDegrees = (rotationDegrees + 90) % 360 },
                            enabled = !isPreparing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("media_preview_rotate_button")
                        ) {
                            Icon(
                                Icons.Default.RotateRight,
                                contentDescription = "Rotate photo",
                                tint = Color.White
                            )
                        }
                    }

                    if (onChangeMedia != null) {
                        IconButton(
                            onClick = onChangeMedia,
                            enabled = !isPreparing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("media_preview_change_button")
                        ) {
                            Icon(
                                Icons.Default.PhotoLibrary,
                                contentDescription = "Choose another",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = Color(0xFF0B141A).copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0xFF1F2C34)
                        ) {
                            Text(
                                text = "> ${recipientName.ifBlank { "Chat" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }

                        if (preview.type == MessageType.IMAGE && rotationDegrees != 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.accentColor.copy(alpha = 0.22f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { rotationDegrees = 0 }
                            ) {
                                Text(
                                    text = "Rotated ${rotationDegrees}° · Reset",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = Color(0xFF1F2C34),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (caption.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.media_preview_caption_hint),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                                BasicTextField(
                                    value = caption,
                                    onValueChange = { caption = it },
                                    enabled = !isPreparing,
                                    maxLines = 4,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                                    cursorBrush = SolidColor(palette.accentColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("media_preview_caption_input")
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Button(
                            onClick = {
                                if (isPreparing) return@Button
                                val cleanCaption = caption.trim()
                                if (preview.type == MessageType.IMAGE && rotationDegrees != 0 && onConfirmSendUri != null) {
                                    isPreparing = true
                                    scope.launch {
                                        val rotatedUri = withContext(Dispatchers.IO) {
                                            writeRotatedPreviewImage(context, preview.uri, rotationDegrees)
                                        } ?: preview.uri
                                        isPreparing = false
                                        onConfirmSendUri(rotatedUri, cleanCaption)
                                    }
                                } else {
                                    onConfirmSend(cleanCaption)
                                }
                            },
                            enabled = !isPreparing,
                            shape = RoundedCornerShape(25.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = sendButtonColor,
                                contentColor = Color.White,
                                disabledContainerColor = sendButtonColor.copy(alpha = 0.6f),
                                disabledContentColor = Color.White.copy(alpha = 0.8f)
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                            modifier = Modifier
                                .heightIn(min = 50.dp)
                                .testTag("media_preview_send_button")
                        ) {
                            if (isPreparing) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = stringResource(R.string.media_preview_send_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.media_preview_send_label),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        // Bounded Media Preview Stage (never collides with or pushes top/bottom bars)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clipToBounds()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (preview.type == MessageType.VIDEO) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(preview.uri)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                start()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = preview.uri,
                    contentDescription = stringResource(R.string.media_preview_cd),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = rotationDegrees.toFloat()
                        }
                )
            }
        }
    }
}

private fun writeRotatedPreviewImage(
    context: Context,
    sourceUri: Uri,
    extraRotationDegrees: Int
): Uri? = runCatching {
    val exifRotation = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } ?: 0f

    val decoded = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
        BitmapFactory.decodeStream(stream)
    } ?: return null

    val totalRotation = (exifRotation + extraRotationDegrees) % 360f
    val resultBitmap = if (totalRotation != 0f) {
        val matrix = Matrix().apply { postRotate(totalRotation) }
        Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
            if (it !== decoded) decoded.recycle()
        }
    } else {
        decoded
    }

    val outFile = File(
        File(context.cacheDir, "camera").apply { mkdirs() },
        "preview_rotated_${System.currentTimeMillis()}.jpg"
    )
    FileOutputStream(outFile).use { fos ->
        resultBitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
    }
    if (!resultBitmap.isRecycled) {
        resultBitmap.recycle()
    }
    Uri.fromFile(outFile)
}.getOrNull()

/**
 * Full-screen WhatsApp-style pinch-to-zoom chat photo/video viewer rendered directly
 * inside the edge-to-edge activity window so top and bottom controls are never clipped.
 */
@Composable
fun FullScreenChatImageViewerDialog(
    item: ViewerMediaItem,
    onDismiss: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    BackHandler(onBack = onDismiss)

    var scale by remember(item.mediaUrl) { mutableFloatStateOf(1f) }
    var offset by remember(item.mediaUrl) { mutableStateOf(Offset.Zero) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B141A).copy(alpha = 0.9f))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!item.subtitle.isNullOrBlank()) {
                        Text(
                            text = item.subtitle,
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (item.type == MessageType.IMAGE && scale > 1.05f) {
                    IconButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                        },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Reset zoom", tint = Color.White)
                    }
                }
                if (onDownload != null) {
                    IconButton(
                        onClick = onDownload,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Download", tint = Color.White)
                    }
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("viewer_delete_photo_button")
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete_photo_cd),
                            tint = Color.White
                        )
                    }
                }
            }

            // Center Media Viewer Stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                contentAlignment = Alignment.Center
            ) {
                when (item.type) {
                    MessageType.IMAGE -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(item.mediaUrl) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                        scale = nextScale
                                        offset = if (nextScale > 1.02f) {
                                            Offset(
                                                x = (offset.x + pan.x).coerceIn(-650f, 650f),
                                                y = (offset.y + pan.y).coerceIn(-850f, 850f)
                                            )
                                        } else {
                                            Offset.Zero
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = item.mediaUrl,
                                contentDescription = "Full image preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offset.x,
                                        translationY = offset.y
                                    )
                            )
                        }
                    }
                    MessageType.VIDEO -> {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    setVideoPath(item.mediaUrl)
                                    setOnPreparedListener { it.isLooping = true; start() }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> Unit
                }
            }

            if (item.caption.isNotBlank()) {
                Surface(
                    color = Color(0xFF0B141A).copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.caption,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}

package com.example.profile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect as AndroidRect
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.messaging.CameraCaptureScreen
import com.example.ui.theme.AppThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Stable
class ProfilePhotoFlowController internal constructor(
    private val onOpenSheet: () -> Unit,
    private val onOpenViewerOrSheet: () -> Unit
) {
    fun openPhotoOptions() = onOpenSheet()
    fun openPhotoViewerOrOptions() = onOpenViewerOrSheet()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberProfilePhotoFlowController(
    hasExistingPhoto: Boolean,
    photoModel: Any?,
    displayName: String,
    onPhotoReady: (Uri) -> Unit,
    onRemovePhoto: () -> Unit,
    onPermissionDenied: (String) -> Unit = {}
): ProfilePhotoFlowController {
    val context = LocalContext.current

    var showOptionsSheet by remember { mutableStateOf(false) }
    var showCameraScreen by remember { mutableStateOf(false) }
    var showPhotoViewer by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showCameraScreen = true
        } else {
            val msg = "Camera permission is needed to take a profile photo."
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            onPermissionDenied(msg)
        }
    }

    val controller = remember(hasExistingPhoto) {
        ProfilePhotoFlowController(
            onOpenSheet = { showOptionsSheet = true },
            onOpenViewerOrSheet = {
                if (hasExistingPhoto && photoModel != null) {
                    showPhotoViewer = true
                } else {
                    showOptionsSheet = true
                }
            }
        )
    }

    if (showOptionsSheet) {
        ProfilePhotoOptionsSheet(
            hasExistingPhoto = hasExistingPhoto,
            onDismiss = { showOptionsSheet = false },
            onSelectCamera = {
                showOptionsSheet = false
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    showCameraScreen = true
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onSelectGallery = {
                showOptionsSheet = false
                galleryPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onSelectFiles = {
                showOptionsSheet = false
                documentPicker.launch(arrayOf("image/*"))
            },
            onSelectRemove = {
                showOptionsSheet = false
                showRemoveConfirm = true
            }
        )
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text(stringResource(R.string.profile_photo_remove_confirm_title)) },
            text = { Text(stringResource(R.string.profile_photo_remove_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveConfirm = false
                        showPhotoViewer = false
                        onRemovePhoto()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_remove_photo_button")
                ) {
                    Text(stringResource(R.string.profile_photo_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text(stringResource(R.string.profile_photo_cancel))
                }
            }
        )
    }

    if (showCameraScreen) {
        Dialog(
            onDismissRequest = { showCameraScreen = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            CameraCaptureScreen(
                initialLensFacing = CameraSelector.LENS_FACING_FRONT,
                onCaptured = { capturedUri ->
                    showCameraScreen = false
                    pendingCropUri = capturedUri
                },
                onClose = { showCameraScreen = false }
            )
        }
    }

    val cropTarget = pendingCropUri
    if (cropTarget != null) {
        Dialog(
            onDismissRequest = { pendingCropUri = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            ProfilePhotoCropDialog(
                sourceUri = cropTarget,
                onCancel = { pendingCropUri = null },
                onCropped = { croppedUri ->
                    pendingCropUri = null
                    showPhotoViewer = false
                    onPhotoReady(croppedUri)
                }
            )
        }
    }

    if (showPhotoViewer && photoModel != null) {
        Dialog(
            onDismissRequest = { showPhotoViewer = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            ProfilePhotoViewerDialog(
                photoModel = photoModel,
                displayName = displayName,
                onDismiss = { showPhotoViewer = false },
                onEditClick = {
                    showPhotoViewer = false
                    showOptionsSheet = true
                },
                onRemoveClick = {
                    showRemoveConfirm = true
                }
            )
        }
    }

    return controller
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilePhotoOptionsSheet(
    hasExistingPhoto: Boolean,
    onDismiss: () -> Unit,
    onSelectCamera: () -> Unit,
    onSelectGallery: () -> Unit,
    onSelectFiles: () -> Unit,
    onSelectRemove: () -> Unit
) {
    val palette = AppThemeTokens.current

    ModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.profile_photo_sheet_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (hasExistingPhoto) {
                    IconButton(
                        onClick = onSelectRemove,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("photo_option_remove")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.profile_photo_remove_cd),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                PhotoOptionCircleTile(
                    icon = Icons.Default.PhotoCamera,
                    label = stringResource(R.string.profile_photo_camera),
                    tint = palette.accentColor,
                    onClick = onSelectCamera,
                    modifier = Modifier.testTag("photo_option_camera")
                )
                PhotoOptionCircleTile(
                    icon = Icons.Default.PhotoLibrary,
                    label = stringResource(R.string.profile_photo_gallery),
                    tint = Color(0xFF7C3AED),
                    onClick = onSelectGallery,
                    modifier = Modifier.testTag("photo_option_gallery")
                )
                PhotoOptionCircleTile(
                    icon = Icons.Default.FolderOpen,
                    label = stringResource(R.string.profile_photo_files),
                    tint = Color(0xFF0284C7),
                    onClick = onSelectFiles,
                    modifier = Modifier.testTag("photo_option_files")
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun PhotoOptionCircleTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = tint.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
            modifier = Modifier.size(60.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun ProfilePhotoViewerDialog(
    photoModel: Any,
    displayName: String,
    onDismiss: () -> Unit,
    onEditClick: () -> Unit,
    onRemoveClick: () -> Unit
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AsyncImage(
            model = photoModel,
            contentDescription = "$displayName profile photo",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val nextZoom = (zoom * gestureZoom).coerceIn(1f, 3.5f)
                        zoom = nextZoom
                        offset = if (nextZoom <= 1.01f) {
                            Offset.Zero
                        } else {
                            Offset(
                                x = (offset.x + pan.x).coerceIn(-600f, 600f),
                                y = (offset.y + pan.y).coerceIn(-600f, 600f)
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
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("photo_viewer_close")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }
            Text(
                text = stringResource(R.string.profile_photo_viewer_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp)
            )
            IconButton(
                onClick = onEditClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("photo_viewer_edit")
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = stringResource(R.string.profile_photo_edit_cd),
                    tint = Color.White
                )
            }
            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("photo_viewer_delete")
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.profile_photo_remove_cd),
                    tint = Color(0xFFFCA5A5)
                )
            }
        }
    }
}

@Composable
fun ProfilePhotoCropDialog(
    sourceUri: Uri,
    onCancel: () -> Unit,
    onCropped: (Uri) -> Unit
) {
    val context = LocalContext.current
    val palette = AppThemeTokens.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var imageBitmap by remember(sourceUri) { mutableStateOf<ImageBitmap?>(null) }
    var decodeFailed by remember(sourceUri) { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    var zoom by remember(sourceUri) { mutableFloatStateOf(1f) }
    var panOffset by remember(sourceUri) { mutableStateOf(Offset.Zero) }
    var viewportSizePx by remember { mutableFloatStateOf(0f) }

    DisposableEffect(sourceBitmap) {
        val current = sourceBitmap
        onDispose {
            if (current != null && !current.isRecycled) {
                current.recycle()
            }
        }
    }

    LaunchedEffect(sourceUri) {
        decodeFailed = false
        val decoded = withContext(Dispatchers.IO) {
            decodeOrientatedBitmapForCrop(context, sourceUri, maxDimension = 1600)
        }
        if (decoded == null) {
            decodeFailed = true
        } else {
            sourceBitmap = decoded
            imageBitmap = decoded.asImageBitmap()
        }
    }

    LaunchedEffect(decodeFailed) {
        if (decodeFailed) {
            onCropped(sourceUri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B141A))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Top header bar matching WhatsApp crop screen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCancel,
                enabled = !isSaving,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("crop_cancel_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.profile_photo_cancel),
                    tint = Color.White
                )
            }
            Text(
                text = stringResource(R.string.profile_photo_crop_title),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            TextButton(
                onClick = {
                    zoom = 1f
                    panOffset = Offset.Zero
                },
                enabled = !isSaving && (zoom > 1.01f || panOffset != Offset.Zero)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.profile_photo_reset),
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        // Square circular-masked interactive crop area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = sourceBitmap
            val img = imageBitmap
            if (bmp == null || img == null) {
                CircularProgressIndicator(color = palette.accentColor)
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                        .clipToBounds()
                ) {
                    val sidePx = with(LocalDensity.current) { maxWidth.toPx() }
                    LaunchedEffect(sidePx) {
                        if (sidePx > 0f) viewportSizePx = sidePx
                    }

                    Image(
                        bitmap = img,
                        contentDescription = "Crop preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(bmp.width, bmp.height, sidePx) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                    val clamped = AvatarCropMath.clampPan(
                                        offsetX = panOffset.x + pan.x,
                                        offsetY = panOffset.y + pan.y,
                                        imageWidth = bmp.width,
                                        imageHeight = bmp.height,
                                        viewportSizePx = sidePx,
                                        zoom = nextZoom
                                    )
                                    zoom = nextZoom
                                    panOffset = Offset(clamped.x, clamped.y)
                                }
                            }
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                    )

                    // WhatsApp-style dark circular vignette & crisp crop guide ring
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val radius = size.minDimension / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maskPath = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(0f, 0f, size.width, size.height))
                            addOval(
                                Rect(
                                    left = center.x - radius,
                                    top = center.y - radius,
                                    right = center.x + radius,
                                    bottom = center.y + radius
                                )
                            )
                        }
                        drawPath(
                            path = maskPath,
                            color = Color.Black.copy(alpha = 0.62f)
                        )
                        drawCircle(
                            color = Color.White.copy(alpha = 0.9f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }
        }

        // Zoom slider + Bottom Cancel / Done bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp)
        ) {
            val bmp = sourceBitmap
            if (bmp != null && viewportSizePx > 0f) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${String.format("%.1f", zoom)}x",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.width(38.dp)
                    )
                    Slider(
                        value = zoom,
                        onValueChange = { nextZoom ->
                            val clamped = AvatarCropMath.clampPan(
                                offsetX = panOffset.x,
                                offsetY = panOffset.y,
                                imageWidth = bmp.width,
                                imageHeight = bmp.height,
                                viewportSizePx = viewportSizePx,
                                zoom = nextZoom
                            )
                            zoom = nextZoom
                            panOffset = Offset(clamped.x, clamped.y)
                        },
                        valueRange = 1f..4f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accentColor,
                            activeTrackColor = palette.accentColor
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isSaving,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(stringResource(R.string.profile_photo_cancel), color = Color.White)
                }

                Button(
                    onClick = {
                        val activeBitmap = sourceBitmap ?: return@Button
                        isSaving = true
                        scope.launch {
                            val croppedUri = withContext(Dispatchers.IO) {
                                saveCroppedSquareAvatar(
                                    context = context,
                                    bitmap = activeBitmap,
                                    viewportSizePx = viewportSizePx,
                                    zoom = zoom,
                                    offsetX = panOffset.x,
                                    offsetY = panOffset.y
                                )
                            }
                            isSaving = false
                            onCropped(croppedUri ?: sourceUri)
                        }
                    },
                    enabled = sourceBitmap != null && !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.buttonColor),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("crop_done_button")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.profile_photo_done),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

private fun decodeOrientatedBitmapForCrop(
    context: Context,
    uri: Uri,
    maxDimension: Int
): Bitmap? {
    val rawBitmap = decodeSampledForCrop(context, uri, maxDimension) ?: return null
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        else -> return rawBitmap
    }
    return try {
        val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
        if (rotated !== rawBitmap && !rawBitmap.isRecycled) {
            rawBitmap.recycle()
        }
        rotated
    } catch (_: Exception) {
        rawBitmap
    }
}

private fun decodeSampledForCrop(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
    }
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        var sample = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        if (maxSide > maxDim) {
            val half = maxSide / 2
            while (half / sample >= maxDim) {
                sample *= 2
            }
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
        if (decoded != null) return decoded
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxSide = maxOf(w, h)
                if (maxSide > maxDim && maxSide > 0) {
                    val ratio = maxDim.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (w * ratio).toInt().coerceAtLeast(1),
                        (h * ratio).toInt().coerceAtLeast(1)
                    )
                }
            }
        }.getOrNull()
    }
    return null
}

private fun saveCroppedSquareAvatar(
    context: Context,
    bitmap: Bitmap,
    viewportSizePx: Float,
    zoom: Float,
    offsetX: Float,
    offsetY: Float
): Uri? {
    return try {
        val rect = AvatarCropMath.computeSquareCropRect(
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
            viewportSizePx = viewportSizePx,
            zoom = zoom,
            offsetX = offsetX,
            offsetY = offsetY
        )
        val outputSize = 512
        val outBitmap = Bitmap.createBitmap(outputSize, outputSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBitmap)
        canvas.drawColor(AndroidColor.WHITE)
        val srcRect = AndroidRect(
            rect.left,
            rect.top,
            (rect.left + rect.width).coerceAtMost(bitmap.width),
            (rect.top + rect.height).coerceAtMost(bitmap.height)
        )
        val dstRect = AndroidRect(0, 0, outputSize, outputSize)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(bitmap, srcRect, dstRect, paint)

        val dir = File(context.cacheDir, "avatars").apply { mkdirs() }
        val outFile = File(dir, "avatar_crop_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { stream ->
            outBitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
        }
        outBitmap.recycle()
        Uri.fromFile(outFile)
    } catch (_: Exception) {
        null
    }
}

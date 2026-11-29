package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import android.webkit.MimeTypeMap
import com.example.security.InputValidator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

sealed interface MediaUploadProgress {
    data class Uploading(val fraction: Float) : MediaUploadProgress
    data class Completed(
        val downloadUrl: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long
    ) : MediaUploadProgress
    data class Failed(val message: String) : MediaUploadProgress
}

class StorageMediaRepository(
    private val appContext: Context,
    private val storage: FirebaseStorage = FirebaseStorage.getInstance().apply {
        maxUploadRetryTimeMillis = 4_000L
        maxOperationRetryTimeMillis = 4_000L
    },
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    companion object {
        private const val TAG = "StorageMediaRepo"
        private const val AVATAR_INLINE_MAX_BYTES = 82 * 1024
        private const val IMAGE_INLINE_MAX_BYTES = 240 * 1024
        private const val STORAGE_IMAGE_TIMEOUT_MS = 4_000L
        private const val STORAGE_AVATAR_TIMEOUT_MS = 2_500L
    }

    @Volatile
    private var storageBucketUnavailable = false

    private fun isPermanentStorageUnavailable(e: Exception): Boolean {
        if (e is StorageException) {
            if (e.errorCode == StorageException.ERROR_BUCKET_NOT_FOUND ||
                e.errorCode == StorageException.ERROR_PROJECT_NOT_FOUND ||
                e.errorCode == StorageException.ERROR_NOT_AUTHORIZED ||
                e.errorCode == StorageException.ERROR_NOT_AUTHENTICATED
            ) {
                return true
            }
        }
        val msg = e.message.orEmpty().lowercase()
        return msg.contains("bucket") ||
            msg.contains("does not exist") ||
            msg.contains("not authorized") ||
            msg.contains("permission denied") ||
            msg.contains("404") ||
            msg.contains("403") ||
            msg.contains("400")
    }

    fun uploadUri(
        folder: String,
        uri: Uri,
        isAvatar: Boolean = false
    ): Flow<MediaUploadProgress> = flow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            emit(MediaUploadProgress.Failed("Sign in required before uploading media."))
            return@flow
        }

        val fileName = resolveFileName(uri) ?: "media_${UUID.randomUUID()}"
        val mimeType = resolveMimeType(uri, fileName)
        if (!InputValidator.isAllowedMediaMime(mimeType)) {
            emit(MediaUploadProgress.Failed("Unsupported file format ($mimeType)."))
            return@flow
        }

        val maxBytes = if (isAvatar) InputValidator.MAX_AVATAR_BYTES else InputValidator.MAX_UPLOAD_BYTES
        val rawSize = resolveFileSize(uri)
        if (rawSize > maxBytes && !mimeType.startsWith("image/")) {
            emit(MediaUploadProgress.Failed("File exceeds ${maxBytes / (1024 * 1024)} MB limit."))
            return@flow
        }

        val safeName = InputValidator.sanitizeId(fileName.substringBeforeLast('.')) +
            "_" + UUID.randomUUID().toString().take(8) +
            (fileName.substringAfterLast('.', "").takeIf { it.isNotBlank() }?.let { ".$it" } ?: "")

        val ref = storage.reference.child("$folder/$uid/$safeName")
        val metadata = StorageMetadata.Builder().setContentType(mimeType).build()

        if (mimeType.startsWith("image/")) {
            if (mimeType == "image/gif" && !storageBucketUnavailable) {
                emit(MediaUploadProgress.Uploading(0.3f))
                val remoteGifUrl = try {
                    withTimeout(STORAGE_IMAGE_TIMEOUT_MS) {
                        ref.putFile(uri, metadata).await()
                        ref.downloadUrl.await().toString()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (isPermanentStorageUnavailable(e)) storageBucketUnavailable = true
                    Log.w(TAG, "GIF upload to Storage failed (${e.message}); falling back to inline frame.")
                    null
                }
                if (!remoteGifUrl.isNullOrBlank()) {
                    emit(MediaUploadProgress.Uploading(1f))
                    emit(
                        MediaUploadProgress.Completed(
                            downloadUrl = remoteGifUrl,
                            fileName = fileName,
                            mimeType = "image/gif",
                            sizeBytes = rawSize
                        )
                    )
                    return@flow
                }
            }

            val inlineMax = if (isAvatar) AVATAR_INLINE_MAX_BYTES else IMAGE_INLINE_MAX_BYTES
            emit(MediaUploadProgress.Uploading(0.25f))
            val compressedBytes = compressImageAdaptive(
                uri = uri,
                maxDim = if (isAvatar) 512 else 1280,
                targetMaxBytes = inlineMax
            )
            if (compressedBytes == null) {
                emit(MediaUploadProgress.Failed("Could not read selected image."))
                return@flow
            }
            if (compressedBytes.size > maxBytes) {
                emit(MediaUploadProgress.Failed("Image exceeds size limit after compression."))
                return@flow
            }

            val storageTimeoutMs = if (isAvatar) STORAGE_AVATAR_TIMEOUT_MS else STORAGE_IMAGE_TIMEOUT_MS
            emit(MediaUploadProgress.Uploading(0.6f))
            val remoteUrl = if (storageBucketUnavailable) {
                null
            } else {
                try {
                    withTimeout(storageTimeoutMs) {
                        val uploadMeta = StorageMetadata.Builder().setContentType("image/jpeg").build()
                        ref.putBytes(compressedBytes, uploadMeta).await()
                        ref.downloadUrl.await().toString()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    if (isPermanentStorageUnavailable(e)) {
                        storageBucketUnavailable = true
                    }
                    Log.w(TAG, "Firebase Storage unavailable (${e.message}); using inline compressed image.")
                    null
                }
            }

            if (!remoteUrl.isNullOrBlank()) {
                emit(MediaUploadProgress.Uploading(1f))
                emit(
                    MediaUploadProgress.Completed(
                        downloadUrl = remoteUrl,
                        fileName = fileName,
                        mimeType = "image/jpeg",
                        sizeBytes = compressedBytes.size.toLong()
                    )
                )
            } else if (compressedBytes.size <= inlineMax) {
                val dataUri = "data:image/jpeg;base64," +
                    Base64.encodeToString(compressedBytes, Base64.NO_WRAP)
                emit(MediaUploadProgress.Uploading(1f))
                emit(
                    MediaUploadProgress.Completed(
                        downloadUrl = dataUri,
                        fileName = fileName,
                        mimeType = "image/jpeg",
                        sizeBytes = compressedBytes.size.toLong()
                    )
                )
            } else {
                emit(MediaUploadProgress.Failed("Selected image is too large to save."))
            }
            return@flow
        }

        // Non-image media (video, audio, document) requires Firebase Storage
        try {
            emit(MediaUploadProgress.Uploading(0.25f))
            val snap = ref.putFile(uri, metadata).await()
            val downloadUri = ref.downloadUrl.await()
            emit(MediaUploadProgress.Uploading(1f))
            emit(
                MediaUploadProgress.Completed(
                    downloadUrl = downloadUri.toString(),
                    fileName = fileName,
                    mimeType = mimeType,
                    sizeBytes = snap.totalByteCount.coerceAtLeast(rawSize)
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val friendly = if (mimeType.startsWith("video/")) {
                "Video upload requires Firebase Storage to be enabled in Firebase Console. Photos and text work right away."
            } else {
                e.localizedMessage ?: "Upload failed. Verify Firebase Storage is enabled in Firebase Console."
            }
            emit(MediaUploadProgress.Failed(friendly))
        }
    }.flowOn(Dispatchers.IO)

    fun uploadFile(
        folder: String,
        file: File,
        mimeType: String
    ): Flow<MediaUploadProgress> = callbackFlow {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            trySend(MediaUploadProgress.Failed("Sign in required."))
            close()
            return@callbackFlow
        }
        if (!file.exists() || file.length() <= 0L) {
            trySend(MediaUploadProgress.Failed("Voice recording file is empty."))
            close()
            return@callbackFlow
        }
        if (!InputValidator.isAllowedMediaMime(mimeType)) {
            trySend(MediaUploadProgress.Failed("Unsupported media type ($mimeType)."))
            close()
            return@callbackFlow
        }
        if (file.length() > InputValidator.MAX_UPLOAD_BYTES) {
            trySend(MediaUploadProgress.Failed("File exceeds 25 MB limit."))
            close()
            return@callbackFlow
        }
        val safeName = InputValidator.sanitizeId(file.nameWithoutExtension) +
            "_" + UUID.randomUUID().toString().take(8) +
            (file.extension.takeIf { it.isNotBlank() }?.let { ".$it" } ?: "")
        val ref = storage.reference.child("$folder/$uid/$safeName")
        val metadata = StorageMetadata.Builder().setContentType(mimeType).build()
        val task = ref.putFile(Uri.fromFile(file), metadata)
        task.addOnProgressListener { snap ->
            val total = snap.totalByteCount.coerceAtLeast(1L)
            trySend(MediaUploadProgress.Uploading(snap.bytesTransferred.toFloat() / total.toFloat()))
        }.addOnSuccessListener {
            ref.downloadUrl.addOnSuccessListener { url ->
                trySend(
                    MediaUploadProgress.Completed(
                        downloadUrl = url.toString(),
                        fileName = file.name,
                        mimeType = mimeType,
                        sizeBytes = file.length()
                    )
                )
                close()
            }.addOnFailureListener { err ->
                trySend(
                    MediaUploadProgress.Failed(
                        err.localizedMessage ?: "Failed to retrieve voice file URL from Firebase Storage."
                    )
                )
                close()
            }
        }.addOnFailureListener { err ->
            trySend(
                MediaUploadProgress.Failed(
                    err.localizedMessage ?: "Voice upload failed. Verify Firebase Storage is enabled."
                )
            )
            close()
        }
        awaitClose { runCatching { if (!task.isComplete) task.cancel() } }
    }

    suspend fun downloadToCache(remoteUrl: String, fileName: String): Result<File> = try {
        val dir = File(appContext.cacheDir, "media").apply { mkdirs() }
        val target = File(
            dir,
            InputValidator.sanitizeId(fileName.substringBeforeLast('.')) + "_" +
                System.currentTimeMillis() + "." + fileName.substringAfterLast('.', "bin")
        )
        if (remoteUrl.startsWith("data:", ignoreCase = true) && remoteUrl.contains(",")) {
            val base64 = remoteUrl.substringAfter(",")
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            target.writeBytes(bytes)
        } else {
            storage.getReferenceFromUrl(remoteUrl).getFile(target).await()
        }
        Result.success(target)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun compressImageAdaptive(
        uri: Uri,
        maxDim: Int,
        targetMaxBytes: Int
    ): ByteArray? {
        var decoded: Bitmap? = null
        var oriented: Bitmap? = null
        var opaqueBase: Bitmap? = null
        return try {
            val rawBitmap = decodeSampledBitmap(uri, maxDim) ?: return null
            decoded = rawBitmap
            val orientedBitmap = applyExifOrientation(uri, rawBitmap)
            oriented = orientedBitmap
            if (orientedBitmap !== rawBitmap && !rawBitmap.isRecycled) {
                rawBitmap.recycle()
                decoded = null
            }

            // Composite onto an opaque white ARGB_8888 canvas so transparent PNG/WebP images
            // never turn black when compressed to JPEG.
            val baseBitmap = ensureOpaqueBitmap(orientedBitmap)
            opaqueBase = baseBitmap
            if (baseBitmap !== orientedBitmap && !orientedBitmap.isRecycled) {
                orientedBitmap.recycle()
                oriented = null
            }

            var bestBytes: ByteArray? = null
            val dimAttempts = listOf(
                maxDim,
                (maxDim * 0.72f).toInt().coerceAtLeast(96),
                (maxDim * 0.52f).toInt().coerceAtLeast(96),
                480,
                320,
                224,
                160,
                128,
                96
            ).filter { it <= maxDim }.distinct().sortedDescending()
            val qualityLadder = listOf(86, 74, 62, 50, 38, 28)

            for (targetDim in dimAttempts) {
                val ratio = minOf(
                    targetDim.toFloat() / baseBitmap.width.coerceAtLeast(1),
                    targetDim.toFloat() / baseBitmap.height.coerceAtLeast(1),
                    1f
                )
                val scaled = if (ratio < 1f) {
                    Bitmap.createScaledBitmap(
                        baseBitmap,
                        (baseBitmap.width * ratio).toInt().coerceAtLeast(1),
                        (baseBitmap.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    baseBitmap
                }

                for (quality in qualityLadder) {
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    val candidate = out.toByteArray()
                    if (bestBytes == null || candidate.size < bestBytes.size) {
                        bestBytes = candidate
                    }
                    if (candidate.size <= targetMaxBytes) {
                        if (scaled !== baseBitmap && !scaled.isRecycled) scaled.recycle()
                        return candidate
                    }
                }
                if (scaled !== baseBitmap && !scaled.isRecycled) scaled.recycle()
            }

            bestBytes
        } catch (e: Exception) {
            Log.e(TAG, "Image compression failed", e)
            null
        } finally {
            if (opaqueBase != null && !opaqueBase.isRecycled) opaqueBase.recycle()
            if (oriented != null && !oriented.isRecycled) oriented.recycle()
            if (decoded != null && !decoded.isRecycled) decoded.recycle()
        }
    }

    private fun ensureOpaqueBitmap(source: Bitmap): Bitmap {
        if (!source.hasAlpha() && source.config == Bitmap.Config.ARGB_8888) {
            return source
        }
        return try {
            val out = Bitmap.createBitmap(
                source.width.coerceAtLeast(1),
                source.height.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(out)
            canvas.drawColor(android.graphics.Color.WHITE)
            canvas.drawBitmap(source, 0f, 0f, null)
            out
        } catch (_: Exception) {
            source
        }
    }

    private fun decodeSampledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
        }

        if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            var inSampleSize = 1
            val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
            if (maxSide > maxDim) {
                val half = maxSide / 2
                while (half / inSampleSize >= maxDim) {
                    inSampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val bmp = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                }
            }.getOrNull()
            if (bmp != null) return bmp
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return runCatching {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val maxSide = maxOf(w, h)
                    if (maxSide > maxDim && maxSide > 0) {
                        val scale = maxDim.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
        }
        return null
    }

    private fun applyExifOrientation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: Exception) {
            bitmap
        }
    }

    private fun resolveMimeType(uri: Uri, fileName: String): String {
        appContext.contentResolver.getType(uri)
            ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?.let { return it }

        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?.let { return it }
        }
        if (ext in listOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp")) {
            return "image/$ext"
        }

        val sniffedImageMime = sniffImageMime(uri)
        if (sniffedImageMime != null) return sniffedImageMime

        return appContext.contentResolver.getType(uri) ?: "application/octet-stream"
    }

    private fun sniffImageMime(uri: Uri): String? {
        val fromFactory = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                opts.outMimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
            } else {
                null
            }
        }.getOrNull()
        if (fromFactory != null) return fromFactory

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val canDecode = runCatching {
                val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                var decoded: Bitmap? = null
                try {
                    decoded = ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSampleSize(4)
                    }
                    decoded.width > 0 && decoded.height > 0
                } finally {
                    decoded?.recycle()
                }
            }.getOrDefault(false)
            if (canDecode) return "image/jpeg"
        }
        return null
    }

    private fun resolveFileName(uri: Uri): String? {
        if (uri.scheme == "file") return File(uri.path ?: "").name
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun resolveFileSize(uri: Uri): Long {
        if (uri.scheme == "file") return File(uri.path ?: "").length()
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0) return cursor.getLong(idx)
            }
        }
        return 0L
    }
}

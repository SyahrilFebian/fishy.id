package com.example.fishid.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.fishid.ui.theme.NilaBlueContainer
import com.example.fishid.ui.theme.NilaBluePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale

private val avatarBitmapCache = object : LruCache<Int, ImageBitmap>(4) {}

private fun avatarCacheKey(bytes: ByteArray): Int =
    (bytes.size * 31) xor bytes.contentHashCode()

@Composable
fun ProfileAvatar(
    photoBytes: ByteArray?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    containerColor: Color = NilaBlueContainer,
    contentColor: Color = NilaBluePrimary,
    borderColor: Color = NilaBluePrimary.copy(alpha = 0.25f),
    borderWidth: Dp = 1.dp,
    initialTextStyle: TextStyle = MaterialTheme.typography.titleSmall,
    onClick: (() -> Unit)? = null
) {
    val cacheKey = remember(photoBytes) { photoBytes?.let(::avatarCacheKey) }
    val cachedBitmap = remember(cacheKey) { cacheKey?.let { avatarBitmapCache.get(it) } }
    val bitmap by produceState(initialValue = cachedBitmap, key1 = photoBytes, key2 = cacheKey) {
        if (photoBytes == null || cacheKey == null) {
            value = null
            return@produceState
        }
        val existing = avatarBitmapCache.get(cacheKey)
        if (existing != null) {
            value = existing
            return@produceState
        }
        val decoded = withContext(Dispatchers.Default) {
            runCatching { BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)?.asImageBitmap() }.getOrNull()
        }
        if (decoded != null) {
            avatarBitmapCache.put(cacheKey, decoded)
        }
        value = decoded
    }

    val baseModifier = modifier
        .size(size)
        .clip(CircleShape)
        .let { if (onClick != null) it.clickable { onClick() } else it }

    Surface(
        modifier = baseModifier,
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            val currentBitmap = bitmap
            if (currentBitmap != null) {
                Image(
                    bitmap = currentBitmap,
                    contentDescription = "Foto profil $name",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "F"
                Text(
                    text = initial,
                    style = initialTextStyle,
                    fontWeight = FontWeight.Bold,
                    color = contentColor
                )
            }
        }
    }
}

suspend fun compressImageUriToJpeg(
    context: Context,
    uri: Uri,
    maxDimension: Int = 720,
    quality: Int = 85
): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@runCatching null

        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDimension * 2 ||
            boundsOpts.outHeight / sampleSize > maxDimension * 2
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return@runCatching null

        val orientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val rotated = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> rotateBitmap(decoded, 90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> rotateBitmap(decoded, 180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> rotateBitmap(decoded, 270f)
            else -> decoded
        }

        val maxSide = maxOf(rotated.width, rotated.height)
        val scaled = if (maxSide > maxDimension) {
            val ratio = maxDimension.toFloat() / maxSide.toFloat()
            val targetW = (rotated.width * ratio).toInt().coerceAtLeast(1)
            val targetH = (rotated.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(rotated, targetW, targetH, true).also {
                if (rotated !== decoded) rotated.recycle()
            }
        } else {
            rotated
        }

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== decoded) scaled.recycle()
        decoded.recycle()
        out.toByteArray()
    }.getOrNull()
}

private fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
    val matrix = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}

fun formatIsoDateToIndonesian(iso: String?): String {
    if (iso.isNullOrBlank()) return "-"
    val datePrefix = iso.trim().take(10)
    return runCatching {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = parser.parse(datePrefix) ?: return datePrefix
        val formatter = SimpleDateFormat("dd MMMM yyyy", Locale.forLanguageTag("id-ID"))
        formatter.format(parsed)
    }.getOrDefault(datePrefix)
}

fun formatUserRoleLabel(role: String?): String {
    return when (role?.trim()?.lowercase()) {
        "pembudidaya" -> "Pembudidaya"
        "admin" -> "Administrator"
        null, "" -> "Pembudidaya"
        else -> role.replaceFirstChar { it.uppercase() }
    }
}

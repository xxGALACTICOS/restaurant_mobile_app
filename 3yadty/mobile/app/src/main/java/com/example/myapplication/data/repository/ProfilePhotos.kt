package com.example.myapplication.data.repository

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import com.example.myapplication.data.remote.SupabaseRuntime
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.UUID

internal object ProfilePhotos {
    lateinit var resolver: ContentResolver
    private fun bucket(clinic: Boolean) = if (clinic) "clinic-images" else "patient-avatars"

    private fun decode(open: () -> java.io.InputStream): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, opts) }
        require(opts.outWidth > 0 && opts.outHeight > 0) { "اختار صورة صالحة" }
        val edge = maxOf(opts.outWidth, opts.outHeight)
        while (edge / opts.inSampleSize.coerceAtLeast(1) > 1280) {
            opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        }
        opts.inJustDecodeBounds = false
        return requireNotNull(open().use { BitmapFactory.decodeStream(it, null, opts) }) { "تعذر فتح الصورة" }
    }

    private fun local(value: String): Bitmap {
        val uri = Uri.parse(value)
        require(uri.scheme == "content")
        fun open() = resolver.openInputStream(uri) ?: error("اختر الصورة مرة أخرى")
        val bitmap = decode { open() }
        val angle = when (runCatching { open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } }.getOrDefault(1)) {
            3 -> 180f
            6 -> 90f
            8 -> 270f
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(angle) }, true)
    }

    suspend fun upload(uri: String, clinic: Boolean): String = withContext(Dispatchers.IO) {
        val owner = SupabaseRuntime.store.userId() ?: error("سجّل الدخول أولًا")
        val bytes = ByteArrayOutputStream().apply {
            check(local(uri).compress(Bitmap.CompressFormat.JPEG, 85, this))
        }.toByteArray()
        require(bytes.size <= 2097152) { "اختر صورة أصغر" }
        SupabaseRuntime.refreshSessionIfNeeded()
        check(owner == SupabaseRuntime.store.userId()) { "تغيّر حساب الدخول" }
        val file = UUID.randomUUID().toString() + ".jpg"
        val result = SupabaseRuntime.api.uploadImage(bucket(clinic), owner, file, bytes.toRequestBody("image/jpeg".toMediaType()))
        result.body()?.close()
        check(result.isSuccessful) { "تعذر رفع الصورة. تحقق من الاتصال وإعدادات التخزين." }
        "$owner/$file"
    }

    suspend fun removeOld(path: String?, clinic: Boolean) {
        if (path == null || path.substringBefore('/') != SupabaseRuntime.store.userId() ||
            !path.substringAfter('/').matches(Regex("[a-f0-9-]{36}\\.jpg"))) return
        try {
            SupabaseRuntime.api.deleteImage(bucket(clinic), path.substringBefore('/'), path.substringAfter('/')).body()?.close()
        } catch (e: java.io.IOException) { /* Photo was already saved. */ }
    }

    suspend fun load(path: String, clinic: Boolean) = withContext(Dispatchers.IO) {
        if (path.startsWith("content://")) return@withContext local(path).asImageBitmap()
        val parts = path.split('/')
        if (parts.size != 2 || (!clinic && parts[0] != SupabaseRuntime.store.userId())) return@withContext null
        SupabaseRuntime.refreshSessionIfNeeded()
        val result = SupabaseRuntime.api.readImage(bucket(clinic), parts[0], parts[1])
        val bytes = result.body()?.use { it.bytes() } ?: return@withContext null
        decode { bytes.inputStream() }.asImageBitmap()
    }
}

@Composable
internal fun rememberPhoto(path: String?, clinic: Boolean = true): androidx.compose.ui.graphics.ImageBitmap? {
    var image by remember(path, clinic) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(path, clinic) {
        if (!path.isNullOrBlank()) try {
            image = ProfilePhotos.load(path, clinic)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { image = null }
    }
    return image
}

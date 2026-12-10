package com.aistudio.vamyar.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class LoanIconItem(
    val id: String,
    val titleFa: String,
    val icon: ImageVector
)

object LoanIconHelper {

    const val MAX_ICON_DIMENSION_PX = 1024

    fun exceedsMaxIconDimensions(bytes: ByteArray): Boolean {
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            (options.outWidth > MAX_ICON_DIMENSION_PX || options.outHeight > MAX_ICON_DIMENSION_PX)
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    val PRESET_ICONS = listOf(
        LoanIconItem("account_balance", "بانک و وام", Icons.Default.AccountBalance),
        LoanIconItem("directions_car", "خودرو و نقلیه", Icons.Default.DirectionsCar),
        LoanIconItem("home", "مسکن و رهن", Icons.Default.Home),
        LoanIconItem("credit_card", "کارت و قرض", Icons.Default.CreditCard),
        LoanIconItem("payments", "وجه نقد و بدهی", Icons.Default.Payments),
        LoanIconItem("favorite", "ازدواج و شخصی", Icons.Default.Favorite),
        LoanIconItem("school", "تحصیلی و رشد", Icons.Default.School),
        LoanIconItem("phone_android", "کالا و دیجیتال", Icons.Default.PhoneAndroid),
        LoanIconItem("shopping_bag", "خرید اقساطی", Icons.Default.ShoppingBag),
        LoanIconItem("store", "کسب‌وکار", Icons.Default.Store),
        LoanIconItem("savings", "صندوق و پس‌انداز", Icons.Default.Savings),
        LoanIconItem("medical_services", "درمان و سلامت", Icons.Default.MedicalServices),
        LoanIconItem("flight", "سفر و زیارت", Icons.Default.Flight),
        LoanIconItem("diamond", "طلا و سرمایه", Icons.Default.Diamond),
        LoanIconItem("build", "تعمیرات و مسکن", Icons.Default.Build),
        LoanIconItem("work", "شغلی و اداری", Icons.Default.Work),
        LoanIconItem("handshake", "شراکت دوستانه", Icons.Default.Handshake)
    )

    private val PRESET_ICONS_BY_ID: Map<String, ImageVector> =
        PRESET_ICONS.associate { it.id to it.icon }

    fun getIconVector(id: String): ImageVector {
        return PRESET_ICONS_BY_ID[id] ?: Icons.Default.AccountBalance
    }

    // Memory-bounded LRU cache (4 MB cap in KB) instead of raw item count
    private val iconCache = object : androidx.collection.LruCache<String, Bitmap>(4 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun loadSampledBitmap(path: String, reqWidth: Int = 120, reqHeight: Int = 120): Bitmap? {
        iconCache.get(path)?.takeIf { !it.isRecycled }?.let { return it }
        return try {
            val file = File(path)
            if (!file.exists()) return null
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
            var inSampleSize = 1
            val maxDim = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
            while (maxDim / (inSampleSize * 2) >= maxOf(reqWidth, reqHeight)) {
                inSampleSize *= 2
            }
            val options = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, options)
            if (bmp != null) iconCache.put(path, bmp)
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun saveCustomIconImage(context: Context, imageUri: Uri): String? {
        return try {
            val iconsDir = File(context.filesDir, "loan_icons")
            if (!iconsDir.exists()) {
                iconsDir.mkdirs()
            }
            val destFile = uniqueIconFile(iconsDir)

            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            context.contentResolver.openInputStream(imageUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOptions)
            }

            val origWidth = boundsOptions.outWidth
            val origHeight = boundsOptions.outHeight
            if (origWidth <= 0 || origHeight <= 0) return null

            var inSampleSize = 1
            val maxDim = maxOf(origWidth, origHeight)
            while (maxDim / (inSampleSize * 2) >= 300) {
                inSampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
            }
            val sampledBitmap = context.contentResolver.openInputStream(imageUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOptions)
            } ?: return null

            val scaled = if (sampledBitmap.width > 300 || sampledBitmap.height > 300) {
                val max = maxOf(sampledBitmap.width, sampledBitmap.height)
                val scale = 300f / max
                Bitmap.createScaledBitmap(
                    sampledBitmap,
                    (sampledBitmap.width * scale).toInt().coerceAtLeast(1),
                    (sampledBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                sampledBitmap
            }

            try {
                FileOutputStream(destFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
                }
            } finally {
                if (scaled !== sampledBitmap && !sampledBitmap.isRecycled) {
                    sampledBitmap.recycle()
                }
                if (!scaled.isRecycled) {
                    scaled.recycle()
                }
            }
            destFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun saveCustomIconBytes(context: Context, bytes: ByteArray): String? {
        return try {
            val iconsDir = File(context.filesDir, "loan_icons")
            if (!iconsDir.exists()) {
                iconsDir.mkdirs()
            }
            val destFile = uniqueIconFile(iconsDir)
            FileOutputStream(destFile).use { out -> out.write(bytes) }
            destFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun uniqueIconFile(iconsDir: File): File {
        repeat(5) {
            val candidate = File(iconsDir, "loan_icon_${System.currentTimeMillis()}_${System.nanoTime()}.png")
            if (!candidate.exists()) return candidate
        }
        return File(iconsDir, "loan_icon_${java.util.UUID.randomUUID()}.png")
    }

    fun deleteCustomIconFile(filePath: String?) {
        if (!filePath.isNullOrBlank()) {
            try {
                iconCache.remove(filePath)
                val file = File(filePath)
                if (file.exists()) {
                    file.delete()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun clearAllCustomIcons(context: Context) {
        runCatching {
            iconCache.evictAll()
            val iconsDir = File(context.filesDir, "loan_icons")
            if (iconsDir.exists()) {
                iconsDir.listFiles()?.forEach { it.delete() }
            }
        }
    }
}

@Composable
fun LoanIconDisplay(
    iconName: String,
    iconShape: String,
    customIconPath: String?,
    tintColor: Color,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    val shape = if (iconShape == "CIRCLE") CircleShape else RoundedCornerShape(12.dp)

    var customBitmap by remember(customIconPath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(customIconPath) {
        val path = customIconPath
        customBitmap = if (!path.isNullOrBlank()) {
            withContext(Dispatchers.IO) { LoanIconHelper.loadSampledBitmap(path) }
        } else null
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tintColor.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        val loadedBitmap = customBitmap
        if (loadedBitmap != null && !loadedBitmap.isRecycled) {
            Image(
                bitmap = loadedBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(shape)
            )
        } else {
            val vector = LoanIconHelper.getIconVector(iconName)
            Icon(
                imageVector = vector,
                contentDescription = null,
                tint = tintColor,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

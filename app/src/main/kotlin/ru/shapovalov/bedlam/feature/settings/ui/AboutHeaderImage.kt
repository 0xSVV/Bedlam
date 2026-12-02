package ru.shapovalov.bedlam.feature.settings.ui

import android.content.res.Resources
import android.graphics.ImageDecoder
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.shapovalov.bedlam.R
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

internal object AboutHeaderImage {
    @Volatile
    private var lastEntry: Pair<Int, WeakReference<ImageBitmap>>? = null

    fun cached(width: Int): ImageBitmap? =
        lastEntry?.takeIf { it.first == width }?.second?.get()

    suspend fun load(resources: Resources, width: Int): ImageBitmap = withContext(Dispatchers.IO) {
        cached(width)?.let { return@withContext it }
        val source = ImageDecoder.createSource(resources, R.drawable.about_header)
        // Use default hardware allocator (single GPU copy instead of double CPU+GPU RAM)
        // and WeakReference so the banner is reclaimed after leaving About.
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val targetWidth = width.coerceIn(1, info.size.width)
            val targetHeight = (info.size.height.toFloat() * targetWidth / info.size.width)
                .roundToInt()
                .coerceAtLeast(1)
            decoder.setTargetSize(targetWidth, targetHeight)
        }.asImageBitmap().also {
            lastEntry = width to WeakReference(it)
        }
    }
}

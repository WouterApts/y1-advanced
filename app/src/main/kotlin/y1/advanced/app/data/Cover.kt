package y1.advanced.app.data

import y1.advanced.app.R
import y1.advanced.app.ui.training.CoverBitmaps
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

internal enum class CoverArt(val id: String, @DrawableRes val res: Int, val label: String,
    zoom: Float = 1f, val alignment: Alignment = Alignment.Center, val sport: Sport = Sport.Tennis) {
    ForehandMan("forehand-man", R.drawable.cover_forehand_man, "Forehand, man", zoom = 1.3f),
    ForehandWoman("forehand-woman", R.drawable.cover_forehand_woman, "Forehand, woman", zoom = 1.3f),
    BackhandMan("backhand-man", R.drawable.cover_backhand_man, "Backhand, man"),
    // Leave room above the raised racket and below both shoes.
    BackhandWoman("backhand-woman", R.drawable.cover_backhand_woman, "Backhand, woman",
        zoom = 1.2f, alignment = BiasAlignment(.35f, -.25f)),
    PadelLungeMan("padel-lunge-man", R.drawable.cover_padel_lunge_man, "Padel lunge, man", sport = Sport.Padel),
    PickleballForehandWoman("pickleball-forehand-woman", R.drawable.cover_pickleball_forehand_woman,
        "Pickleball forehand, woman", zoom = 1.19f, sport = Sport.Pickleball);

    val key get() = "art:$id"
    val contentScale: ContentScale = object : ContentScale {
        override fun computeScaleFactor(srcSize: Size, dstSize: Size) =
            ContentScale.Crop.computeScaleFactor(srcSize, dstSize) * zoom
    }
}

internal sealed interface Cover {
    val key: String?
    val label: String

    data class Art(val art: CoverArt) : Cover {
        override val key get() = art.key
        override val label get() = art.label
    }

    data class Photo(val file: String) : Cover {
        override val key get() = "photo:$file"
        override val label get() = "Your photo"
    }

    data object Court : Cover {
        override val key: String? = null
        override val label = "Court"
    }
}

internal fun coverOf(key: String?): Cover = when {
    key == null -> Cover.Court
    key.startsWith("art:") -> CoverArt.entries.find { it.id == key.removePrefix("art:") }?.let { Cover.Art(it) } ?: Cover.Court
    // Allow a bare file name only, so a stored key can never point outside the covers folder.
    key.startsWith("photo:") -> key.removePrefix("photo:").takeIf { it.isNotBlank() && '/' !in it && it != ".." }
        ?.let { Cover.Photo(it) } ?: Cover.Court
    else -> Cover.Court
}

internal object CoverPhotos {
    private const val LongSide = 1600

    fun file(context: Context, photo: Cover.Photo) = File(File(context.filesDir, "covers"), photo.file)

    suspend fun import(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val long = maxOf(info.size.width, info.size.height)
                if (long > LongSide) {
                    val scale = LongSide.toFloat() / long
                    decoder.setTargetSize((info.size.width * scale).roundToInt(), (info.size.height * scale).roundToInt())
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val photo = Cover.Photo("${UUID.randomUUID()}.jpg")
            val target = file(context, photo)
            target.parentFile?.mkdirs()
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            photo.key
        }.getOrNull()
    }

    fun duplicate(context: Context, key: String?): String? {
        val photo = coverOf(key) as? Cover.Photo ?: return key
        val copy = Cover.Photo("${UUID.randomUUID()}.jpg")
        return runCatching { file(context, photo).copyTo(file(context, copy)); copy.key }.getOrNull()
    }

    fun delete(context: Context, key: String?) {
        val photo = coverOf(key) as? Cover.Photo ?: return
        file(context, photo).delete()
        CoverBitmaps.forget(photo.key)
    }
}

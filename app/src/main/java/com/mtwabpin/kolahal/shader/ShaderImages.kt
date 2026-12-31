// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import com.mtwabpin.kolahal.LauncherApp
import com.mtwabpin.kolahal.data.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import kotlin.math.roundToInt

/**
 * The photos people pick for shaders ([ShaderMeta.Image]): one for each shader and image name, in Kolahal's own files
 * (`files/shader-images/<shader>/<image>.png`), so home, the live wallpaper (a process of its own, which reads the
 * file) and Lab's pictures all draw the same one.
 * - A picked photo is decoded once, upright as its EXIF says, and made smaller until its long side is at most the
 *   screen's, and never more than [MAX_SIDE] ([fit]). Then it is saved, and a photo picked later replaces it.
 * - Resetting a shader's parameters keeps its photo. Removing the user's own shader removes its photos, unless
 *   Kolahal has a shader of that name ([Shaders.remove]).
 * - Kolahal's backup carries them ([com.mtwabpin.kolahal.data.Backup]); Android's cloud backup doesn't.
 *
 * Reads and writes files: not on the main thread.
 */
object ShaderImages {
    /** The folder in Kolahal's files. */
    const val DIR = "shader-images"

    /** The longest side a photo is kept at, in px, also on a larger screen. */
    const val MAX_SIDE = 2048

    /** The most a backup's photo may have, in bytes: far more than a PNG of [MAX_SIDE] needs. */
    const val MAX_BYTES = 32 * 1024 * 1024

    private const val EXT = "png"

    private val IMAGE_NAME = Regex("""[A-Za-z_]\w*""")

    private val _version = MutableStateFlow(0)

    /** Grows when a photo is picked or removed in this process. */
    val version: StateFlow<Int> = _version.asStateFlow()

    // ---- the size it is kept at (pure) ---------------------------------------------------------

    /** The longest side a photo is kept at on a screen of [screenW] × [screenH] px: the screen's, at most [MAX_SIDE]. */
    fun longSide(screenW: Int, screenH: Int): Int {
        val screen = maxOf(screenW, screenH)
        return if (screen <= 0) MAX_SIDE else screen.coerceAtMost(MAX_SIDE)
    }

    /**
     * The size a photo of [width] × [height] px is kept at: as it is when its long side is at most [longest], else
     * smaller in proportion until it is, and never under 1 px a side. 0, 0 for a photo with no pixels.
     */
    fun fit(width: Int, height: Int, longest: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 0 to 0
        val long = maxOf(width, height)
        if (long <= longest || longest <= 0) return width to height
        val scale = longest.toDouble() / long
        return (width * scale).roundToInt().coerceIn(1, longest) to (height * scale).roundToInt().coerceIn(1, longest)
    }

    /**
     * The power of two a picture of [width] × [height] px is decoded at ([BitmapFactory.Options.inSampleSize]) before
     * [fit] makes it [longest]: the largest that keeps its long side at least [longest], so the decoded picture is
     * under twice [longest] a side. 1 for a picture that fits.
     */
    fun sampleSize(width: Int, height: Int, longest: Int): Int {
        val long = maxOf(width, height)
        if (longest <= 0 || long <= longest) return 1
        var sample = 1
        while (long / (sample * 2) >= longest) sample *= 2
        return sample
    }

    /** Whether [shader] and [image] can name a photo: a shader's name and a uniform's. Nothing else reaches the files. */
    fun valid(shader: String, image: String): Boolean = ShaderCatalog.valid(shader) && IMAGE_NAME.matches(image)

    // ---- the files --------------------------------------------------------------------------------

    private fun dir(context: Context) = File(context.filesDir, DIR)

    /** The file of [shader]'s photo [image]. */
    fun file(context: Context, shader: String, image: String): File {
        require(valid(shader, image)) { "'$shader' and '$image' can't name a photo" }
        return File(File(dir(context), shader), "$image.$EXT")
    }

    /** Whether [shader] has its photo [image]. */
    fun has(context: Context, shader: String, image: String): Boolean =
        valid(shader, image) && file(context, shader, image).isFile

    /** What tells this photo from another: when its file was written and its size. 0 when there is none. */
    fun stamp(context: Context, shader: String, image: String): Long {
        if (!valid(shader, image)) return 0L
        val f = file(context, shader, image)
        return if (f.isFile) f.lastModified() * 31 + f.length() else 0L
    }

    /** The photo for [meta]'s `@image` in shader [shader]; null when it has no `@image` or none was picked. */
    fun read(context: Context, shader: String, meta: ShaderMeta): Bitmap? = meta.image?.let { read(context, shader, it.name) }

    /**
     * [shader]'s photo [image], decoded once and kept while its file stays the same ([stamp]); null when there is none
     * or it can't be read.
     */
    fun read(context: Context, shader: String, image: String): Bitmap? {
        val stamp = stamp(context, shader, image)
        val key = "$shader/$image"
        if (stamp == 0L) {
            synchronized(cache) { cache.remove(key) }
            return null
        }
        synchronized(cache) { cache[key]?.takeIf { it.first == stamp }?.let { return it.second } }
        val bitmap = runCatching {
            BitmapFactory.decodeFile(
                file(context, shader, image).path,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
            )
        }.getOrNull() ?: return null
        synchronized(cache) {
            cache[key] = stamp to bitmap
            while (cache.size > CACHED) cache.remove(cache.keys.first())
            // In home's process only: what is kept after time away is chosen by the apps used most, which no other process knows.
            if (!letsGo && Singleton.inMainProcess) {
                letsGo = true
                LauncherApp.keepsInMemory { synchronized(cache) { cache.clear() } }
            }
        }
        return bitmap
    }

    /**
     * The photo for [meta]'s `@image` in [shader] as it was decoded last in this process, without a look at its file:
     * what a surface made again shows at once, until [read] says what the file holds now. Null when none was read.
     */
    fun peek(shader: String, meta: ShaderMeta): Bitmap? {
        val image = meta.image ?: return null
        return synchronized(cache) { cache["$shader/${image.name}"]?.second }
    }

    /**
     * The photos decoded last, by shader and image, with their [stamp]: up to 16 MB each. Let go when home is away a while
     * or memory is short; a surface that draws one holds it itself.
     */
    private val cache = LinkedHashMap<String, Pair<Long, Bitmap>>()
    private const val CACHED = 2

    /** Whether [cache] is one of those the app lets go ([LauncherApp.keepsInMemory]). Read and set under the lock on [cache]. */
    private var letsGo = false

    /**
     * Decodes the photo at [uri] (from Android's photo picker), upright as its EXIF says and as small as [fit] keeps
     * it for this screen, and saves it as [shader]'s photo [image], over the one before. Throws when it can't be read.
     */
    fun pick(context: Context, shader: String, image: String, uri: Uri) {
        val longest = screenSide(context)
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            // Drawn by a shader on the GPU and read as pixels in a test: a bitmap in memory, not a hardware one.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val (w, h) = fit(info.size.width, info.size.height, longest)
            if (w > 0 && h > 0 && (w != info.size.width || h != info.size.height)) decoder.setTargetSize(w, h)
        }
        try {
            save(context, shader, image, bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    /** The screen's long side in px, for [longSide]. */
    private fun screenSide(context: Context): Int {
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds }.getOrNull()
        } else null
        val metrics = context.resources.displayMetrics
        return longSide(bounds?.width() ?: metrics.widthPixels, bounds?.height() ?: metrics.heightPixels)
    }

    /** Saves [bitmap] as [shader]'s photo [image], over the one before: whole, or not at all. */
    fun save(context: Context, shader: String, image: String, bitmap: Bitmap) {
        val target = file(context, shader, image)
        write(target) { out -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "the photo can't be saved" } }
    }

    /**
     * Saves [bytes], a picture as a backup holds it, as [shader]'s photo [image]. A picture with a side over [MAX_SIDE]
     * (only an edited file has one) is made smaller to [MAX_SIDE] first ([sampleSize], [fit]), as home and the live
     * wallpaper decode it whole. False, and nothing saved, when the names can't name a photo or the bytes aren't a
     * picture.
     */
    fun restore(context: Context, shader: String, image: String, bytes: ByteArray): Boolean {
        if (!valid(shader, image) || bytes.size > MAX_BYTES) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        if (maxOf(bounds.outWidth, bounds.outHeight) <= MAX_SIDE) {
            return runCatching { write(file(context, shader, image)) { it.write(bytes) } }.isSuccess
        }
        return runCatching {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)) { "not a picture" }
            val (w, h) = fit(decoded.width, decoded.height, MAX_SIDE)
            val smaller = if (w != decoded.width || h != decoded.height) Bitmap.createScaledBitmap(decoded, w, h, true) else decoded
            try {
                save(context, shader, image, smaller)
            } finally {
                if (smaller !== decoded) smaller.recycle()
                decoded.recycle()
            }
        }.isSuccess
    }

    private fun write(target: File, body: (java.io.OutputStream) -> Unit) {
        target.parentFile?.mkdirs()
        // Under another name first: the live wallpaper may read the file meanwhile.
        val part = File(target.parentFile, target.name + ".part")
        try {
            part.outputStream().use(body)
            check(part.renameTo(target)) { "the photo can't be saved" }
        } finally {
            part.delete()
        }
        _version.update { it + 1 }
    }

    /** Removes [shader]'s photo [image]. False when there was none. */
    fun remove(context: Context, shader: String, image: String): Boolean {
        if (!valid(shader, image)) return false
        val gone = file(context, shader, image).delete()
        synchronized(cache) { cache.remove("$shader/$image") }
        if (gone) _version.update { it + 1 }
        return gone
    }

    /** Removes every photo of [shader]: its file is gone. */
    fun removeAll(context: Context, shader: String) {
        if (!ShaderCatalog.valid(shader)) return
        val folder = File(dir(context), shader)
        if (!folder.exists()) return
        folder.deleteRecursively()
        synchronized(cache) { cache.keys.removeAll { it.startsWith("$shader/") } }
        _version.update { it + 1 }
    }

    /** The files of [shader]'s photos, by image name, so an undo can put them back ([restore]). Empty when it has none. */
    fun bytes(context: Context, shader: String): Map<String, ByteArray> =
        all(context).filter { it.shader == shader }.associate { it.image to it.file.readBytes() }

    /** One photo as [all] lists it: its shader, its image name and its file. */
    data class Saved(val shader: String, val image: String, val file: File)

    /** Every photo there is, by shader and image name, for a backup. */
    fun all(context: Context): List<Saved> =
        dir(context).listFiles().orEmpty().filter { it.isDirectory && ShaderCatalog.valid(it.name) }.sortedBy { it.name }
            .flatMap { folder ->
                folder.listFiles().orEmpty()
                    .filter { it.isFile && it.extension == EXT && IMAGE_NAME.matches(it.nameWithoutExtension) }
                    .sortedBy { it.name }
                    .map { Saved(folder.name, it.nameWithoutExtension, it) }
            }
}

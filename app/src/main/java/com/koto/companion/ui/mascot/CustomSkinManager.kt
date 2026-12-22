package com.koto.companion.ui.mascot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import com.koto.companion.domain.model.CustomSkinRecord
import com.koto.companion.domain.model.MascotPose
import com.koto.companion.domain.model.MascotSkinRules
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Result of importing a custom PNG, WebP, or ZIP sprite-pack skin offline.
 */
sealed interface SkinImportResult {
    data class Success(val record: CustomSkinRecord) : SkinImportResult
    data class Failure(val reason: String) : SkinImportResult
}

/**
 * Safe offline custom skin storage and active-skin-only bitmap loader.
 * - Accepts PNG, WebP, or ZIP sprite packs (strict Zip Slip validation + entry/size caps).
 * - Normalizes imported sprites to max 512x512 RGBA PNG on a transparent canvas.
 * - Keeps memory tight by caching only the active skin's decoded bitmaps on demand.
 */
object CustomSkinManager {
    private const val SKINS_ROOT_DIR = "koto_skins"
    private const val MAX_SPRITE_DIM_PX = 512
    private const val MAX_ZIP_ENTRIES = 24
    private const val MAX_SINGLE_FILE_BYTES = 12 * 1024 * 1024
    private const val MAX_ZIP_TOTAL_BYTES = 24 * 1024 * 1024

    private fun skinsRoot(context: Context): File = File(context.filesDir, SKINS_ROOT_DIR).apply { mkdirs() }

    private fun skinDir(context: Context, dirName: String): File? {
        if (!MascotSkinRules.isSafeDirName(dirName)) return null
        val root = skinsRoot(context).canonicalFile
        val candidate = File(root, dirName).canonicalFile
        return if (candidate.path.startsWith(root.path + File.separator)) candidate else null
    }

    fun getPoseFile(context: Context, dirName: String, pose: MascotPose): File? {
        val dir = skinDir(context, dirName) ?: return null
        val direct = File(dir, "${pose.name.lowercase()}.png")
        if (direct.isFile) return direct
        val front = File(dir, "${MascotPose.FRONT.name.lowercase()}.png")
        return if (front.isFile) front else null
    }

    fun loadPoseBitmap(context: Context, dirName: String, pose: MascotPose, maxDimPx: Int = MAX_SPRITE_DIM_PX): Bitmap? {
        val file = getPoseFile(context, dirName, pose) ?: return null
        return decodeDownsampledFile(file, maxDimPx)
    }

    fun loadActiveSpriteBitmap(
        context: Context,
        skinId: String,
        pose: MascotPose,
        customSkins: List<CustomSkinRecord>,
        maxDimPx: Int = MAX_SPRITE_DIM_PX
    ): Bitmap? {
        val spec = MascotSkinCatalog.findById(skinId, customSkins)
        if (!spec.isBuiltIn && spec.customDirName != null) {
            val raw = loadPoseBitmap(context, spec.customDirName, pose, maxDimPx)
            if (raw != null) {
                val mirror = (pose == MascotPose.SIDE_LEFT || pose == MascotPose.THREE_QUARTER_LEFT) &&
                    pose !in spec.supportedPoses
                return if (mirror) mirrorHorizontalAndRecycle(raw) else raw
            }
        }
        val resolved = MascotSkinCatalog.resolveBuiltInDrawable(skinId, pose)
        val raw = decodeDownsampledResource(context, resolved.resId, maxDimPx) ?: return null
        return if (resolved.mirrorX) mirrorHorizontalAndRecycle(raw) else raw
    }

    fun importFromUri(context: Context, uri: Uri, customName: String? = null): SkinImportResult {
        return try {
            val displayName = resolveDisplayName(context, uri)
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val ext = displayName.substringAfterLast('.', "").lowercase()
            val isZip = mime.contains("zip") || ext == "zip"
            val id = "custom_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            val dirName = id
            val targetDir = skinDir(context, dirName)
                ?: return SkinImportResult.Failure("Не удалось подготовить папку скина")
            targetDir.mkdirs()

            val friendlyName = (customName?.trim().takeUnless { it.isNullOrBlank() }
                ?: displayName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
                ).ifEmpty { "Свой скин" }.take(28)

            val savedPoses = mutableListOf<MascotPose>()
            if (isZip) {
                val imported = importZipPack(context, uri, targetDir)
                if (imported.isEmpty()) {
                    targetDir.deleteRecursively()
                    return SkinImportResult.Failure("В ZIP не найдено PNG/WebP изображений маскота")
                }
                savedPoses.addAll(imported)
            } else {
                val bytes = readCappedBytes(context, uri, MAX_SINGLE_FILE_BYTES)
                if (bytes == null) {
                    targetDir.deleteRecursively()
                    return SkinImportResult.Failure("Файл слишком большой (макс. 12 МБ) или не читается")
                }
                val bmp = decodeDownsampledBytes(bytes, MAX_SPRITE_DIM_PX)
                if (bmp == null) {
                    targetDir.deleteRecursively()
                    return SkinImportResult.Failure("Поддерживаются только корректные PNG, WebP или ZIP")
                }
                val saved = writeNormalizedPng(bmp, File(targetDir, "${MascotPose.FRONT.name.lowercase()}.png"))
                bmp.recycle()
                if (!saved) {
                    targetDir.deleteRecursively()
                    return SkinImportResult.Failure("Не удалось сохранить PNG скина")
                }
                savedPoses.add(MascotPose.FRONT)
            }

            if (MascotPose.FRONT !in savedPoses) {
                // Ensure a front fallback exists for previews and widgets
                val first = savedPoses.first()
                val firstFile = File(targetDir, "${first.name.lowercase()}.png")
                val frontFile = File(targetDir, "${MascotPose.FRONT.name.lowercase()}.png")
                if (firstFile.isFile) firstFile.copyTo(frontFile, overwrite = true)
                savedPoses.add(0, MascotPose.FRONT)
            }

            val record = CustomSkinRecord(
                id = id,
                name = friendlyName,
                subtitle = if (savedPoses.size > 1) "ZIP-пак · ${savedPoses.size} угл." else "Свой PNG/WebP",
                dirName = dirName,
                supportedPoseNames = savedPoses.distinct().map { it.name },
                importedAtMs = System.currentTimeMillis()
            )
            SkinImportResult.Success(record)
        } catch (err: Exception) {
            SkinImportResult.Failure(err.message ?: "Ошибка импорта скина")
        }
    }

    fun deleteCustomSkin(context: Context, dirName: String): Boolean {
        val dir = skinDir(context, dirName) ?: return false
        return runCatching { dir.deleteRecursively() }.getOrDefault(false)
    }

    private fun importZipPack(context: Context, uri: Uri, targetDir: File): List<MascotPose> {
        val found = linkedSetOf<MascotPose>()
        var totalRead = 0
        var entries = 0
        var fallbackCandidateBytes: ByteArray? = null

        context.contentResolver.openInputStream(uri)?.use { rawIn ->
            ZipInputStream(rawIn).use { zis ->
                while (entries < MAX_ZIP_ENTRIES) {
                    val entry = zis.nextEntry ?: break
                    entries++
                    val name = entry.name
                    if (entry.isDirectory || !MascotSkinRules.isSafeZipEntryName(name)) {
                        zis.closeEntry()
                        continue
                    }
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext != "png" && ext != "webp") {
                        zis.closeEntry()
                        continue
                    }
                    val remaining = (MAX_ZIP_TOTAL_BYTES - totalRead).coerceAtMost(MAX_SINGLE_FILE_BYTES)
                    if (remaining <= 0) {
                        zis.closeEntry()
                        break
                    }
                    val data = readStreamCapped(zis, remaining)
                    if (data == null) {
                        zis.closeEntry()
                        continue
                    }
                    totalRead += data.size
                    val pose = MascotSkinRules.classifyPoseFromFilename(name)
                    if (pose != null) {
                        decodeDownsampledBytes(data, MAX_SPRITE_DIM_PX)?.let { bmp ->
                            val ok = writeNormalizedPng(bmp, File(targetDir, "${pose.name.lowercase()}.png"))
                            bmp.recycle()
                            if (ok) found.add(pose)
                        }
                    } else if (fallbackCandidateBytes == null) {
                        fallbackCandidateBytes = data
                    }
                    zis.closeEntry()
                }
            }
        }

        if (found.isEmpty() && fallbackCandidateBytes != null) {
            decodeDownsampledBytes(fallbackCandidateBytes!!, MAX_SPRITE_DIM_PX)?.let { bmp ->
                if (writeNormalizedPng(bmp, File(targetDir, "${MascotPose.FRONT.name.lowercase()}.png"))) {
                    found.add(MascotPose.FRONT)
                }
                bmp.recycle()
            }
        }
        return found.toList()
    }

    private fun writeNormalizedPng(src: Bitmap, dest: File): Boolean {
        return runCatching {
            val canvasSize = MAX_SPRITE_DIM_PX
            val maxW = (canvasSize * 0.90f).roundToInt()
            val maxH = (canvasSize * 0.86f).roundToInt()
            val ratio = minOf(maxW.toFloat() / max(1, src.width), maxH.toFloat() / max(1, src.height), 1f)
            val tw = (src.width * ratio).roundToInt().coerceAtLeast(1)
            val th = (src.height * ratio).roundToInt().coerceAtLeast(1)
            val ox = (canvasSize - tw) / 2f
            val oy = (canvasSize * 0.93f - th).coerceAtLeast(10f)

            val out = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val scaled = Bitmap.createScaledBitmap(src, tw, th, true)
            canvas.drawBitmap(scaled, ox, oy, null)
            if (scaled !== src) scaled.recycle()

            FileOutputStream(dest).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            out.recycle()
            true
        }.getOrDefault(false)
    }

    private fun mirrorHorizontalAndRecycle(src: Bitmap): Bitmap {
        val matrix = Matrix().apply { preScale(-1f, 1f) }
        val flipped = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (flipped !== src) src.recycle()
        return flipped
    }

    private fun decodeDownsampledFile(file: File, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun decodeDownsampledResource(context: Context, resId: Int, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeResource(context.resources, resId, opts)
    }

    private fun decodeDownsampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun computeSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        while (width / sample > maxDim * 2 || height / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    private fun readCappedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            readStreamCapped(input, maxBytes)
        }
    }

    private fun readStreamCapped(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val v = c.getString(idx)
                    if (!v.isNullOrBlank()) return v
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "custom_skin.png"
    }
}

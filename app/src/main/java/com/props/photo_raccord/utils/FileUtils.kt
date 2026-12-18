package com.props.photo_raccord.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.hypot
import kotlin.math.roundToInt
import androidx.core.graphics.createBitmap

/**
 * Décode une image en tentant d'abord sa pleine résolution d'origine — que ce soit une
 * photo prise par l'appareil (résolution max du capteur) ou un fichier importé (résolution
 * d'origine du fichier). Aucune réduction n'est appliquée par défaut. Si la mémoire
 * disponible ne suit pas sur cet appareil précis (OutOfMemoryError), réduit progressivement
 * plutôt que de faire planter l'application.
 *
 * Applique aussi la rotation indiquée par le tag EXIF Orientation du fichier source (voir
 * [applyExifRotation]) avant de retourner le bitmap, pour que le bandeau — toujours dessiné
 * après cet appel par les fonctions appelantes — soit posé sur une image déjà correctement
 * orientée.
 */
fun decodeFullResolutionSafely(path: String): Bitmap {
    var sampleSize = 1
    var lastError: OutOfMemoryError? = null
    repeat(4) {
        try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeFile(path, options)
                ?: throw IllegalArgumentException("Échec du décodage du bitmap")
            return applyExifRotation(bitmap, path)
        } catch (e: OutOfMemoryError) {
            lastError = e
            System.gc()
            sampleSize *= 2
        }
    }
    throw lastError ?: IllegalArgumentException("Mémoire insuffisante pour traiter cette image")
}

/**
 * Applique la rotation indiquée par le tag EXIF Orientation du fichier source.
 *
 * BitmapFactory ignore ce tag lors du décodage : sans cette étape, une photo prise portrait
 * (CameraX n'écrit que le tag EXIF, il ne pivote pas les pixels), ou importée depuis un autre
 * téléphone ou un appareil photo qui fait de même, ressortirait couchée — avec le bandeau
 * posé du mauvais côté puisqu'il est dessiné après coup sur les pixels tels que décodés.
 *
 * Ne fait rien (retourne le bitmap tel quel, sans allocation supplémentaire) si aucune
 * rotation n'est nécessaire — le cas le plus courant (paysage, ou source déjà correctement
 * orientée).
 */
private fun applyExifRotation(bitmap: Bitmap, path: String): Bitmap {
    val rotation = try {
        ExifInterface(path).rotationDegrees
    } catch (e: Exception) {
        0
    }
    if (rotation == 0) return bitmap
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}

/** Creates a new bitmap with the original photo untouched and the banner appended below it. */
@SuppressLint("UseKtx")
fun createBanneredBitmap(
    source: Bitmap,
    projet: String,
    date: String,
    decor: String,
    sequence: String,
    prise: Int?
): Bitmap {
    val bannerHeight = (source.height * 0.08f).toInt().coerceAtLeast(1)
    val result = Bitmap.createBitmap(
        source.width,
        source.height + bannerHeight,
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(result)
    canvas.drawBitmap(source, 0f, 0f, null)
    drawInfoBanner(
        canvas,
        source.width,
        source.height.toFloat(),
        result.height.toFloat(),
        projet,
        date,
        decor,
        sequence,
        prise
    )
    return result
}

fun updatePhotoBanner(
    context: Context,
    photoUriString: String,
    projet: String,
    newSequence: String,
    newDecor: String,
    date: String,
    prise: Int?
): Boolean {
    try {
        val uri = photoUriString.toUri()
        val sourceBitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: return false

        val photoHeight = (sourceBitmap.height / 1.08f).toInt()
        if (photoHeight <= 0 || photoHeight >= sourceBitmap.height) {
            sourceBitmap.recycle()
            return false
        }

        val photoOnly = Bitmap.createBitmap(sourceBitmap, 0, 0, sourceBitmap.width, photoHeight)
        val updatedBitmap = createBanneredBitmap(photoOnly, projet, date, newDecor, newSequence, prise)

        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            updatedBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        } ?: return false

        writePhotoExif(context, uri, projet, newSequence, newDecor)

        photoOnly.recycle()
        updatedBitmap.recycle()
        sourceBitmap.recycle()
        return true
    } catch (e: Exception) {
        Log.e("FileUtils", "Erreur bandeau", e)
        return false
    }
}

/** Quadrilatère en pixels, dans l'espace de l'image source (bandeau exclu). */
data class CropQuad(
    val topLeft: PointF,
    val topRight: PointF,
    val bottomRight: PointF,
    val bottomLeft: PointF
)

/** Pivote un bitmap de [degrees] degrés dans le sens horaire. Retourne la source si 0°. */
fun rotateBitmapCW(source: Bitmap, degrees: Int): Bitmap {
    val d = ((degrees % 360) + 360) % 360
    if (d == 0) return source
    val matrix = Matrix().apply { postRotate(d.toFloat()) }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}

/**
 * Recadre [source] selon le quadrilatère [quad] en corrigeant la perspective :
 * le quadrilatère (trapèze, parallélogramme déformé…) est « redressé » en rectangle.
 *
 * La taille du rectangle de sortie est estimée à partir des longueurs moyennes des
 * côtés opposés (approximation raisonnable tant que l'angle de prise de vue n'est
 * pas trop rasant). Retourne null si le quadrilatère est dégénéré ou trop petit.
 */
fun perspectiveCropBitmap(source: Bitmap, quad: CropQuad): Bitmap? {
    val w = source.width
    val h = source.height
    if (w <= 0 || h <= 0) return null

    fun clamp(p: PointF) = PointF(p.x.coerceIn(0f, w.toFloat()), p.y.coerceIn(0f, h.toFloat()))
    val tl = clamp(quad.topLeft)
    val tr = clamp(quad.topRight)
    val br = clamp(quad.bottomRight)
    val bl = clamp(quad.bottomLeft)

    fun dist(a: PointF, b: PointF): Float = hypot(a.x - b.x, a.y - b.y)
    val outW = ((dist(tl, tr) + dist(bl, br)) / 2f).roundToInt()
    val outH = ((dist(tl, bl) + dist(tr, br)) / 2f).roundToInt()
    if (outW < 16 || outH < 16) return null

    val src = floatArrayOf(tl.x, tl.y, tr.x, tr.y, br.x, br.y, bl.x, bl.y)
    val dst = floatArrayOf(
        0f, 0f,
        outW.toFloat(), 0f,
        outW.toFloat(), outH.toFloat(),
        0f, outH.toFloat()
    )

    val matrix = Matrix()
    // setPolyToPoly avec 4 points calcule une homographie complète : c'est ce qui
    // distingue la correction de perspective d'un simple recadrage rectangulaire.
    if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return null

    val result = createBitmap(outW, outH)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.drawBitmap(source, matrix, paint)
    return result
}

/**
 * Recadre une photo déjà enregistrée (avec son bandeau) selon [quad], puis réécrit
 * le fichier : bandeau retiré → rotation éventuelle → recadrage perspective →
 * nouveau bandeau identique → EXIF.
 *
 * [quad] est exprimé en pixels dans l'espace de la partie photo APRÈS rotation
 * de [rotationSteps] × 90° (même repère que l'aperçu de l'écran de recadrage).
 *
 * Retourne true si la réécriture a réussi, false sinon (fichier laissé intact).
 */
fun cropPhotoWithPerspective(
    context: Context,
    photoUriString: String,
    projet: String,
    sequence: String,
    decor: String,
    date: String,
    prise: Int?,
    quad: CropQuad,
    rotationSteps: Int
): Boolean {
    try {
        val uri = photoUriString.toUri()
        val sourceBitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: return false

        // Même invariant que updatePhotoBanner : le bandeau occupe les 8 % inférieurs.
        val photoHeight = (sourceBitmap.height / 1.08f).toInt()
        if (photoHeight <= 0 || photoHeight >= sourceBitmap.height) {
            sourceBitmap.recycle()
            return false
        }
        val photoOnly = Bitmap.createBitmap(sourceBitmap, 0, 0, sourceBitmap.width, photoHeight)
        sourceBitmap.recycle() // libéré tôt : plus utilisé

        val rotated = rotateBitmapCW(photoOnly, rotationSteps * 90)
        if (rotated !== photoOnly) photoOnly.recycle()

        val cropped = perspectiveCropBitmap(rotated, quad)
        rotated.recycle()
        if (cropped == null) return false

        val updatedBitmap = createBanneredBitmap(cropped, projet, date, decor, sequence, prise)

        val success = context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            updatedBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            true
        } ?: false

        if (success) {
            writePhotoExif(context, uri, projet, sequence, decor)
        }

        cropped.recycle()
        updatedBitmap.recycle()
        return success
    } catch (e: Exception) {
        Log.e("FileUtils", "Erreur recadrage perspective", e)
        return false
    }
}

/**
 * Decodes an image selected through Android's document picker.
 *
 * Some document providers return streams that cannot reliably be decoded twice
 * with BitmapFactory (for example cloud/document-provider implementations).
 * We therefore copy the selected document to a temporary local file first and
 * perform both the bounds read and the actual decode from that same file.
 *
 * La résolution d'origine du fichier importé est conservée telle quelle (aucune
 * réduction n'est appliquée) ; seul un manque de mémoire réel sur l'appareil
 * déclenche un repli progressif via [decodeFullResolutionSafely].
 */
private fun decodeSelectedImage(
    context: Context,
    sourceUri: Uri
): Bitmap {
    val tempFile = File.createTempFile("photo_import_", ".img", context.cacheDir)

    try {
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalArgumentException("Impossible d'ouvrir l'image sélectionnée")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempFile.absolutePath, bounds)

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Image invalide ou format non pris en charge")
        }

        return decodeFullResolutionSafely(tempFile.absolutePath)
    } finally {
        tempFile.delete()
    }
}

@SuppressLint("UseKtx")
fun importAndProcessPhoto(
    context: Context,
    sourceUri: Uri,
    projet: String,
    sequence: String,
    decor: String,
    prise: Int? = null
): Pair<String, String> {
    val prefs = context.getSharedPreferences("photo_raccord_prefs", Context.MODE_PRIVATE)
    val customTreeUriString = prefs.getString("storage_tree_uri", null)
    val importDate = Date()
    // Locale.ROOT : voir le commentaire équivalent dans CameraUtils.kt (takeAndProcessPhoto).
    val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).format(importDate)
    // sanitizeForDirectoryName : voir le commentaire équivalent dans CameraUtils.kt
    // (takeAndProcessPhoto) — safeProjet sert de nom de dossier physique plus bas.
    val safeProjet = sanitizeForDirectoryName(projet)

    // Le dossier personnalisé peut être configuré (storage_tree_uri) sans être réellement
    // utilisable : autorisation SAF perdue OU dossier supprimé/déplacé/indisponible (voir
    // checkStorageAccess). Auparavant, seule la permission était vérifiée : un dossier
    // physiquement supprimé mais avec une autorisation encore valide faisait planter
    // l'import avec une erreur brute au lieu de basculer sur le stockage par défaut.
    val storageStatus = checkStorageAccess(context, customTreeUriString)
    val useCustomTree = storageStatus == StorageStatus.Ok

    if (storageStatus == StorageStatus.PermissionLost || storageStatus == StorageStatus.FolderMissing) {
        Log.w("FileUtils", "Dossier configuré inutilisable ($storageStatus), retour au stockage par défaut")
        try {
            context.contentResolver.releasePersistableUriPermission(
                customTreeUriString!!.toUri(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (e: Exception) {
            Log.w("FileUtils", "Impossible de libérer l'autorisation", e)
        }
        prefs.edit().remove("storage_tree_uri").apply()
    }

    // Decode from a local temporary copy rather than directly from the
    // document-provider stream. This fixes imports from providers for which
    // BitmapFactory cannot reliably decode the selected URI.
    val bitmap = decodeSelectedImage(context, sourceUri)
    val finalBitmap = createBanneredBitmap(bitmap, projet, date, decor, sequence, prise)
    var finalUri: Uri?

    try {
        if (useCustomTree) {
            val rootDir = DocumentFile.fromTreeUri(context, customTreeUriString!!.toUri())
                ?: throw IllegalArgumentException("Dossier de stockage inaccessible")
            var projectDir = rootDir.findFile(safeProjet)
            if (projectDir == null) projectDir = rootDir.createDirectory(safeProjet)
            val fileName = buildUniquePhotoFileName(projet, decor, sequence, importDate) { candidate ->
                projectDir?.findFile(candidate) != null
            }
            finalUri = projectDir?.createFile("image/jpeg", fileName)?.uri
                ?: throw IllegalArgumentException("Impossible de créer le fichier dans le dossier du projet")
            context.contentResolver.openOutputStream(finalUri)?.use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            } ?: throw IllegalArgumentException("Impossible d'écrire l'image importée")
        } else {
            val projectDir = getDefaultPhotoProjectDirectory(context, safeProjet)
            if (!projectDir.exists() && !projectDir.mkdirs()) {
                throw IllegalArgumentException("Impossible de créer le dossier du projet")
            }
            val fileName = buildUniquePhotoFileName(projet, decor, sequence, importDate) { candidate ->
                File(projectDir, candidate).exists()
            }
            val outputFile = File(projectDir, fileName)
            outputFile.outputStream().use {
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
            }
            finalUri = Uri.fromFile(outputFile)
        }
    } finally {
        bitmap.recycle()
        finalBitmap.recycle()
    }

    val savedUri = finalUri
        ?: throw IllegalArgumentException("Impossible de créer la photo importée")

    // Écriture des métadonnées EXIF (application, projet, décor, séquence) — best effort.
    writePhotoExif(context, savedUri, projet, sequence, decor)

    return savedUri.toString() to date
}

fun deletePhotoFile(context: Context, photo: com.props.photo_raccord.PhotoEntity) {
    try {
        val uri = photo.uri.toUri()
        when (uri.scheme) {
            "file" -> {
                val file = File(uri.path ?: return)
                if (file.exists() && !file.delete()) {
                    Log.e("GalleryScreen", "Impossible de supprimer ${file.absolutePath}")
                }
            }
            "content" -> {
                if (DocumentsContract.isDocumentUri(context, uri)) {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } else {
                    context.contentResolver.delete(uri, null, null)
                }
            }
            else -> Log.w("GalleryScreen", "URI non prise en charge pour suppression : $uri")
        }
    } catch (e: Exception) {
        Log.e("GalleryScreen", "Erreur suppression fichier", e)
    }
}
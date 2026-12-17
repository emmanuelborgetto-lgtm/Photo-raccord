/*
 * Photoraccord
 * Copyright (C) 2026 Emmanuel Borgetto
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.props.photo_raccord.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.props.photo_raccord.BarlowCondensed
import com.props.photo_raccord.PlexMono
import com.props.photo_raccord.PhotoEntity
import com.props.photo_raccord.utils.CropQuad
import com.props.photo_raccord.utils.rotateBitmapCW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Mode de recadrage actif dans l'écran de recadrage. */
private enum class CropMode { PERSPECTIVE, RECTANGLE }

/** Quadrilatère normalisé [0..1] dans l'espace de l'image affichée. */
private data class NormQuad(
    val topLeft: Offset,
    val topRight: Offset,
    val bottomRight: Offset,
    val bottomLeft: Offset
) {
    val points: List<Offset> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    val area: Float
        get() {
            var sum = 0f
            val p = points
            for (i in p.indices) {
                val a = p[i]
                val b = p[(i + 1) % p.size]
                sum += a.x * b.y - b.x * a.y
            }
            return abs(sum) / 2f
        }

    val isConvexOrdered: Boolean
        get() {
            val p = points
            var sign = 0
            for (i in 0 until 4) {
                val a = p[i]
                val b = p[(i + 1) % 4]
                val c = p[(i + 2) % 4]
                val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
                if (cross != 0f) {
                    val s = if (cross > 0) 1 else -1
                    if (sign == 0) sign = s else if (s != sign) return false
                }
            }
            return sign != 0
        }

    fun update(index: Int, newPos: Offset): NormQuad = when (index) {
        0 -> copy(topLeft = newPos)
        1 -> copy(topRight = newPos)
        2 -> copy(bottomRight = newPos)
        else -> copy(bottomLeft = newPos)
    }

    /** Rectangle englobant du quadrilatère — utilisé pour la conversion PERSPECTIVE → RECTANGLE. */
    fun toRectQuad(): NormQuad {
        val xs = listOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
        val ys = listOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
        val l = xs.min()
        val t = ys.min()
        val r = xs.max()
        val b = ys.max()
        return NormQuad(
            topLeft = Offset(l, t),
            topRight = Offset(r, t),
            bottomRight = Offset(r, b),
            bottomLeft = Offset(l, b)
        )
    }
}

/** Pivote les 4 coins de 90° dans le sens horaire (cohérent avec rotateBitmapCW). */
private fun rotateQuadCW(q: NormQuad): NormQuad {
    fun m(p: Offset) = Offset(1f - p.y, p.x)
    return NormQuad(
        topLeft = m(q.bottomLeft),
        topRight = m(q.topLeft),
        bottomRight = m(q.topRight),
        bottomLeft = m(q.bottomRight)
    )
}

/**
 * Contrainte du drag en mode RECTANGLE : tirer un coin déplace les deux côtés adjacents,
 * le coin opposé reste fixe (ancre). Un espacement minimum de 5 % est conservé pour
 * éviter un rectangle dégénéré.
 */
private fun updateRectQuad(current: NormQuad, cornerIndex: Int, newPos: Offset): NormQuad {
    val minSize = 0.05f
    val opposite = when (cornerIndex) {
        0 -> current.bottomRight // TL → ancre BR
        1 -> current.bottomLeft  // TR → ancre BL
        2 -> current.topLeft     // BR → ancre TL
        3 -> current.topRight    // BL → ancre TR
        else -> return current
    }

    return when (cornerIndex) {
        0 -> {
            val left = newPos.x.coerceIn(0f, (opposite.x - minSize).coerceAtLeast(0f))
            val top = newPos.y.coerceIn(0f, (opposite.y - minSize).coerceAtLeast(0f))
            NormQuad(
                topLeft = Offset(left, top),
                topRight = Offset(opposite.x, top),
                bottomRight = opposite,
                bottomLeft = Offset(left, opposite.y)
            )
        }
        1 -> {
            val right = newPos.x.coerceIn((opposite.x + minSize).coerceAtMost(1f), 1f)
            val top = newPos.y.coerceIn(0f, (opposite.y - minSize).coerceAtLeast(0f))
            NormQuad(
                topLeft = Offset(opposite.x, top),
                topRight = Offset(right, top),
                bottomRight = Offset(right, opposite.y),
                bottomLeft = opposite
            )
        }
        2 -> {
            val right = newPos.x.coerceIn((opposite.x + minSize).coerceAtMost(1f), 1f)
            val bottom = newPos.y.coerceIn((opposite.y + minSize).coerceAtMost(1f), 1f)
            NormQuad(
                topLeft = opposite,
                topRight = Offset(right, opposite.y),
                bottomRight = Offset(right, bottom),
                bottomLeft = Offset(opposite.x, bottom)
            )
        }
        3 -> {
            val left = newPos.x.coerceIn(0f, (opposite.x - minSize).coerceAtLeast(0f))
            val bottom = newPos.y.coerceIn((opposite.y + minSize).coerceAtMost(1f), 1f)
            NormQuad(
                topLeft = Offset(left, opposite.y),
                topRight = opposite,
                bottomRight = Offset(opposite.x, bottom),
                bottomLeft = Offset(left, bottom)
            )
        }
        else -> current
    }
}

/** Mise à l'échelle « fit » de l'image dans la zone d'affichage. */
private data class FitTransform(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun toScreen(n: Offset) = Offset(left + n.x * width, top + n.y * height)
    fun toNormalized(s: Offset) = Offset(
        ((s.x - left) / width).coerceIn(0f, 1f),
        ((s.y - top) / height).coerceIn(0f, 1f)
    )
}

/**
 * Écran de recadrage : choisit entre recadrage en perspective (4 coins libres) et
 * recadrage simple (rectangle aligné). Le mode courant est indiqué par l'état des
 * deux boutons flottants en haut à droite de la zone image.
 */
@Composable
fun PerspectiveCropDialog(
    photo: PhotoEntity,
    onApply: (CropQuad, rotationSteps: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    var photoBitmap by remember(photo.uri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(photo.uri) { mutableStateOf<String?>(null) }

    LaunchedEffect(photo.uri) {
        withContext(Dispatchers.IO) {
            try {
                val full = context.contentResolver.openInputStream(photo.uri.toUri())?.use {
                    BitmapFactory.decodeStream(it)
                }
                if (full == null) {
                    loadError = "Impossible de charger l'image"
                } else {
                    val photoHeight = (full.height / 1.08f).toInt()
                    photoBitmap = if (photoHeight in 1 until full.height) {
                        Bitmap.createBitmap(full, 0, 0, full.width, photoHeight)
                    } else full
                }
            } catch (e: Exception) {
                loadError = e.message ?: "Erreur de chargement"
            }
        }
    }

    var cropMode by remember { mutableStateOf(CropMode.PERSPECTIVE) }
    var rotationSteps by remember { mutableIntStateOf(0) }

    val rotatedBitmap: Bitmap? = remember(photoBitmap, rotationSteps) {
        photoBitmap?.let { rotateBitmapCW(it, rotationSteps * 90) }
    }

    var quad by remember {
        mutableStateOf(
            NormQuad(
                topLeft = Offset(0.05f, 0.05f),
                topRight = Offset(0.95f, 0.05f),
                bottomRight = Offset(0.95f, 0.95f),
                bottomLeft = Offset(0.05f, 0.95f)
            )
        )
    }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableStateOf<Int?>(null) }

    val fit: FitTransform? = rotatedBitmap?.let { bmp ->
        if (containerSize.width > 0 && containerSize.height > 0) {
            val scale = minOf(
                containerSize.width.toFloat() / bmp.width,
                containerSize.height.toFloat() / bmp.height
            )
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            FitTransform((containerSize.width - dw) / 2f, (containerSize.height - dh) / 2f, dw, dh)
        } else null
    }

    fun currentFit(): FitTransform? {
        val bmp = rotatedBitmap ?: return null
        val cs = containerSize
        if (cs.width == 0 || cs.height == 0) return null
        val scale = minOf(cs.width.toFloat() / bmp.width, cs.height.toFloat() / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        return FitTransform((cs.width - dw) / 2f, (cs.height - dh) / 2f, dw, dh)
    }

    val handleTouchRadiusPx = with(density) { 36.dp.toPx() }
    val handleRadiusPx = with(density) { 12.dp.toPx() }
    val strokePx = with(density) { 2.dp.toPx() }
    val gridStrokePx = with(density) { 1.dp.toPx() }

    /** Change de mode en convertissant le quadrilatère si besoin. */
    fun switchMode(newMode: CropMode) {
        if (newMode == cropMode) return
        if (newMode == CropMode.RECTANGLE) {
            // PERSPECTIVE → RECTANGLE : on prend le rectangle englobant du quadrilatère.
            quad = quad.toRectQuad()
        }
        // RECTANGLE → PERSPECTIVE : la forme courante est déjà un quadrilatère valide.
        cropMode = newMode
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {

            // --- Zone image ---
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(top = 56.dp, bottom = 72.dp)
            ) {
                when {
                    loadError != null -> Text(
                        text = loadError!!,
                        color = Color.White,
                        fontFamily = PlexMono,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    rotatedBitmap == null -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Color.White
                    )

                    else -> Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { containerSize = it }
                            .pointerInput(photoBitmap, rotationSteps) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        val f = currentFit()
                                        if (f != null) {
                                            var best = -1
                                            var bestDist = handleTouchRadiusPx
                                            quad.points.forEachIndexed { i, p ->
                                                val sp = f.toScreen(p)
                                                val d = hypot(sp.x - pos.x, sp.y - pos.y)
                                                if (d < bestDist) {
                                                    bestDist = d
                                                    best = i
                                                }
                                            }
                                            activeHandle = if (best >= 0) best else null
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        val idx = activeHandle
                                        val f = currentFit()
                                        if (idx != null && f != null) {
                                            val current = quad.points[idx]
                                            val newScreen = f.toScreen(current) + dragAmount
                                            val newPos = f.toNormalized(newScreen)
                                            quad = if (cropMode == CropMode.PERSPECTIVE) {
                                                quad.update(idx, newPos)
                                            } else {
                                                updateRectQuad(quad, idx, newPos)
                                            }
                                        }
                                        change.consume()
                                    },
                                    onDragEnd = { activeHandle = null },
                                    onDragCancel = { activeHandle = null }
                                )
                            }
                    ) {
                        val f = fit ?: return@Canvas

                        drawImage(
                            image = rotatedBitmap.asImageBitmap(),
                            dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()),
                            dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt())
                        )

                        val screenPoints = quad.points.map { f.toScreen(it) }

                        val quadPath = Path().apply {
                            moveTo(screenPoints[0].x, screenPoints[0].y)
                            lineTo(screenPoints[1].x, screenPoints[1].y)
                            lineTo(screenPoints[2].x, screenPoints[2].y)
                            lineTo(screenPoints[3].x, screenPoints[3].y)
                            close()
                        }
                        val outside = Path().apply {
                            addRect(Rect(0f, 0f, size.width, size.height))
                        }
// Compose Path.op : (path1, path2, opération), le résultat est écrit dans `this`.
// Ici on écrit dans `outside` le résultat de `outside − quadPath` (le quad reste clair).
                        outside.op(outside, quadPath, PathOperation.Difference)
                        drawPath(outside, Color.Black.copy(alpha = 0.55f))

                        drawPath(quadPath, Color.White, style = Stroke(width = strokePx))

                        fun lerp(a: Offset, b: Offset, t: Float) =
                            Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                        listOf(1f / 3f, 2f / 3f).forEach { t ->
                            drawLine(
                                Color.White.copy(alpha = 0.35f),
                                lerp(screenPoints[0], screenPoints[1], t),
                                lerp(screenPoints[3], screenPoints[2], t),
                                gridStrokePx
                            )
                            drawLine(
                                Color.White.copy(alpha = 0.35f),
                                lerp(screenPoints[0], screenPoints[3], t),
                                lerp(screenPoints[1], screenPoints[2], t),
                                gridStrokePx
                            )
                        }

                        screenPoints.forEachIndexed { i, p ->
                            val active = activeHandle == i
                            val r = if (active) handleRadiusPx * 1.35f else handleRadiusPx
                            drawCircle(
                                color = Color.White.copy(alpha = if (active) 0.35f else 0.2f),
                                radius = r,
                                center = p
                            )
                            drawCircle(
                                color = Color.White,
                                radius = r,
                                center = p,
                                style = Stroke(width = strokePx)
                            )
                        }
                    }
                }

                // --- Boutons flottants de mode, en haut à droite ---
                if (rotatedBitmap != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = { switchMode(CropMode.PERSPECTIVE) },
                            containerColor = if (cropMode == CropMode.PERSPECTIVE)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (cropMode == CropMode.PERSPECTIVE)
                                MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Icon(Icons.Default.CropRotate, "Recadrage libre (perspective)")
                        }
                        SmallFloatingActionButton(
                            onClick = { switchMode(CropMode.RECTANGLE) },
                            containerColor = if (cropMode == CropMode.RECTANGLE)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (cropMode == CropMode.RECTANGLE)
                                MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        ) {
                            Icon(Icons.Default.Crop, "Recadrage rectangulaire")
                        }
                    }
                }
            }

            // --- Barre supérieure : retour + titre + rotation 90° ---
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Annuler", tint = Color.White)
                }
                Text(
                    text = if (cropMode == CropMode.PERSPECTIVE)
                        "RECADRAGE PERSPECTIVE" else "RECADRAGE SIMPLE",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    quad = rotateQuadCW(quad)
                    rotationSteps = (rotationSteps + 1) % 4
                }) {
                    Icon(Icons.Default.Refresh, "Pivoter de 90°", tint = Color.White)
                }
            }

            // --- Barre inférieure : annuler / appliquer ---
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text("ANNULER", fontFamily = PlexMono) }

                Button(
                    onClick = {
                        val bmp = rotatedBitmap ?: return@Button
                        onApply(
                            CropQuad(
                                topLeft = PointF(quad.topLeft.x * bmp.width, quad.topLeft.y * bmp.height),
                                topRight = PointF(quad.topRight.x * bmp.width, quad.topRight.y * bmp.height),
                                bottomRight = PointF(quad.bottomRight.x * bmp.width, quad.bottomRight.y * bmp.height),
                                bottomLeft = PointF(quad.bottomLeft.x * bmp.width, quad.bottomLeft.y * bmp.height)
                            ),
                            rotationSteps
                        )
                    },
                    enabled = rotatedBitmap != null && quad.area >= 0.02f && quad.isConvexOrdered,
                    modifier = Modifier.weight(1f)
                ) { Text("APPLIQUER", fontFamily = PlexMono) }
            }
        }
    }
}
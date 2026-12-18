package com.props.photo_raccord.screens

import android.Manifest
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.props.photo_raccord.AppDatabase
import com.props.photo_raccord.utils.takeAndProcessPhoto
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove

// Rouge fixe (indépendant de la palette) : l'alerte flash doit rester reconnaissable quel que soit le thème.
private val FlashWarningRed = Color(0xFFD32F2F)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun CameraScreen(
    projet: String, sequence: String, decor: String,
    prise: Int?,
    onPriseChange: (Int?) -> Unit,
    onClose: () -> Unit
) {
    val cameraPermissionState = rememberPermissionState(Manifest.permission.CAMERA)
    // Message + identifiant unique : deux messages identiques à la suite ("Sauvegardée dans X")
    // doivent chacun relancer l'affichage. Avec la seule chaîne, l'état ne changeait pas et le
    // second message était ignoré.
    var notification by remember { mutableStateOf<Pair<String, Long>?>(null) }
    LaunchedEffect(notification) { if (notification != null) { kotlinx.coroutines.delay(2000.milliseconds); notification = null } }
    // Nombre de photos en cours de traitement (de l'appui sur le déclencheur jusqu'à leur message
    // final, succès ou erreur). Tant qu'il est > 0, la pastille affiche "Enregistrement…".
    var pendingSaves by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (cameraPermissionState.status.isGranted) {
            CameraPreview(
                projet, sequence, decor, prise, onPriseChange, onClose,
                onShutter = { pendingSaves++ },
                onPhotoSaved = { pendingSaves = (pendingSaves - 1).coerceAtLeast(0); notification = it to System.nanoTime() }
            )
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("L'application a besoin d'accéder à l'appareil photo.")
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = { cameraPermissionState.launchPermissionRequest() }) { Text("Autoriser la caméra") }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onClose) { Text("Annuler") }
            }
        }
        // Message final ou d'erreur en priorité (2 s) ; sinon "Enregistrement…" tant qu'une photo est en cours.
        val pastille = notification?.first ?: if (pendingSaves > 0) "Enregistrement…" else null
        pastille?.let { message ->
            // Placée au-dessus du déclencheur (et non plus en haut) pour ne pas chevaucher l'OSD ni l'alerte flash.
            Surface(modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 120.dp), color = MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.medium) {
                Text(message, color = MaterialTheme.colorScheme.inverseOnSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun CameraPreview(
    projet: String, sequence: String, decor: String,
    prise: Int?,
    onPriseChange: (Int?) -> Unit,
    onClose: () -> Unit,
    onShutter: () -> Unit,
    onPhotoSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    val photoDao = remember { AppDatabase.getDatabase(context).photoDao() }
    val coroutineScope = rememberCoroutineScope()
    // Fournisseur CameraX, gardé pour libérer la caméra en quittant l'écran : sinon elle reste liée à
    // l'activité (donc ouverte, batterie consommée) alors que plus rien ne l'affiche.
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var released by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            released = true
            cameraProvider?.unbindAll()
        }
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(5f) }

    // Opacité du calque noir de l'effet obturateur (0 = invisible).
    val shutterAlpha = remember { Animatable(0f) }

    // Prend la photo, puis joue l'effet obturateur : écran noir instantané qui s'estompe vite,
    // pour confirmer visuellement la prise de vue (en plus de la notification).
    fun onShutterClick() {
        onShutter()
        takeAndProcessPhoto(context, imageCapture, photoDao, projet, sequence, decor, prise, onPhotoSaved)
        coroutineScope.launch {
            shutterAlpha.snapTo(1f)
            shutterAlpha.animateTo(0f, tween(durationMillis = 200))
        }
    }

    DisposableEffect(Unit) {
        val orientationEventListener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) {
                    return
                }
                imageCapture.targetRotation = when (orientation) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        orientationEventListener.enable()
        onDispose { orientationEventListener.disable() }
    }

    Box(modifier = Modifier.fillMaxSize()
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { camera?.let { cam -> val current = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f; cam.cameraControl.setZoomRatio(if (current > 1.2f) 1f else 2.5f.coerceAtMost(maxZoom)) } }) }
        .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> camera?.let { cam -> val currentZoom = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f; cam.cameraControl.setZoomRatio((currentZoom * zoom).coerceIn(minZoom, maxZoom)) } } }) {
        AndroidView(factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                // L'écran a pu être quitté avant la fin de l'initialisation : ne pas lier la caméra pour rien.
                if (released) return@addListener
                val provider = providerFuture.get()
                cameraProvider = provider
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                try {
                    provider.unbindAll()
                    val boundCamera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                    camera = boundCamera
                    boundCamera.cameraInfo.zoomState.observe(lifecycleOwner) { state -> minZoom = state.minZoomRatio; maxZoom = state.maxZoomRatio }
                } catch (exc: Exception) { android.util.Log.e("CameraX", "Échec", exc) }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }, modifier = Modifier.fillMaxSize())

        // Calque noir de l'effet obturateur. L'opacité n'est lue qu'au moment du dessin :
        // l'animation ne déclenche aucune recomposition. Placé sous les contrôles, qui restent visibles.
        Box(Modifier.fillMaxSize().drawBehind {
            val alpha = shutterAlpha.value
            if (alpha > 0f) drawRect(Color.Black.copy(alpha = alpha))
        })

        // Infos en surimpression en haut de l'écran (non incrustées dans la photo enregistrée).
        Column(
            modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(start = 16.dp, top = 8.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // OSD : séquence et décor de la prise en cours, sur une seule ligne (tronquée avec "…" si trop longue)
            Surface(shape = MaterialTheme.shapes.small, color = Color.Black.copy(alpha = 0.55f)) {
                Text(
                    "Séq. $sequence  •  Décor : $decor",
                    color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            // Contrôle de la prise : boutons + et − pour incrémenter/décrémenter manuellement.
// − depuis 1 efface la prise (retour à null), + depuis null la met à 1.
            Surface(
                shape = MaterialTheme.shapes.small,
                color = Color.Black.copy(alpha = 0.55f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    IconButton(
                        onClick = {
                            onPriseChange(if (prise == null || prise <= 1) null else prise - 1)
                        },
                        modifier = Modifier.size(40.dp),
                        enabled = prise != null
                    ) {
                        Icon(
                            Icons.Default.Remove,
                            contentDescription = "Décrémenter la prise",
                            tint = if (prise != null) Color.White else Color.White.copy(alpha = 0.35f)
                        )
                    }
                    Text(
                        text = "Prise : ${prise?.toString() ?: "—"}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                    IconButton(
                        onClick = { onPriseChange((prise ?: 0) + 1) },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Incrémenter la prise",
                            tint = Color.White
                        )
                    }
                }
            }
            // Alerte rouge dès que le flash peut se déclencher (ON, ou AUTO qui peut aussi partir)
            if (flashMode != ImageCapture.FLASH_MODE_OFF) {
                Surface(shape = MaterialTheme.shapes.small, color = FlashWarningRed) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = Color.White)
                        Text(if (flashMode == ImageCapture.FLASH_MODE_ON) "FLASH ACTIVÉ" else "FLASH AUTO", color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(32.dp).safeDrawingPadding()) {
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) { Text("Retour", color = Color.White) }
            Box(modifier = Modifier.size(72.dp).align(Alignment.Center).background(Color.White, CircleShape).border(4.dp, Color.LightGray, CircleShape)
                .clickable(onClick = { onShutterClick() })) {}
            IconButton(onClick = {
                flashMode = when (flashMode) { ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_ON; ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_AUTO; else -> ImageCapture.FLASH_MODE_OFF }
                imageCapture.flashMode = flashMode
            }, modifier = Modifier.align(Alignment.CenterEnd)) {
                Icon(when (flashMode) { ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn; ImageCapture.FLASH_MODE_AUTO -> Icons.Default.FlashAuto; else -> Icons.Default.FlashOff }, "Flash", tint = Color.White)
            }
        }
    }
}
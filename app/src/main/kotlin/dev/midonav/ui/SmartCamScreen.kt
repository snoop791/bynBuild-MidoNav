package dev.midonav.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import dev.midonav.core.locale.AppLanguage
import java.io.File

/**
 * SmartCam: live camera preview with still-photo capture. Photos are saved
 * into the app's pictures folder on the device (no cloud, no account).
 */
@Composable
fun SmartCamScreen(vm: AppViewModel, onBack: () -> Unit) {
    val lang by vm.preferences.uiLanguage.collectAsState(initial = AppLanguage.EN)
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var captureTick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        status = if (granted) "" else "Camera permission denied"
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SubPageTopBar(l(lang, "SmartCam", "SmartCam"), onBack)
        Text(
            l(lang, "Fahrkamera: Vorschau läuft, Foto-Button speichert ein Bild auf dem Gerät.", "Dashcam: live preview, the photo button saves a picture on the device."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(14.dp))

        if (hasPermission) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.3f).clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                CameraPreview(
                    modifier = Modifier.fillMaxSize(),
                    captureTick = captureTick,
                    onSaved = { name -> status = name },
                    onError = { msg -> status = msg },
                )
            }
            Spacer(Modifier.size(16.dp))
            Button(
                onClick = { captureTick++ },
                shape = CircleShape,
                modifier = Modifier.size(76.dp),
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.size(8.dp))
            Text(l(lang, "Foto aufnehmen", "Take photo"), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                l(lang, "Kamera-Zugriff wird benötigt, um die Vorschau zu starten.", "Camera access is needed to start the preview."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(12.dp))
            Button(
                onClick = { permissionLauncher.launch(android.Manifest.permission.CAMERA) },
                shape = RoundedCornerShape(20.dp),
            ) {
                Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(l(lang, "Kamera erlauben", "Allow camera"))
            }
        }

        if (status.isNotBlank()) {
            Spacer(Modifier.size(12.dp))
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.size(24.dp))
    }
}

private class CamHolder(
    val thread: HandlerThread,
    val reader: ImageReader,
) {
    var device: CameraDevice? = null
    var session: CameraCaptureSession? = null

    fun close() {
        runCatching { session?.close() }
        runCatching { device?.close() }
        runCatching { reader.close() }
        runCatching { thread.quitSafely() }
        session = null
        device = null
    }
}

@Composable
private fun CameraPreview(
    modifier: Modifier = Modifier,
    captureTick: Int,
    onSaved: (String) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val holder = remember { mutableStateOf<CamHolder?>(null) }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        runCatching { openCamera(ctx, tv, holder, onSaved, onError) }
                            .onFailure { onError(it.message ?: "Camera could not be opened") }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        holder.value?.close()
                        holder.value = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier,
    )

    LaunchedEffect(captureTick) {
        if (captureTick > 0) takePhoto(context, holder.value, onSaved, onError)
    }

    DisposableEffect(Unit) {
        onDispose {
            holder.value?.close()
            holder.value = null
        }
    }
}

private fun openCamera(
    context: Context,
    textureView: TextureView,
    holder: androidx.compose.runtime.MutableState<CamHolder?>,
    onSaved: (String) -> Unit,
    onError: (String) -> Unit,
) {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val cameraId = manager.cameraIdList.firstOrNull { id ->
        manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
            CameraCharacteristics.LENS_FACING_BACK
    } ?: manager.cameraIdList.firstOrNull() ?: throw IllegalStateException("No camera found")

    val characteristics = manager.getCameraCharacteristics(cameraId)
    val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        ?: throw IllegalStateException("No stream configuration")
    val previewSizes = map.getOutputSizes(SurfaceTexture::class.java).orEmpty()
    val previewSize: Size = previewSizes
        .filter { it.width <= 1920 && it.height <= 1440 }
        .maxByOrNull { it.width * it.height }
        ?: Size(1280, 960)

    val thread = HandlerThread("midonav-smartcam").apply { start() }
    val handler = Handler(thread.looper)
    val reader = ImageReader.newInstance(1920, 1440, ImageFormat.JPEG, 1)
    reader.setOnImageAvailableListener({ r ->
        val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
        try {
            val buffer = image.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            dir.mkdirs()
            val file = File(dir, "smartcam-${System.currentTimeMillis()}.jpg")
            file.writeBytes(bytes)
            onSaved("Gespeichert: ${file.name}")
        } catch (e: Exception) {
            onError(e.message ?: "Save failed")
        } finally {
            image.close()
        }
    }, handler)

    val camHolder = CamHolder(thread, reader)
    holder.value = camHolder

    manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
        override fun onOpened(device: CameraDevice) {
            camHolder.device = device
            val texture = textureView.surfaceTexture ?: return
            texture.setDefaultBufferSize(previewSize.width, previewSize.height)
            val previewSurface = Surface(texture)
            val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(previewSurface, reader.surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        camHolder.session = session
                        runCatching {
                            session.setRepeatingRequest(requestBuilder.build(), null, handler)
                        }.onFailure { onError(it.message ?: "Preview failed") }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        onError("Camera session failed")
                    }
                },
                handler,
            )
        }

        override fun onDisconnected(device: CameraDevice) {
            device.close()
            camHolder.device = null
        }

        override fun onError(device: CameraDevice, error: Int) {
            device.close()
            camHolder.device = null
            onError("Camera error $error")
        }
    }, handler)
}

private fun takePhoto(
    context: Context,
    holder: CamHolder?,
    onSaved: (String) -> Unit,
    onError: (String) -> Unit,
) {
    val device = holder?.device
    val session = holder?.session
    val reader = holder?.reader
    if (device == null || session == null || reader == null) {
        onError("Kamera startet noch …")
        return
    }
    runCatching {
        val handler = Handler(holder.thread.looper)
        val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(reader.surface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            set(CaptureRequest.JPEG_ORIENTATION, 0)
        }
        session.capture(builder.build(), null, handler)
    }.onFailure { onError(it.message ?: "Capture failed") }
}

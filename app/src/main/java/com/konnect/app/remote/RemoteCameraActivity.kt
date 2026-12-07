package com.konnect.app.remote

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.util.Size
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.konnect.app.KonnectApp
import com.konnect.app.core.Packet
import com.konnect.app.core.RemoteFeature
import com.konnect.app.core.b64
import com.konnect.app.ui.theme.KonnectTheme
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * Shown on the device whose camera is being shared. It is always visible (with a Stop button)
 * while the other device watches, and Android shows its camera-in-use indicator too.
 */
class RemoteCameraActivity : ComponentActivity() {
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var front = false
    private var lastFrameAt = 0L
    private var capture: ImageCapture? = null
    private lateinit var previewView: PreviewView
    private val app get() = KonnectApp.instance

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) bind() else {
            app.connection.sendPacket(Packet.RemoteState(RemoteFeature.CAMERA, false, "Camera permission was denied on ${app.prefs.deviceName.value}"))
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        front = intent.getBooleanExtra(EXTRA_FRONT, false)
        val peer = intent.getStringExtra(EXTRA_PEER) ?: "your other device"
        CameraBridge.active = true
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }

        setContent { KonnectTheme { CameraScreen(peer) } }

        lifecycleScope.launch {
            CameraBridge.commands.collect { c ->
                when (c) {
                    CameraBridge.Command.Stop -> finish()
                    CameraBridge.Command.TakePhoto -> takePhoto()
                    is CameraBridge.Command.Switch -> if (c.front != front) {
                        front = c.front
                        bind()
                    }
                }
            }
        }

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) bind()
        else permission.launch(Manifest.permission.CAMERA)
    }

    @Composable
    private fun CameraScreen(peer: String) {
        Box(Modifier.fillMaxSize()) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Videocam, null, Modifier.size(20.dp))
                    Text("  Sharing camera with $peer", style = MaterialTheme.typography.titleSmall)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { finish() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.size(width = 200.dp, height = 56.dp),
                ) { Text("Stop sharing") }
            }
        }
    }

    private fun bind() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            val chosen = if (provider.hasCamera(selector)) selector else {
                // Chromebooks often only have a front (user-facing) camera.
                if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA
                else CameraSelector.DEFAULT_BACK_CAMERA
            }
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(analysisExecutor) { image -> onFrame(image) }
            val cap = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
            capture = cap
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(this, chosen, preview, analysis, cap)
                app.connection.sendPacket(Packet.RemoteState(RemoteFeature.CAMERA, true))
            }.onFailure {
                app.connection.sendPacket(Packet.RemoteState(RemoteFeature.CAMERA, false, "Couldn't open the camera: ${it.message}"))
                finish()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun onFrame(image: ImageProxy) {
        image.use {
            val now = System.currentTimeMillis()
            if (now - lastFrameAt < 90) return // ~10 fps max
            val bmp = it.toBitmap().rotated(it.imageInfo.rotationDegrees, maxSide = 960)
            val jpeg = ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 60, out); out.toByteArray() }
            if (app.connection.sendLossy(Packet.CameraFrame(jpeg.b64()))) lastFrameAt = now
        }
    }

    private fun takePhoto() {
        val cap = capture ?: return
        cap.takePicture(analysisExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bmp = image.use { it.toBitmap().rotated(it.imageInfo.rotationDegrees, maxSide = 2560) }
                val jpeg = ByteArrayOutputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, out); out.toByteArray() }
                app.connection.sendPacket(Packet.CameraPhoto(jpeg.b64(), System.currentTimeMillis()))
            }

            override fun onError(e: ImageCaptureException) {
                app.connection.sendPacket(Packet.RemoteState(RemoteFeature.CAMERA, true, "Photo failed: ${e.message}"))
            }
        })
    }

    override fun onDestroy() {
        CameraBridge.active = false
        app.connection.sendPacket(Packet.RemoteState(RemoteFeature.CAMERA, false, "Camera closed on ${app.prefs.deviceName.value}"))
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_FRONT = "front"
        const val EXTRA_PEER = "peer"
    }
}

private fun Bitmap.rotated(degrees: Int, maxSide: Int): Bitmap {
    val scale = (maxSide.toFloat() / maxOf(width, height)).coerceAtMost(1f)
    if (degrees == 0 && scale == 1f) return this
    val m = Matrix().apply {
        postScale(scale, scale)
        postRotate(degrees.toFloat())
    }
    return Bitmap.createBitmap(this, 0, 0, width, height, m, true)
}

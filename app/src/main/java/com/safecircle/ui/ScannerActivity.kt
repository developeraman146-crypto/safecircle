package com.safecircle.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.safecircle.R
import java.util.concurrent.atomic.AtomicBoolean

/**
 * QR scanner built directly on Camera2 + ZXing.
 *
 * Why not the usual library: every mainstream scanner module either pulls in Google Play
 * Services (a network-capable dependency we refuse to ship) or a proprietary binary. This
 * is ~180 lines, uses the same public camera APIs, and the whole decode path is auditable.
 *
 * The camera is open only while this activity is in the foreground. Frames are decoded
 * locally and never stored. The paste field below the preview is a full alternative path.
 */
class ScannerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESULT = "result"
            }

    private lateinit var texture: TextureView
    private lateinit var etPaste: EditText

    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private val busy = AtomicBoolean(false)
    private val found = AtomicBoolean(false)
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.TRY_HARDER to Unit))
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else {
            Toast.makeText(this, R.string.qr_permission_needed, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)
        texture = findViewById(R.id.texture)
        etPaste = findViewById(R.id.etPaste)

        findViewById<Button>(R.id.btnPasteUse).setOnClickListener {
            val raw = etPaste.text?.toString()?.trim().orEmpty()
            if (raw.isBlank()) return@setOnClickListener
            deliver(raw)
        }

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        backgroundThread = HandlerThread("sc-qr").also { it.start() }
        backgroundHandler = Handler(backgroundThread!!.looper)

        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = openCamera()
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
    }

    private fun openCamera() {
        val cm = getSystemService(CAMERA_SERVICE) as CameraManager
        val cameraId = cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return
        val chars = cm.getCameraCharacteristics(cameraId)
        val map: StreamConfigurationMap? = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val previewSize: Size = map?.getOutputSizes(SurfaceTexture::class.java)?.minByOrNull { it.width * it.height }
            ?: Size(640, 480)
        val analysisSize: Size = map?.getOutputSizes(ImageFormat.YUV_420_888)?.filter { it.width <= 1280 }
            ?.minByOrNull { it.width * it.height } ?: Size(640, 480)

        texture.surfaceTexture?.setDefaultBufferSize(previewSize.width, previewSize.height)
        imageReader = ImageReader.newInstance(analysisSize.width, analysisSize.height, ImageFormat.YUV_420_888, 2)
        imageReader?.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (!busy.compareAndSet(false, true)) return@setOnImageAvailableListener
                if (found.get()) return@setOnImageAvailableListener
                decodeImage(image)?.let { value -> runOnUiThread { deliver(value) } }
            } finally {
                image.close()
                busy.set(false)
            }
        }, backgroundHandler)

        runCatching {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
            cm.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    cameraDevice = device
                    createSession()
                }
                override fun onDisconnected(device: CameraDevice) { device.close() }
                override fun onError(device: CameraDevice, error: Int) { device.close() }
            }, backgroundHandler)
        }
    }

    private fun createSession() {
        val device = cameraDevice ?: return
        val surfaceTexture = texture.surfaceTexture ?: return
        val previewSurface = Surface(surfaceTexture)
        val analysisSurface = imageReader?.surface ?: return
        runCatching {
            device.createCaptureSession(listOf(previewSurface, analysisSurface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(previewSurface)
                        addTarget(analysisSurface)
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }.build()
                    runCatching { s.setRepeatingRequest(req, null, backgroundHandler) }
                }
                override fun onConfigureFailed(s: CameraCaptureSession) = Unit
            }, backgroundHandler)
        }
    }

    /** Converts a YUV_420_888 frame to luminance and asks ZXing to decode it. */
    private fun decodeImage(image: android.media.Image): String? {
        val y = image.planes[0]
        val w = image.width
        val h = image.height
        val buffer = y.buffer
        val data = ByteArray(buffer.remaining())
        buffer.get(data)
        return runCatching {
            val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
            val result = reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
            result.text
        }.getOrNull()
    }

    private fun deliver(value: String) {
        if (!found.compareAndSet(false, true)) return
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, value))
        finish()
    }

    override fun onPause() {
        closeCamera()
        super.onPause()
    }

    private fun closeCamera() {
        runCatching { session?.close() }
        session = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
    }

    override fun onDestroy() {
        closeCamera()
        backgroundThread?.quitSafely()
        backgroundThread = null
        super.onDestroy()
    }
}

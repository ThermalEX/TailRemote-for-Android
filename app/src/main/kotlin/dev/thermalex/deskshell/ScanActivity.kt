package dev.thermalex.deskshell

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.TextView

/** 扫码页。画面只在手机上识别，不保存也不上传。固定竖屏，所以预览不用处理旋转。 */
class ScanActivity : Activity(), TextureView.SurfaceTextureListener {
    private lateinit var preview: TextureView
    private lateinit var hint: TextView
    private lateinit var settings: View

    private var worker: HandlerThread? = null
    private var camera: CameraDevice? = null
    private var reader: ImageReader? = null
    private var opening = false
    private var asked = false
    private var bufferSize = Size(1920, 1080)
    private val decoder = QrDecoder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        asked = savedInstanceState?.getBoolean("asked") ?: false
        setContentView(R.layout.scan)
        padForSystemBars(findViewById(R.id.controls))
        preview = findViewById(R.id.preview)
        hint = findViewById(R.id.hint)
        settings = findViewById(R.id.settings)
        findViewById<View>(R.id.close).setOnClickListener { finish() }
        settings.setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        preview.surfaceTextureListener = this
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("asked", asked)
    }

    override fun onResume() {
        super.onResume()
        if (granted()) start()
        else if (!asked) {
            asked = true
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        } else {
            hint.text = "没有相机权限，不能扫码。可以在系统设置里打开，或返回用链接连接"
            settings.visibility = View.VISIBLE
        }
    }

    override fun onPause() {
        stop()
        super.onPause()
    }

    private fun granted() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = start()
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = fitPreview()
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stop()
        return true
    }

    @SuppressLint("MissingPermission")
    private fun start() {
        if (!preview.isAvailable || !granted() || opening || camera != null) return
        settings.visibility = View.GONE
        hint.setText(R.string.scan_hint)
        val manager = getSystemService(CameraManager::class.java)
        try {
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
            } ?: return unavailable()
            val sizes = manager.getCameraCharacteristics(id)[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
                ?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
            // 识别和预览用同一个尺寸：不超过 1080p 的 16:9 里最大的
            bufferSize = sizes.filter { it.width <= 1920 && it.width * 9 == it.height * 16 }.maxByOrNull { it.width }
                ?: sizes.filter { it.width <= 1920 }.maxByOrNull { it.width * it.height } ?: return unavailable()
            fitPreview()

            val thread = HandlerThread("scan").apply { start() }
            worker = thread
            val handler = Handler(thread.looper)
            reader = ImageReader.newInstance(bufferSize.width, bufferSize.height, ImageFormat.YUV_420_888, 2).apply {
                setOnImageAvailableListener({ scan(it) }, handler)
            }
            opening = true
            manager.openCamera(id, mainExecutor, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    opening = false
                    if (worker !== thread) return device.close()
                    camera = device
                    startPreview(device)
                }

                override fun onDisconnected(device: CameraDevice) {
                    opening = false
                    device.close()
                    if (camera === device) unavailable()
                }

                override fun onError(device: CameraDevice, code: Int) {
                    opening = false
                    device.close()
                    if (worker === thread) unavailable()
                }
            })
        } catch (_: CameraAccessException) {
            unavailable()
        }
    }

    private fun startPreview(device: CameraDevice) {
        val texture = preview.surfaceTexture ?: return
        val frames = reader?.surface ?: return
        texture.setDefaultBufferSize(bufferSize.width, bufferSize.height)
        val screen = Surface(texture)
        val callback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (camera !== device) return
                try {
                    val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(screen)
                        addTarget(frames)
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }
                    session.setRepeatingRequest(request.build(), null, null)
                } catch (_: CameraAccessException) {
                    unavailable()
                } catch (_: IllegalStateException) {
                    // 页面正在关闭，会话已经失效
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) = unavailable()
        }
        try {
            device.createCaptureSession(
                SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(screen), OutputConfiguration(frames)), mainExecutor, callback),
            )
        } catch (_: CameraAccessException) {
            unavailable()
        }
    }

    private fun scan(source: ImageReader) {
        val image = try {
            source.acquireLatestImage()
        } catch (_: IllegalStateException) {
            null
        } ?: return
        val text = image.use {
            val plane = it.planes[0]
            // 最后一行可能没有补齐到 rowStride，所以按完整大小分配
            val luma = ByteArray(plane.rowStride * it.height)
            plane.buffer.get(luma, 0, minOf(plane.buffer.remaining(), luma.size))
            decoder.decode(luma, plane.rowStride, it.width, it.height)
        } ?: return
        runOnUiThread { found(text) }
    }

    private fun found(text: String) {
        if (isFinishing || camera == null) return
        when (val result = PcAddress.read(text)) {
            is PcAddress.Bad -> hint.text = result.reason
            is PcAddress.Ok -> {
                setResult(RESULT_OK, Intent().putExtra(EXTRA_TEXT, result.origin))
                stop()
                finish()
            }
        }
    }

    private fun unavailable() {
        stop()
        hint.text = "相机打不开，可能正被别的 app 使用。可以返回用链接连接"
    }

    private fun stop() {
        camera?.close()
        camera = null
        reader?.close()
        reader = null
        worker?.quitSafely()
        worker = null
    }

    /** 传感器画面是横的，竖屏显示时宽高互换；放大到铺满，多出的部分裁掉。 */
    private fun fitPreview() {
        val w = preview.width.toFloat()
        val h = preview.height.toFloat()
        if (w == 0f || h == 0f) return
        val scale = maxOf(w / bufferSize.height, h / bufferSize.width)
        preview.setTransform(Matrix().apply {
            setScale(bufferSize.height * scale / w, bufferSize.width * scale / h, w / 2, h / 2)
        })
    }

    companion object {
        const val EXTRA_TEXT = "text"
    }
}

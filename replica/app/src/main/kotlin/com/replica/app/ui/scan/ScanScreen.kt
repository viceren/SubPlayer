package com.replica.app.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.YuvImage
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.common.HybridBinarizer
import com.replica.app.ui.components.NeoIconButton
import com.replica.app.ui.theme.neoColors
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 扫码添加连接：CameraX 预览 + ZXing 解析二维码。
 * 识别到连接二维码后回调 [onScanned] 预填连接向导。
 */
@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onScanned: (ScannedConnection) -> Unit,
) {
    val palette = neoColors()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    var lastScanned by remember { mutableStateOf<String?>(null) }
    // 真机回归发现：没有运行时权限请求时 CAMERA 未授予、预览黑屏。进入页面即申请；
    // 拒绝后给出说明与重新申请按钮（权限被永久拒绝时只能去系统设置授予）。
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasCameraPermission = granted }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { executor.shutdown() } }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NeoIconButton(icon = Icons.Rounded.ArrowBack, description = "返回", onClick = onBack, tint = Color.White)
            Text("扫码添加", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        Box(modifier = Modifier.fillMaxSize().weight(1f)) {
            if (hasCameraPermission) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                val provider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also { it.setSurfaceProvider(this@apply.surfaceProvider) }
                                val analyzer = ImageAnalysis.Builder()
                                    .setTargetResolution(Size(1280, 720))
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                analyzer.setAnalyzer(executor) { proxy ->
                                    val text = decodeQr(proxy)
                                    if (text != null && text != lastScanned) {
                                        lastScanned = text
                                        ConnectionQrParser.parse(text)?.let { conn ->
                                            android.os.Handler(android.os.Looper.getMainLooper()).post { onScanned(conn) }
                                        }
                                    }
                                    proxy.close()
                                }
                                runCatching {
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analyzer)
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                        }
                    },
                )
                Box(
                    modifier = Modifier.align(Alignment.Center).background(Color(0x88000000)).padding(20.dp),
                ) {
                    Text("将二维码对准取景框", color = Color.White, fontSize = 14.sp)
                }
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("需要相机权限才能扫码", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("扫码需要访问相机；仅用于识别连接二维码，不会上传图像。", color = Color(0xFFB8C2D6), fontSize = 12.sp)
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF2B5ACF))
                            .clickable { permissionLauncher.launch(Manifest.permission.CAMERA) }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text("授予相机权限", color = Color.White, fontSize = 14.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** 从 ImageProxy 解析 QR；失败返回 null。 */
private fun decodeQr(proxy: ImageProxy): String? {
    if (proxy.format != ImageFormat.YUV_420_888) return null
    try {
        val yBuffer = proxy.planes[0].buffer
        val uBuffer = proxy.planes[1].buffer
        val vBuffer = proxy.planes[2].buffer
        val ySize = yBuffer.remaining()
        val uvSize = uBuffer.remaining()
        val nv21 = ByteArray(ySize + uvSize)
        yBuffer.get(nv21, 0, ySize)
        // NV21: V 与 U 交错
        var pos = ySize
        for (i in 0 until uvSize step 2) {
            nv21[pos++] = vBuffer.get()
            nv21[pos++] = uBuffer.get()
        }
        val image = YuvImage(nv21, ImageFormat.NV21, proxy.width, proxy.height, null)
        val out = ByteArrayOutputStream()
        image.compressToJpeg(android.graphics.Rect(0, 0, proxy.width, proxy.height), 100, out)
        val bytes = out.toByteArray()
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val intArray = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(intArray, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val source = com.google.zxing.common.HybridBinarizer(
            com.google.zxing.RGBLuminanceSource(bitmap.width, bitmap.height, intArray),
        )
        return MultiFormatReader().decode(BinaryBitmap(source)).text
    } catch (e: Exception) {
        return null
    }
}

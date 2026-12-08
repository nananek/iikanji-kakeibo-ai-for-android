package work.chromoly.kakeibo.ai.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import work.chromoly.kakeibo.ai.ui.ShutterController
import work.chromoly.kakeibo.ai.ui.components.KakeiboButton
import work.chromoly.kakeibo.ai.ui.components.KakeiboIconButton
import work.chromoly.kakeibo.ai.ui.components.PressDefaults
import work.chromoly.kakeibo.ai.ui.components.pressable
import work.chromoly.kakeibo.ai.media.ImagePreparer
import work.chromoly.kakeibo.ai.media.ReceiptAlbum
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> ListenableFuture<T>.await(context: Context): T =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                try {
                    continuation.resume(get())
                } catch (t: Throwable) {
                    continuation.resumeWithException(t)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

/**
 * 撮影画面。撮った写真は (1) 未送信キュー、(2) 端末の写真アルバム
 * (DCIM/レシート) の両方に残す。アルバムは Google フォトで「レシート」として見える。
 */
@Composable
fun CaptureScreen(
    onCaptured: (bytes: ByteArray) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashOn by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // プレビューの矩形 (上下のバーの間)。撮影画像のトリム比率に使う。
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(hasPermission, lensFacing) {
        if (!hasPermission) return@LaunchedEffect
        try {
            val cameraProvider = ProcessCameraProvider.getInstance(context).await(context)
            provider = cameraProvider
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.Builder().requireLensFacing(lensFacing).build(),
                preview,
                capture,
            )
            imageCapture = capture
        } catch (t: Throwable) {
            error = "カメラを起動できませんでした: ${t.message}"
        }
    }


    fun takePhoto(): Boolean {
        val capture = imageCapture ?: return false
        working = true
        error = null
        val file = File.createTempFile("receipt-", ".jpg", context.cacheDir)
        capture.flashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_AUTO
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    scope.launch {
                        try {
                            val prepared = ImagePreparer.fromFile(
                                file.path,
                                cropAspect = viewport
                                    .takeIf { it.width > 0 && it.height > 0 }
                                    ?.let { it.width.toFloat() / it.height.toFloat() },
                            )
                            // 端末の「レシート」アルバムにも保存する
                            ReceiptAlbum.save(context, prepared.bytes)
                            onCaptured(prepared.bytes)
                        } catch (t: Throwable) {
                            error = "画像を保存できませんでした: ${t.message}"
                        } finally {
                            file.delete()
                            working = false
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    error = "撮影に失敗しました: ${exception.message}"
                    working = false
                }
            },
        )
        return true
    }

    val shutter = rememberUpdatedState { takePhoto() }
    DisposableEffect(Unit) {
        ShutterController.handler = { shutter.value() }
        onDispose {
            ShutterController.handler = null
            runCatching { provider?.unbindAll() }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            working = true
            error = null
            try {
                val prepared = ImagePreparer.fromUri(context, uri)
                onCaptured(prepared.bytes)
            } catch (t: Throwable) {
                error = "画像を読み込めませんでした: ${t.message}"
            } finally {
                working = false
            }
        }
    }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KakeiboIconButton(onClick = onClose, contentColor = Color.White, scaleDown = PressDefaults.SCALE_STRONG) {
                    Icon(Icons.Filled.Close, contentDescription = "閉じる", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                KakeiboIconButton(
                    onClick = { flashOn = !flashOn },
                    contentColor = Color.White,
                    scaleDown = PressDefaults.SCALE_STRONG,
                ) {
                    Icon(
                        if (flashOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = "フラッシュ",
                        tint = Color.White,
                    )
                }
                KakeiboIconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                    contentColor = Color.White,
                    scaleDown = PressDefaults.SCALE_STRONG,
                ) {
                    Icon(Icons.Filled.Cameraswitch, contentDescription = "カメラ切替", tint = Color.White)
                }
            }

            // プレビューは上下のバーの「間」に置く。バーを重ねると、写真には
            // 見えていなかった範囲が入って「思ってたのと違う構図」になる。
            // 撮影画像もこの矩形の比率で中央トリムする (ImagePreparer.fromFile)。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { viewport = it },
                contentAlignment = Alignment.Center,
            ) {
                if (hasPermission) {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                } else {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("カメラへのアクセスが必要です", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "領収書を写してシャッターを押してください。",
                            color = Color(0xFFCED4DA),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(16.dp))
                        KakeiboButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("カメラを許可")
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp, bottom = 32.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    KakeiboIconButton(
                        onClick = {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0x33FFFFFF)),
                        contentColor = Color.White,
                        scaleDown = PressDefaults.SCALE_STRONG,
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = "アルバムから選ぶ", tint = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(4.dp, Color.White, CircleShape)
                            .pressable(
                                enabled = !working,
                                scaleDown = PressDefaults.SCALE_STRONG,
                                indication = ripple(color = Color.White),
                            ) { takePhoto() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(if (working) Color(0xFF6C757D) else Color.White)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(52.dp))
                }
            }
        }

        if (working) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x66000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Text("保存しています…", color = Color.White)
                }
            }
        }

        error?.let {
            Text(
                it,
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCCDC3545))
                    .padding(12.dp),
            )
        }
    }
}

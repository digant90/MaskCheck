package com.maskcheck.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.maskcheck.app.CameraPermission
import com.maskcheck.app.MaskCheckUiState
import com.maskcheck.app.MaskCheckViewModel
import com.maskcheck.app.detection.FaceMaskResult
import com.maskcheck.app.detection.MaskGeometry

/** Front camera preview is mirrored, like a selfie. */
private const val MIRROR_PREVIEW = true

@Composable
fun MaskCheckScreen(viewModel: MaskCheckViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val activity = context as? android.app.Activity
        val canAskAgain = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } ?: false
        viewModel.onPermissionResult(granted, blocked = !granted && !canAskAgain)
    }

    // Ask once on first launch, and re-check whenever we come back (e.g. from Settings).
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                when {
                    granted -> viewModel.onPermissionResult(true, blocked = false)
                    viewModel.state.value.permission == CameraPermission.UNKNOWN ->
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (state.permission == CameraPermission.GRANTED && state.failureMessage == null) {
            CameraPreview(
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = if (MIRROR_PREVIEW) -1f else 1f },
            )
            FaceOverlay(
                results = state.results,
                imageWidth = state.imageWidth,
                imageHeight = state.imageHeight,
                modifier = Modifier.fillMaxSize(),
            )
        }

        StatusBanner(
            state = state,
            onOpenSettings = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    )
                )
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        )
    }
}

@Composable
private fun CameraPreview(viewModel: MaskCheckViewModel, modifier: Modifier = Modifier) {
    val lifecycleOwner = LocalLifecycleOwner.current

    AndroidView(
        modifier = modifier,
        factory = { context ->
            PreviewView(context).apply {
                // TextureView mode lets Compose mirror the preview with graphicsLayer.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )

                val providerFuture = ProcessCameraProvider.getInstance(context)
                providerFuture.addListener(
                    {
                        try {
                            val provider = providerFuture.get()
                            val aspect = ResolutionSelector.Builder()
                                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                                .build()

                            val preview = Preview.Builder()
                                .setResolutionSelector(aspect)
                                .build()
                                .also { it.surfaceProvider = surfaceProvider }

                            val analysis = ImageAnalysis.Builder()
                                .setResolutionSelector(aspect)
                                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { it.setAnalyzer(viewModel.executor, viewModel.imageAnalysisAnalyzer) }

                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_FRONT_CAMERA,
                                preview,
                                analysis,
                            )
                            viewModel.onCameraBound()
                        } catch (e: IllegalArgumentException) {
                            viewModel.onCameraFailed("This device has no front camera.")
                        } catch (e: Exception) {
                            viewModel.onCameraFailed("The front camera could not be opened.")
                        }
                    },
                    ContextCompat.getMainExecutor(context),
                )
            }
        },
    )
}

@Composable
private fun FaceOverlay(
    results: List<FaceMaskResult>,
    imageWidth: Int,
    imageHeight: Int,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (result in results) {
                val rect = MaskGeometry.previewRect(
                    box = result.box,
                    imageWidth = imageWidth,
                    imageHeight = imageHeight,
                    viewWidth = size.width,
                    viewHeight = size.height,
                    mirrorX = MIRROR_PREVIEW,
                )
                drawRoundRect(
                    color = result.decision.color,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width(), rect.height()),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
        }

    }
}

@Composable
private fun StatusBanner(
    state: MaskCheckUiState,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(
                Color(0x66000000),
                RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = statusText(state),
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (state.permission == CameraPermission.BLOCKED) {
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) {
                Text("Open Settings")
            }
        }
    }
}

private fun statusText(state: MaskCheckUiState): String {
    state.failureMessage?.let { return it }
    when (state.permission) {
        CameraPermission.DENIED, CameraPermission.BLOCKED ->
            return "Camera access is off. Enable it in Settings to detect masks."
        CameraPermission.UNKNOWN ->
            return "Camera permission is needed to detect masks."
        CameraPermission.GRANTED -> Unit
    }
    if (!state.cameraRunning) return "Starting camera…"
    if (state.results.isEmpty()) return "No face detected"

    val summary = when {
        state.results.any { it.decision == com.maskcheck.app.detection.MaskDecision.NO_MASK } ->
            "Not wearing a mask"
        state.results.all { it.decision == com.maskcheck.app.detection.MaskDecision.MASK } ->
            "Wearing a mask"
        else -> "Unsure"
    }
    return if (state.results.size > 1) "${state.results.size} faces · $summary" else summary
}

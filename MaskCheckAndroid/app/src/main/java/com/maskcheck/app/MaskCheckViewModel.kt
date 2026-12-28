package com.maskcheck.app

import android.app.Application
import androidx.camera.core.ImageAnalysis
import androidx.lifecycle.AndroidViewModel
import com.maskcheck.app.camera.MaskAnalyzer
import com.maskcheck.app.detection.FaceMaskResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

enum class CameraPermission { UNKNOWN, GRANTED, DENIED, BLOCKED }

data class MaskCheckUiState(
    val permission: CameraPermission = CameraPermission.UNKNOWN,
    val cameraRunning: Boolean = false,
    val results: List<FaceMaskResult> = emptyList(),
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val failureMessage: String? = null,
)

class MaskCheckViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(MaskCheckUiState())
    val state: StateFlow<MaskCheckUiState> = _state.asStateFlow()

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private val analyzer = MaskAnalyzer(
        context = application,
        onResults = { results, width, height ->
            _state.update { it.copy(results = results, imageWidth = width, imageHeight = height) }
        },
        onFailure = { message ->
            _state.update { it.copy(failureMessage = message, cameraRunning = false) }
        },
    )

    /** Handed to CameraX; runs on [analysisExecutor]. */
    val imageAnalysisAnalyzer = ImageAnalysis.Analyzer { imageProxy -> analyzer.analyze(imageProxy) }
    val executor: ExecutorService get() = analysisExecutor

    fun onPermissionResult(granted: Boolean, blocked: Boolean) {
        _state.update {
            it.copy(
                permission = when {
                    granted -> CameraPermission.GRANTED
                    blocked -> CameraPermission.BLOCKED
                    else -> CameraPermission.DENIED
                },
                cameraRunning = if (granted) it.cameraRunning else false,
            )
        }
    }

    fun onCameraBound() {
        _state.update { it.copy(cameraRunning = true, failureMessage = null) }
    }

    fun onCameraFailed(message: String) {
        _state.update { it.copy(failureMessage = message, cameraRunning = false) }
    }

    override fun onCleared() {
        analysisExecutor.shutdown()
        analyzer.close()
    }
}

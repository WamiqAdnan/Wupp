package com.wa.beastclient.ui.camera

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.MediaActionSound
import android.os.Build
import android.view.KeyEvent
import android.view.OrientationEventListener
import android.view.Surface
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.MirrorMode
import androidx.camera.core.ZoomState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recording
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.camera.view.video.AudioConfig
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.ui.motion.WuppMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import com.wa.beastclient.ui.theme.WuppFixedColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize

private val OrbBackground = Color(0xD914181D)
private val OrbBorder = Color.White.copy(alpha = 0.14f)
private val RecordRed = Color(0xFFF2364D)
private val AccentGreen = WuppFixedColors.Accent

/** How long the shutter must be held before a photo turns into a video. */
private const val HOLD_TO_RECORD_MS = 320L

/** CameraX keeps files under this; WhatsApp won't take anything near it as a video anyway. */
private const val MAX_VIDEO_BYTES = 2L * 1024L * 1024L * 1024L - 1L

/** If the preview hasn't started after this long, offer Try again / phone camera. */
private const val START_TIMEOUT_MS = 7000L

private const val HINT_PREFS = "wupp_hints"
private const val PREF_MIC_ASKED = "camera_mic_asked"
private const val PREF_RECENT_DECLINES = "camera_recent_access_declines"

private enum class CameraProblem { NO_CAMERA, IN_USE, DISABLED, START_FAILED }

/**
 * Full-screen camera inside Wupp: tap for a photo, hold for a video (slide up to zoom), flip,
 * flash, pinch zoom, tap to focus, quick zoom buttons and a strip of recent photos.
 *
 * Nothing here talks to WhatsApp. The finished file goes to [onCaptured] and from there into the
 * usual preview and send flow.
 */
@Composable
internal fun InAppCameraDialog(
    startInVideo: Boolean,
    allowVideo: Boolean,
    maxPickItems: Int,
    onCaptured: (List<CapturedMedia>) -> Unit,
    onUseSystemCamera: (video: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val outerContext = LocalContext.current
    val activity = remember(outerContext) { outerContext.findActivity() }

    // Keep the screen orientation while the camera is open. Turning the phone rotates the icons
    // and the saved photo instead, and a recording never gets cut by the activity restarting.
    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        onDispose {
            if (activity != null && previous != null) activity.requestedOrientation = previous
        }
    }

    // Back arrives through onDismissRequest (dialogs have their own back dispatcher). The camera
    // decides what back means: stop a recording, clear a selection, or close.
    val backAction = remember { mutableStateOf<(() -> Unit)?>(null) }
    Dialog(
        onDismissRequest = { backAction.value?.invoke() ?: onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        InAppCameraContent(
            startInVideo = startInVideo,
            allowVideo = allowVideo,
            maxPickItems = maxPickItems.coerceAtLeast(1),
            onCaptured = onCaptured,
            onUseSystemCamera = onUseSystemCamera,
            onDismiss = onDismiss,
            onBackActionChanged = { backAction.value = it }
        )
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun InAppCameraContent(
    startInVideo: Boolean,
    allowVideo: Boolean,
    maxPickItems: Int,
    onCaptured: (List<CapturedMedia>) -> Unit,
    onUseSystemCamera: (video: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onBackActionChanged: ((() -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val dialogWindow = remember(view) { (view.parent as? DialogWindowProvider)?.window }
    val latestOnCaptured by rememberUpdatedState(onCaptured)
    val hintPrefs = remember(context) { context.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE) }

    // ---- State ----------------------------------------------------------------------------
    var lensFront by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(if (startInVideo && allowVideo) CameraCaptureMode.VIDEO else CameraCaptureMode.PHOTO) }
    var flash by rememberSaveable { mutableStateOf(CameraFlashSetting.OFF) }
    var initialized by remember { mutableStateOf(false) }
    var streaming by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<CameraProblem?>(null) }
    var bindAttempt by remember { mutableIntStateOf(0) }
    var hasFront by remember { mutableStateOf(false) }
    var hasBack by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isCapturingPhoto by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recordingNanos by remember { mutableLongStateOf(0L) }
    var recordingFromHold by remember { mutableStateOf(false) }
    var recordingMuted by remember { mutableStateOf(false) }
    var shutterPressed by remember { mutableStateOf(false) }
    var deviceRotation by remember { mutableIntStateOf(0) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var focusKey by remember { mutableIntStateOf(0) }
    var freezeFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    var delivered by remember { mutableStateOf(false) }
    val discardRecording = remember { AtomicBoolean(false) }
    val disposed = remember { AtomicBoolean(false) }
    val shutterBlink = remember { Animatable(0f) }
    val focusRequester = remember { FocusRequester() }
    val selectedRecent = remember { mutableStateListOf<RecentMediaItem>() }
    val screenFlashAvailable = dialogWindow != null
    // For composition only. Functions below read `recording` directly: gesture handlers keep the
    // first versions of those functions, and a captured val would never update.
    val isRecording = recording != null
    val shutterSound = remember { MediaActionSound() }

    val controller = remember(context) {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(
                if (allowVideo) CameraController.IMAGE_CAPTURE or CameraController.VIDEO_CAPTURE
                else CameraController.IMAGE_CAPTURE
            )
            cameraSelector = if (lensFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
            // Big enough for HD sending, small enough to save quickly on 50+ MP sensors.
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(
                    ResolutionStrategy(
                        android.util.Size(4032, 3024),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                    )
                )
                .build()
            if (allowVideo) {
                videoCaptureQualitySelector = QualitySelector.from(
                    Quality.FHD,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD)
                )
                // Selfie videos look like the preview, the same as selfie photos.
                videoCaptureMirrorMode = MirrorMode.MIRROR_MODE_ON_FRONT_ONLY
            }
            // Pinch, tap to focus and double tap are handled in Compose so they can share the screen.
            isPinchToZoomEnabled = false
            isTapToFocusEnabled = false
        }
    }
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            setBackgroundColor(android.graphics.Color.BLACK)
        }
    }

    fun toast(resId: Int) {
        Toast.makeText(context, appString(resId), Toast.LENGTH_SHORT).show()
    }

    fun deliver(media: List<CapturedMedia>) {
        if (delivered || disposed.get() || media.isEmpty()) return
        delivered = true
        latestOnCaptured(media)
    }

    // ---- Window: full screen, black, no status bar, screen stays on -----------------------
    DisposableEffect(dialogWindow) {
        val window = dialogWindow
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(android.graphics.Color.BLACK.toDrawable())
            window.setDimAmount(0f)
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.statusBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                isAppearanceLightNavigationBars = false
                isAppearanceLightStatusBars = false
            }
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // ---- Bind the camera to the screen's lifecycle ----------------------------------------
    DisposableEffect(lifecycleOwner, controller) {
        previewView.controller = controller
        dialogWindow?.let { runCatching { previewView.setScreenFlashWindow(it) } }
        onDispose {
            disposed.set(true)
            recording?.let { rec ->
                discardRecording.set(true)
                runCatching { rec.stop() }
            }
            runCatching { controller.enableTorch(false) }
            runCatching { controller.unbind() }
            runCatching { previewView.setScreenFlashWindow(null) }
            previewView.controller = null
            runCatching { shutterSound.release() }
        }
    }

    LaunchedEffect(controller, bindAttempt) {
        problem = null
        val ready = suspendCancellableCoroutine { cont ->
            val future = controller.initializationFuture
            future.addListener({
                if (cont.isActive) cont.resume(runCatching { future.get() }.isSuccess)
            }, mainExecutor)
        }
        if (!ready) {
            problem = CameraProblem.NO_CAMERA
            return@LaunchedEffect
        }
        hasBack = runCatching { controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)
        hasFront = runCatching { controller.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false)
        if (!hasBack && !hasFront) {
            problem = CameraProblem.NO_CAMERA
            return@LaunchedEffect
        }
        if (lensFront && !hasFront) lensFront = false
        if (!lensFront && !hasBack) lensFront = true
        runCatching { controller.cameraSelector = if (lensFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA }
        val bound = runCatching {
            if (bindAttempt > 0) controller.unbind()
            controller.bindToLifecycle(lifecycleOwner)
        }.isSuccess
        if (!bound) problem = CameraProblem.START_FAILED
        initialized = bound
        // Day-old camera files have long been copied or sent.
        CameraCaptureFiles.deleteStaleCaptures(context)
    }

    // Switching lenses: drop the screen flash first, it only exists for the front camera.
    LaunchedEffect(lensFront, initialized) {
        if (!initialized) return@LaunchedEffect
        runCatching { controller.imageCaptureFlashMode = CameraUiLogic.FLASH_MODE_OFF }
        val wanted = if (lensFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (controller.cameraSelector != wanted) {
            runCatching { controller.cameraSelector = wanted }.onFailure { problem = CameraProblem.START_FAILED }
        }
    }

    val streamState by previewView.previewStreamState.observeAsStateIn(lifecycleOwner)
    LaunchedEffect(streamState) {
        streaming = streamState == PreviewView.StreamState.STREAMING
        if (streaming) {
            problem = null
            hasFlashUnit = runCatching { controller.cameraInfo?.hasFlashUnit() == true }.getOrDefault(false)
            delay(120)
            freezeFrame = null
        }
    }
    // A frozen frame covers the switch between cameras. Don't leave it up if the switch stalls.
    LaunchedEffect(freezeFrame) {
        if (freezeFrame != null) {
            delay(1500)
            freezeFrame = null
        }
    }
    // Startup watchdog: a black screen with no message is the worst outcome.
    LaunchedEffect(initialized, streaming, bindAttempt) {
        if (!initialized || streaming) return@LaunchedEffect
        delay(START_TIMEOUT_MS)
        if (!streaming && problem == null) problem = CameraProblem.START_FAILED
    }

    // Camera errors from the system (in use by a call or another app, disabled by policy...).
    DisposableEffect(streaming, lensFront, initialized) {
        val info = runCatching { controller.cameraInfo }.getOrNull()
        val observer = Observer<CameraState> { state ->
            val error = state.error ?: return@Observer
            problem = when (error.code) {
                CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE -> CameraProblem.IN_USE
                CameraState.ERROR_CAMERA_DISABLED -> CameraProblem.DISABLED
                CameraState.ERROR_OTHER_RECOVERABLE_ERROR -> problem // CameraX retries by itself
                else -> CameraProblem.START_FAILED
            }
        }
        info?.cameraState?.observe(lifecycleOwner, observer)
        onDispose { info?.cameraState?.removeObserver(observer) }
    }

    val zoomState by controller.zoomState.observeAsStateIn(lifecycleOwner)
    val latestZoom by rememberUpdatedState(zoomState)

    // ---- Flash and torch ------------------------------------------------------------------
    LaunchedEffect(flash, lensFront, hasFlashUnit, streaming) {
        if (!streaming) return@LaunchedEffect
        val wanted = CameraUiLogic.imageCaptureFlashMode(flash, lensFront, hasFlashUnit, screenFlashAvailable)
        runCatching { controller.imageCaptureFlashMode = wanted }.onFailure {
            runCatching { controller.imageCaptureFlashMode = CameraUiLogic.FLASH_MODE_OFF }
        }
    }
    val torchOn = CameraUiLogic.torchWanted(flash, lensFront, hasFlashUnit, mode, isRecording)
    LaunchedEffect(torchOn, streaming) {
        if (streaming) runCatching { controller.enableTorch(torchOn) }
    }

    // ---- Turning the phone rotates the icons ----------------------------------------------
    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                val snapped = CameraUiLogic.snapDeviceRotation(orientation, deviceRotation)
                if (snapped != deviceRotation) deviceRotation = snapped
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }
    val displayDegrees = when (view.display?.rotation ?: Surface.ROTATION_0) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }
    val relativeRotation = ((deviceRotation - displayDegrees) % 360 + 360) % 360
    val lastIconRotation = remember { floatArrayOf(0f) }
    val iconRotationTarget = remember(relativeRotation) {
        CameraUiLogic.iconRotationTarget(relativeRotation, lastIconRotation[0]).also { lastIconRotation[0] = it }
    }
    val iconRotation by animateFloatAsState(iconRotationTarget, WuppMotion.move(WuppMotion.LONG_MS), label = "iconRotation")

    // ---- Recent photos strip --------------------------------------------------------------
    var hasMediaAccess by remember { mutableStateOf(RecentMediaStore.hasReadAccess(context, allowVideo)) }
    var recentDeclines by remember { mutableIntStateOf(hintPrefs.getInt(PREF_RECENT_DECLINES, 0)) }
    val recentPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasMediaAccess = RecentMediaStore.hasReadAccess(context, allowVideo)
        if (!hasMediaAccess) {
            recentDeclines += 1
            hintPrefs.edit { putInt(PREF_RECENT_DECLINES, recentDeclines) }
        }
    }
    val recentItems by produceState(initialValue = emptyList<RecentMediaItem>(), hasMediaAccess) {
        value = if (hasMediaAccess) RecentMediaStore.loadRecent(context, allowVideo) else emptyList()
    }

    val galleryPicker = if (maxPickItems > 1) {
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxPickItems)) { uris ->
            deliver(uris.map { uri -> CapturedMedia(uri, context.contentResolver.getType(uri) ?: "image/jpeg") })
        }
    } else {
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) deliver(listOf(CapturedMedia(uri, context.contentResolver.getType(uri) ?: "image/jpeg")))
        }
    }
    fun openGallery() {
        AppLockManager.suspendNextBackgroundLock()
        val type = if (allowVideo) ActivityResultContracts.PickVisualMedia.ImageAndVideo else ActivityResultContracts.PickVisualMedia.ImageOnly
        runCatching { galleryPicker.launch(PickVisualMediaRequest(type)) }
    }

    // ---- Microphone ----------------------------------------------------------------------
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast(R.string.camera_recording_muted)
    }
    fun micGranted() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    // ---- Actions -------------------------------------------------------------------------
    fun takePhoto() {
        if (isCapturingPhoto || recording != null || !streaming) return
        isCapturingPhoto = true
        val file = CameraCaptureFiles.newPhotoFile(context)
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        if (CameraInfo.mustPlayShutterSound()) runCatching { shutterSound.play(MediaActionSound.SHUTTER_CLICK) }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            shutterBlink.snapTo(0.75f)
            shutterBlink.animateTo(0f, WuppMotion.fade(WuppMotion.LONG_MS))
        }
        val started = runCatching {
            controller.takePicture(options, mainExecutor, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturingPhoto = false
                    if (disposed.get() || file.length() <= 0L) {
                        file.delete()
                        return
                    }
                    deliver(listOf(CapturedMedia(CameraCaptureFiles.uriFor(context, file), "image/jpeg")))
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturingPhoto = false
                    file.delete()
                    if (!disposed.get()) toast(R.string.camera_photo_failed)
                }
            })
        }.isSuccess
        if (!started) {
            isCapturingPhoto = false
            file.delete()
            toast(R.string.camera_photo_failed)
        }
    }

    fun onRecordEvent(event: VideoRecordEvent, file: java.io.File) {
        when (event) {
            is VideoRecordEvent.Status -> recordingNanos = event.recordingStats.recordedDurationNanos
            is VideoRecordEvent.Finalize -> {
                recording = null
                recordingFromHold = false
                if (CameraInfo.mustPlayShutterSound()) runCatching { shutterSound.play(MediaActionSound.STOP_VIDEO_RECORDING) }
                val duration = event.recordingStats.recordedDurationNanos
                val usable = CameraUiLogic.isUsableRecording(event.error, file.length())
                when {
                    disposed.get() || discardRecording.get() -> file.delete()
                    event.error == CameraUiLogic.FINALIZE_ERROR_NO_VALID_DATA ||
                        (usable && duration < CameraUiLogic.MIN_RECORDING_NANOS) -> {
                        file.delete()
                        toast(R.string.camera_video_too_short)
                    }
                    !usable -> {
                        file.delete()
                        toast(R.string.camera_video_failed)
                    }
                    else -> deliver(listOf(CapturedMedia(CameraCaptureFiles.uriFor(context, file), "video/mp4")))
                }
                recordingNanos = 0L
            }
            else -> Unit
        }
    }

    fun startRecording(fromHold: Boolean): Boolean {
        if (!allowVideo || recording != null || isCapturingPhoto || !streaming) return false
        val hasMic = micGranted()
        if (!hasMic && !hintPrefs.getBoolean(PREF_MIC_ASKED, false)) {
            // Ask once. Recording silently without warning would be a nasty surprise.
            hintPrefs.edit { putBoolean(PREF_MIC_ASKED, true) }
            toast(R.string.camera_mic_needed)
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return false
        }
        val file = CameraCaptureFiles.newVideoFile(context)
        val output = FileOutputOptions.Builder(file).setFileSizeLimit(MAX_VIDEO_BYTES).build()
        val audio = if (hasMic) AudioConfig.create(true) else AudioConfig.AUDIO_DISABLED
        discardRecording.set(false)
        recordingNanos = 0L
        val rec = runCatching {
            controller.startRecording(output, audio, mainExecutor) { event -> onRecordEvent(event, file) }
        }.getOrElse {
            file.delete()
            toast(R.string.camera_video_failed)
            return false
        }
        if (CameraInfo.mustPlayShutterSound()) runCatching { shutterSound.play(MediaActionSound.START_VIDEO_RECORDING) }
        recordingMuted = !hasMic
        recordingFromHold = fromHold
        recording = rec
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    fun stopRecording(discard: Boolean = false) {
        val rec = recording ?: return
        if (discard) discardRecording.set(true)
        runCatching { rec.stop() }
    }

    fun flipCamera() {
        if (recording != null || isCapturingPhoto || !hasFront || !hasBack) return
        freezeFrame = runCatching { previewView.bitmap?.asImageBitmap() }.getOrNull()
        focusPoint = null
        lensFront = !lensFront
    }

    fun focusAt(offset: Offset) {
        if (!streaming) return
        val point = runCatching { previewView.meteringPointFactory.createPoint(offset.x, offset.y) }.getOrNull() ?: return
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        runCatching { controller.cameraControl?.startFocusAndMetering(action) }
        focusPoint = offset
        focusKey++
    }

    fun shutterTap() {
        when {
            mode == CameraCaptureMode.VIDEO && recording != null -> stopRecording()
            mode == CameraCaptureMode.VIDEO -> startRecording(fromHold = false)
            else -> takePhoto()
        }
    }

    fun handleBack() {
        when {
            // Back while recording throws the clip away but keeps the camera open.
            recording != null -> stopRecording(discard = true)
            selectedRecent.isNotEmpty() -> selectedRecent.clear()
            else -> onDismiss()
        }
    }

    val latestHandleBack by rememberUpdatedState<() -> Unit>(::handleBack)
    DisposableEffect(Unit) {
        onBackActionChanged { latestHandleBack() }
        onDispose { onBackActionChanged(null) }
    }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // ---- Layout --------------------------------------------------------------------------
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                val code = event.nativeKeyEvent.keyCode
                if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return@onPreviewKeyEvent false
                // Volume keys work as a shutter, like most camera apps.
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) shutterTap()
                true
            }
    ) {
        val zoomTravelPx = with(density) { (maxHeight * 0.45f).toPx() }

        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        // Gestures over the preview: tap to focus, double tap to flip, pinch to zoom.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset -> focusAt(offset) },
                        onDoubleTap = { flipCamera() }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        val z = latestZoom ?: return@detectTransformGestures
                        if (zoomChange != 1f) {
                            val target = (z.zoomRatio * zoomChange).coerceIn(z.minZoomRatio, z.maxZoomRatio)
                            runCatching { controller.setZoomRatio(target) }
                        }
                    }
                }
        )

        // Frozen last frame while switching cameras, blurred where the system supports it.
        val frame = freezeFrame
        val freezeAlpha by animateFloatAsState(if (frame != null) 1f else 0f, WuppMotion.fade(WuppMotion.MEDIUM_MS), label = "freeze")
        if (frame != null || freezeAlpha > 0f) {
            frame?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(freezeAlpha)
                        .blur(24.dp)
                )
            }
        }

        FocusRing(point = focusPoint, key = focusKey)

        // White blink when a photo is taken.
        if (shutterBlink.value > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = shutterBlink.value))
            )
        }

        // Top bar: close, recording timer, flash.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Status bar is hidden, but keep clear of a notch or camera hole.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CameraOrbButton(
                icon = Icons.Rounded.Close,
                description = appString(if (isRecording) R.string.camera_discard_recording else R.string.camera_close),
                rotation = iconRotation,
                onClick = ::handleBack
            )
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(visible = isRecording, enter = fadeIn(), exit = fadeOut()) {
                RecordingTimer(nanos = recordingNanos, muted = recordingMuted)
            }
            Spacer(Modifier.weight(1f))
            val showFlash = streaming && CameraUiLogic.flashAvailable(lensFront, hasFlashUnit, screenFlashAvailable, mode)
            if (showFlash) {
                val shown = CameraUiLogic.effectiveFlash(flash, lensFront, mode)
                CameraOrbButton(
                    icon = when (shown) {
                        CameraFlashSetting.OFF -> Icons.Rounded.FlashOff
                        CameraFlashSetting.AUTO -> Icons.Rounded.FlashAuto
                        CameraFlashSetting.ON -> Icons.Rounded.FlashOn
                    },
                    description = appString(
                        when (shown) {
                            CameraFlashSetting.OFF -> R.string.camera_flash_off
                            CameraFlashSetting.AUTO -> R.string.camera_flash_auto
                            CameraFlashSetting.ON -> R.string.camera_flash_on
                        }
                    ),
                    rotation = iconRotation,
                    tint = if (shown == CameraFlashSetting.OFF) Color.White else Color(0xFFFFD54F),
                    onClick = { flash = CameraUiLogic.nextFlash(flash, lensFront, mode) }
                )
            } else {
                Spacer(Modifier.size(46.dp))
            }
        }

        // Bottom controls.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.8f))
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val z = zoomState
            val presets = remember(z?.minZoomRatio, z?.maxZoomRatio) {
                if (z == null) emptyList() else CameraUiLogic.zoomPresets(z.minZoomRatio, z.maxZoomRatio)
            }
            if (streaming && presets.isNotEmpty()) {
                ZoomPresetRow(
                    presets = presets,
                    current = z?.zoomRatio ?: 1f,
                    rotation = iconRotation,
                    onSelect = { ratio -> runCatching { controller.setZoomRatio(ratio) } }
                )
                Spacer(Modifier.height(10.dp))
            }

            val showStrip = !isRecording && (recentItems.isNotEmpty() || (!hasMediaAccess && recentDeclines < 2))
            AnimatedVisibility(visible = showStrip, enter = fadeIn(), exit = fadeOut()) {
                RecentStrip(
                    items = recentItems,
                    showAllowTile = !hasMediaAccess && recentDeclines < 2,
                    selected = selectedRecent,
                    multiSelect = maxPickItems > 1,
                    maxItems = maxPickItems,
                    rotation = iconRotation,
                    onAllow = { runCatching { recentPermission.launch(RecentMediaStore.readPermissions(allowVideo)) } },
                    onPick = { item -> deliver(listOf(CapturedMedia(item.uri, item.mimeType))) }
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (!isRecording) {
                        CameraOrbButton(
                            icon = Icons.Rounded.PhotoLibrary,
                            description = appString(R.string.camera_open_gallery),
                            rotation = iconRotation,
                            size = 52.dp,
                            onClick = ::openGallery
                        )
                    }
                }
                if (selectedRecent.isNotEmpty()) {
                    SendSelectedButton(
                        count = selectedRecent.size,
                        onClick = { deliver(selectedRecent.map { CapturedMedia(it.uri, it.mimeType) }) }
                    )
                } else {
                    ShutterButton(
                        mode = mode,
                        isRecording = isRecording,
                        pressed = shutterPressed,
                        enabled = streaming && !isCapturingPhoto,
                        allowVideo = allowVideo,
                        onTap = ::shutterTap,
                        onRecordVideo = { startRecording(fromHold = false) },
                        // Keyed on nothing on purpose: a restart mid-gesture would lose the finger-up
                        // and leave a hold-to-record clip running. State is read live instead.
                        modifier = Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                if (!streaming || isCapturingPhoto) {
                                    waitForUpOrCancellation()
                                    return@awaitEachGesture
                                }
                                var startedHere = false
                                try {
                                    shutterPressed = true
                                    if (mode == CameraCaptureMode.VIDEO || !allowVideo || recording != null) {
                                        val up = waitForUpOrCancellation()
                                        if (up != null) shutterTap()
                                        return@awaitEachGesture
                                    }
                                    var released = false
                                    val up = withTimeoutOrNull(HOLD_TO_RECORD_MS) {
                                        waitForUpOrCancellation().also { released = true }
                                    }
                                    if (released) {
                                        if (up != null) takePhoto()
                                        return@awaitEachGesture
                                    }
                                    // Still holding: record until the finger lifts. Sliding up zooms.
                                    startedHere = startRecording(fromHold = true)
                                    val startLinear = latestZoom?.linearZoom ?: 0f
                                    val slopPx = 12.dp.toPx()
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        if (startedHere) {
                                            val dragUp = down.position.y - change.position.y
                                            if (dragUp > slopPx || dragUp < -slopPx) {
                                                val linear = CameraUiLogic.linearZoomFromDrag(
                                                    startLinear,
                                                    dragUp - if (dragUp > 0) slopPx else -slopPx,
                                                    zoomTravelPx
                                                )
                                                runCatching { controller.setLinearZoom(linear) }
                                            }
                                        }
                                        change.consume()
                                    }
                                } finally {
                                    shutterPressed = false
                                    if (startedHere) stopRecording()
                                }
                            }
                        }
                    )
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (!isRecording && hasFront && hasBack) {
                        CameraOrbButton(
                            icon = Icons.Rounded.FlipCameraAndroid,
                            description = appString(R.string.camera_switch),
                            rotation = iconRotation,
                            size = 52.dp,
                            onClick = ::flipCamera
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            val hint = when {
                isRecording && recordingFromHold -> appString(R.string.camera_hint_slide_to_zoom)
                isRecording -> null
                selectedRecent.isNotEmpty() -> null
                mode == CameraCaptureMode.VIDEO -> appString(R.string.camera_hint_tap_to_record)
                allowVideo -> appString(R.string.camera_hint_hold_for_video)
                else -> null
            }
            Text(
                text = hint.orEmpty(),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = WuppTextSize.BodySmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .heightIn(min = 36.dp)
            )

            if (allowVideo && !isRecording) {
                ModeSwitch(
                    mode = mode,
                    onSelect = { mode = it }
                )
            } else {
                Spacer(Modifier.height(40.dp))
            }
        }

        // Errors: say what happened and offer a way out.
        val currentProblem = problem
        if (currentProblem != null && !isRecording) {
            CameraProblemCard(
                problem = currentProblem,
                onRetry = {
                    problem = null
                    initialized = false
                    bindAttempt++
                },
                onUsePhoneCamera = { onUseSystemCamera(mode == CameraCaptureMode.VIDEO) },
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

// ---- Pieces ---------------------------------------------------------------------------------

@Composable
private fun CameraOrbButton(
    icon: ImageVector,
    description: String,
    rotation: Float,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 46.dp,
    tint: Color = Color.White
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(OrbBackground)
            .border(1.dp, OrbBorder, CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(size * 0.5f)
                .rotate(rotation)
        )
    }
}

@Composable
private fun ShutterButton(
    mode: CameraCaptureMode,
    isRecording: Boolean,
    pressed: Boolean,
    enabled: Boolean,
    allowVideo: Boolean,
    onTap: () -> Unit,
    onRecordVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val outer by animateDpAsState(if (isRecording) 96.dp else 78.dp, WuppMotion.move(WuppMotion.MEDIUM_MS), label = "shutterOuter")
    val innerScale by animateFloatAsState(
        when {
            isRecording -> 0.42f
            pressed -> 0.86f
            else -> 1f
        },
        WuppMotion.move(WuppMotion.MEDIUM_SHORT_MS),
        label = "shutterInner"
    )
    val innerColor = when {
        isRecording -> RecordRed
        mode == CameraCaptureMode.VIDEO -> RecordRed
        else -> Color.White
    }
    val description = appString(
        when {
            isRecording -> R.string.camera_stop_recording
            mode == CameraCaptureMode.VIDEO -> R.string.camera_record_video
            else -> R.string.camera_take_photo
        }
    )
    val recordLabel = appString(R.string.camera_record_video)
    Box(
        modifier = modifier
            .size(outer)
            .alpha(if (enabled || isRecording) 1f else 0.5f)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick(label = description) { onTap(); true }
                if (allowVideo && mode == CameraCaptureMode.PHOTO && !isRecording) {
                    customActions = listOf(CustomAccessibilityAction(recordLabel) { onRecordVideo(); true })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .border(4.dp, if (isRecording) RecordRed.copy(alpha = 0.6f) else Color.White, CircleShape)
        )
        Box(
            Modifier
                .size(62.dp)
                .scale(innerScale)
                .clip(if (isRecording) RoundedCornerShape(WuppRadius.Medium) else CircleShape)
                .background(innerColor)
        )
    }
}

@Composable
private fun SendSelectedButton(count: Int, onClick: () -> Unit) {
    val label = androidx.compose.ui.res.pluralStringResource(R.plurals.camera_selected_count, count, count)
    val sendLabel = appString(R.string.camera_send_selected)
    Box(
        modifier = Modifier
            .size(78.dp)
            .clip(CircleShape)
            .background(AccentGreen)
            .clickable(role = Role.Button, onClickLabel = sendLabel, onClick = onClick)
            .semantics { contentDescription = "$sendLabel, $label" },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Text(count.toString(), color = Color.Black, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RecordingTimer(nanos: Long, muted: Boolean) {
    val label = appString(R.string.camera_recording)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(OrbBackground)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(RecordRed)
        )
        Text(
            text = CameraUiLogic.formatRecordingDuration(nanos),
            color = Color.White,
            fontSize = WuppTextSize.BodyLarge,
            fontWeight = FontWeight.SemiBold
        )
        if (muted) {
            Icon(Icons.Rounded.MicOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ModeSwitch(mode: CameraCaptureMode, onSelect: (CameraCaptureMode) -> Unit) {
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(50))
            .background(OrbBackground)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(
            CameraCaptureMode.VIDEO to appString(R.string.camera_mode_video),
            CameraCaptureMode.PHOTO to appString(R.string.camera_mode_photo)
        ).forEach { (value, label) ->
            val active = value == mode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) Color.White.copy(alpha = 0.92f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .semantics { selected = active }
                    .widthIn(min = 72.dp)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (active) Color.Black else Color.White,
                    fontSize = WuppTextSize.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ZoomPresetRow(presets: List<Float>, current: Float, rotation: Float, onSelect: (Float) -> Unit) {
    val active = CameraUiLogic.activePresetIndex(presets, current)
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEachIndexed { index, preset ->
            val isActive = index == active
            // The active button shows the live ratio, so pinching from 1x reads 1.4x and so on.
            val showActiveLive = active == -1 && index == presets.indexOfLast { it <= current }.coerceAtLeast(0)
            val label = when {
                isActive -> CameraUiLogic.formatZoom(current)
                showActiveLive -> CameraUiLogic.formatZoom(current)
                else -> CameraUiLogic.formatZoom(preset)
            }
            val highlighted = isActive || showActiveLive
            val description = appString(R.string.camera_zoom, CameraUiLogic.formatZoom(preset))
            Box(
                modifier = Modifier
                    .size(if (highlighted) 40.dp else 34.dp)
                    .clip(CircleShape)
                    .background(if (highlighted) OrbBackground else Color.Transparent)
                    .clickable(role = Role.Button) { onSelect(preset) }
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (highlighted) Color(0xFFFFD54F) else Color.White,
                    fontSize = if (highlighted) WuppTextSize.Label else WuppTextSize.Caption,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.rotate(rotation)
                )
            }
        }
    }
}

@Composable
private fun RecentStrip(
    items: List<RecentMediaItem>,
    showAllowTile: Boolean,
    selected: MutableList<RecentMediaItem>,
    multiSelect: Boolean,
    maxItems: Int,
    rotation: Float,
    onAllow: () -> Unit,
    onPick: (RecentMediaItem) -> Unit
) {
    val tileSize = 64.dp
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (showAllowTile) {
            item(key = "allow") {
                val label = appString(R.string.camera_recent_allow)
                Column(
                    modifier = Modifier
                        .size(width = 132.dp, height = tileSize)
                        .clip(RoundedCornerShape(WuppRadius.Medium))
                        .background(OrbBackground)
                        .border(1.dp, OrbBorder, RoundedCornerShape(WuppRadius.Medium))
                        .clickable(role = Role.Button, onClick = onAllow)
                        .padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = WuppTextSize.Caption,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 13.sp
                    )
                }
            }
        }
        items(items, key = { it.id }) { item ->
            val index = selected.indexOfFirst { it.id == item.id }
            RecentThumb(
                item = item,
                sizeDp = tileSize,
                selectedIndex = index,
                rotation = rotation,
                onClick = {
                    if (selected.isNotEmpty()) {
                        if (index >= 0) selected.removeAt(index) else if (selected.size < maxItems) selected.add(item)
                    } else {
                        onPick(item)
                    }
                },
                onLongClick = if (multiSelect) {
                    {
                        if (index >= 0) selected.removeAt(index) else if (selected.size < maxItems) selected.add(item)
                    }
                } else {
                    null
                }
            )
        }
    }
}

@Composable
private fun RecentThumb(
    item: RecentMediaItem,
    sizeDp: androidx.compose.ui.unit.Dp,
    selectedIndex: Int,
    rotation: Float,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { sizeDp.roundToPx() * 2 }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, item.id) {
        value = RecentMediaStore.thumbnail(context, item, sizePx)?.asImageBitmap()
    }
    val description = appString(if (item.isVideo) R.string.camera_mode_video else R.string.camera_mode_photo)
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(WuppRadius.Medium))
            .background(Color(0xFF1F2A30))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
            .semantics {
                contentDescription = description
                selected = selectedIndex >= 0
            }
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (item.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                if (item.durationMs > 0) {
                    Text(
                        CameraUiLogic.formatRecordingDuration(item.durationMs * 1_000_000L),
                        color = Color.White,
                        fontSize = WuppTextSize.Micro,
                        maxLines = 1
                    )
                }
            }
        }
        if (selectedIndex >= 0) {
            Box(
                Modifier
                    .fillMaxSize()
                    .border(3.dp, AccentGreen, RoundedCornerShape(WuppRadius.Medium))
                    .background(AccentGreen.copy(alpha = 0.18f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(AccentGreen)
                    .rotate(rotation),
                contentAlignment = Alignment.Center
            ) {
                Text((selectedIndex + 1).toString(), color = Color.White, fontSize = WuppTextSize.Caption, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FocusRing(point: Offset?, key: Int) {
    if (point == null) return
    val density = LocalDensity.current
    val ring = remember(key) { Animatable(1.4f) }
    val alpha = remember(key) { Animatable(1f) }
    LaunchedEffect(key) {
        ring.animateTo(1f, WuppMotion.enter(WuppMotion.MEDIUM_MS))
        delay(900)
        alpha.animateTo(0f, WuppMotion.fade(WuppMotion.LONG_MS))
    }
    val sizeDp = 72.dp
    val half = with(density) { (sizeDp / 2).roundToPx() }
    Box(
        modifier = Modifier
            .offset { IntOffset(point.x.roundToInt() - half, point.y.roundToInt() - half) }
            .size(sizeDp)
            .scale(ring.value)
            .alpha(alpha.value)
            .border(2.dp, Color(0xFFFFD54F), CircleShape)
    )
}

@Composable
private fun CameraProblemCard(
    problem: CameraProblem,
    onRetry: () -> Unit,
    onUsePhoneCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    val message = appString(
        when (problem) {
            CameraProblem.NO_CAMERA -> R.string.camera_error_no_camera
            CameraProblem.IN_USE -> R.string.camera_error_in_use
            CameraProblem.DISABLED -> R.string.camera_error_disabled
            CameraProblem.START_FAILED -> R.string.camera_error_start
        }
    )
    Column(
        modifier = modifier
            .padding(24.dp)
            .widthIn(max = 360.dp)
            .clip(RoundedCornerShape(WuppRadius.XLarge))
            .background(Color(0xF0182127))
            .border(1.dp, OrbBorder, RoundedCornerShape(WuppRadius.XLarge))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(message, color = Color.White, fontSize = WuppTextSize.BodyLarge, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (problem != CameraProblem.NO_CAMERA) {
                TextButton(onClick = onRetry) {
                    Text(appString(R.string.camera_retry), color = AccentGreen, fontWeight = FontWeight.SemiBold)
                }
            }
            TextButton(onClick = onUsePhoneCamera) {
                Text(
                    appString(R.string.camera_use_phone_camera),
                    color = AccentGreen,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ---- Helpers --------------------------------------------------------------------------------

/** Like observeAsState, without pulling in runtime-livedata for two observers. */
@Composable
private fun <T> LiveData<T>.observeAsStateIn(owner: LifecycleOwner): State<T?> {
    val state = remember(this) { mutableStateOf(value) }
    DisposableEffect(this, owner) {
        val observer = Observer<T> { state.value = it }
        observe(owner, observer)
        onDispose { removeObserver(observer) }
    }
    return state
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/*
 * ConnectBot Terminal
 * Copyright 2025 Kenny Root
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.connectbot.terminal

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.TextPaint
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gesture type for unified gesture handling state machine.
 */
private enum class GestureType {
    Undetermined,
    Scroll,
    Selection,
    Zoom,
    HandleDrag
}

private enum class HandleHit {
    NONE,
    START,
    END
}

/**
 * The rate at which the cursor blinks in milliseconds when enabled.
 */
private const val CURSOR_BLINK_RATE_MS = 500L

/**
 * Amount of time to wait for second touch to detect multitouch gesture in milliseconds.
 */
private const val WAIT_FOR_SECOND_TOUCH_MS = 40L

/**
 * Text selection magnifier loupe size in dp.
 */
private const val MAGNIFIER_SIZE_DP = 100

/**
 * How much to scale up the text in the magnifier loupe.
 */
private const val MAGNIFIER_SCALE = 2.2f

/**
 * Delay in milliseconds before showing the IME (Input Method Editor).
 */
private const val IME_SHOW_DELAY_MS = 100L

/**
 * Delay in milliseconds to allow UI to settle before requesting focus.
 */
private const val UI_SETTLE_DELAY_MS = 100L

/**
 * Delay in milliseconds before showing the soft keyboard.
 */
private const val KEYBOARD_SHOW_DELAY_MS = 50L

/**
 * Border width for the terminal display in dp.
 */
private val TERMINAL_BORDER_WIDTH = 2.dp

/**
 * Minimum zoom scale for pinch-to-zoom gesture.
 */
private const val MIN_ZOOM_SCALE = 0.5f

/**
 * Maximum zoom scale for pinch-to-zoom gesture.
 */
private const val MAX_ZOOM_SCALE = 3f

/**
 * Size of the copy button when selection is active in dp.
 */
private val COPY_BUTTON_SIZE = 48.dp

/**
 * Vertical offset for the copy button above the selection in dp.
 */
private val COPY_BUTTON_OFFSET = 48.dp

/**
 * Background color for selected text (blue highlight).
 */
private val SELECTION_HIGHLIGHT_COLOR = Color(0xFF4A90E2)

/**
 * Density-independent touch radius for detecting selection handle touches.
 */
private val HANDLE_HIT_RADIUS_DP = 32.dp

/**
 * Edge auto-scroll zone thresholds (in multiples of row height).
 */
private const val EDGE_SCROLL_OUTER_ROWS = 2.0f
private const val EDGE_SCROLL_INNER_ROWS = 0.7f

/**
 * Throttled intervals for edge auto-scroll (slow near outer zone, faster at extreme edge).
 */
private const val EDGE_SCROLL_SLOW_INTERVAL_MS = 140L
private const val EDGE_SCROLL_FAST_INTERVAL_MS = 70L

/**
 * Vertical offset in dp to position the magnifier clear of the finger.
 */
private val MAGNIFIER_VERTICAL_OFFSET = 48.dp

/**
 * Border width for the magnifier loupe in dp.
 */
private val MAGNIFIER_BORDER_WIDTH = 2.dp

/**
 * Background alpha for the magnifier loupe (0.0 = transparent, 1.0 = opaque).
 */
private const val MAGNIFIER_BACKGROUND_ALPHA = 0.95f

/**
 * Number of rows to display on each side of the touch point in the magnifier.
 */
private const val MAGNIFIER_ROW_RANGE = 3

/**
 * Width of selection handles (vertical bar with a grip dot) in dp.
 */
private val SELECTION_HANDLE_WIDTH = 2.dp

/**
 * Radius of the grip dot at the outer end of each selection handle, in dp.
 */
private val SELECTION_HANDLE_DOT_RADIUS = 5.5.dp

/**
 * Clear gap between the text row edge and the selection handle grip dot, in dp,
 * so the dot never overlaps characters.
 */
private val SELECTION_HANDLE_GAP = 2.dp

/**
 * Outline thickness around selection handles for light/dark theme contrast.
 */
private val SELECTION_HANDLE_OUTLINE_PAD = 0.75.dp

/**
 * Width and half-height of system back-gesture exclusion zones around edge handles.
 * Two handles combined stay well under Android's 200dp per-edge limit.
 */
private val HANDLE_EXCLUSION_WIDTH = 48.dp
private val HANDLE_EXCLUSION_HALF_HEIGHT = 40.dp

/**
 * Alpha value for the block cursor.
 */
private const val CURSOR_BLOCK_ALPHA = 0.7f

/**
 * Alpha value for the underline and bar cursors.
 */
private const val CURSOR_LINE_ALPHA = 0.9f

/**
 * Percentage of cell height for underline cursor (0.0 to 1.0).
 */
private const val CURSOR_UNDERLINE_HEIGHT_RATIO = 0.15f

/**
 * Percentage of cell width for bar cursor (0.0 to 1.0).
 */
private const val CURSOR_BAR_WIDTH_RATIO = 0.15f

/**
 * Convergence threshold for binary search when finding optimal font size.
 */
private const val FONT_SIZE_SEARCH_EPSILON = 0.1f

/**
 * Number of wavelengths per character width for the curly underline pattern.
 */
private const val CURLY_UNDERLINE_CYCLES_PER_CHAR = 2f

/**
 * Amplitude (height) of the curly underline pattern in pixels.
 */
private const val CURLY_UNDERLINE_AMPLITUDE = 1.5f

/**
 * Spacing between the two lines in a double underline in pixels.
 */
private const val DOUBLE_UNDERLINE_SPACING = 2f

/**
 * Terminal - A Jetpack Compose terminal screen component.
 *
 * This component:
 * - Renders terminal output using Canvas
 * - Handles terminal resize based on available space
 * - Displays cursor
 * - Supports colors, bold, italic, underline, etc.
 *
 * @param terminalEmulator The terminal emulator containing terminal state
 * @param modifier Modifier for the composable
 * @param typeface Typeface for terminal text (default: Typeface.MONOSPACE)
 * @param initialFontSize Initial font size for terminal text (can be changed with pinch-to-zoom)
 * @param minFontSize Minimum font size for pinch-to-zoom
 * @param maxFontSize Maximum font size for pinch-to-zoom
 * @param backgroundColor Default background color
 * @param foregroundColor Default foreground color
 * @param keyboardEnabled Enable keyboard input handling (default: false for display-only mode).
 *                        When false, no keyboard input (hardware or soft) is accepted.
 * @param showSoftKeyboard Whether to show the soft keyboard/IME (default: true when keyboardEnabled=true).
 *                         Only applies when keyboardEnabled=true. Hardware keyboard always works when keyboardEnabled=true.
 * @param focusRequester Focus requester for keyboard input (if enabled)
 * @param onTerminalTap Callback for a simple tap event on the terminal (when no selection is active)
 * @param onImeVisibilityChanged Callback invoked when IME visibility changes (true = shown, false = hidden)
 * @param forcedSize Force terminal to specific dimensions (rows, cols). When set, font size is calculated to fit.
 * @param onSelectionControllerAvailable Optional callback providing access to the SelectionController for controlling selection mode
 * @param onHyperlinkClick Callback when user taps on an OSC8 hyperlink. Receives the URL as parameter.
 */
@Composable
fun Terminal(
    terminalEmulator: TerminalEmulator,
    modifier: Modifier = Modifier,
    typeface: Typeface = Typeface.MONOSPACE,
    initialFontSize: TextUnit = 11.sp,
    minFontSize: TextUnit = 6.sp,
    maxFontSize: TextUnit = 30.sp,
    backgroundColor: Color = Color.Black,
    foregroundColor: Color = Color.White,
    keyboardEnabled: Boolean = false,
    showSoftKeyboard: Boolean = true,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onTerminalTap: () -> Unit = {},
    onImeVisibilityChanged: (Boolean) -> Unit = {},
    forcedSize: Pair<Int, Int>? = null,
    modifierManager: ModifierManager? = null,
    onSelectionControllerAvailable: ((SelectionController) -> Unit)? = null,
    onHyperlinkClick: (String) -> Unit = {},
    onComposeControllerAvailable: ((ComposeController) -> Unit)? = null,
    showFloatingCopyButton: Boolean = true
) {
    TerminalWithAccessibility(
        terminalEmulator = terminalEmulator,
        modifier = modifier,
        typeface = typeface,
        initialFontSize = initialFontSize,
        minFontSize = minFontSize,
        maxFontSize = maxFontSize,
        backgroundColor = backgroundColor,
        foregroundColor = foregroundColor,
        keyboardEnabled = keyboardEnabled,
        showSoftKeyboard = showSoftKeyboard,
        focusRequester = focusRequester,
        onTerminalTap = onTerminalTap,
        onImeVisibilityChanged = onImeVisibilityChanged,
        forcedSize = forcedSize,
        modifierManager = modifierManager,
        onSelectionControllerAvailable = onSelectionControllerAvailable,
        onHyperlinkClick = onHyperlinkClick,
        onComposeControllerAvailable = onComposeControllerAvailable,
        showFloatingCopyButton = showFloatingCopyButton
    )
}

/**
 * Used for testing accessibility.
 *
 * @see Terminal
 */
@VisibleForTesting
@Composable
fun TerminalWithAccessibility(
    terminalEmulator: TerminalEmulator,
    modifier: Modifier = Modifier,
    typeface: Typeface = Typeface.MONOSPACE,
    initialFontSize: TextUnit = 11.sp,
    minFontSize: TextUnit = 6.sp,
    maxFontSize: TextUnit = 30.sp,
    backgroundColor: Color = Color.Black,
    foregroundColor: Color = Color.White,
    keyboardEnabled: Boolean = false,
    showSoftKeyboard: Boolean = true,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onTerminalTap: () -> Unit = {},
    onImeVisibilityChanged: (Boolean) -> Unit = {},
    forcedSize: Pair<Int, Int>? = null,
    modifierManager: ModifierManager? = null,
    forceAccessibilityEnabled: Boolean? = null,
    onSelectionControllerAvailable: ((SelectionController) -> Unit)? = null,
    onHyperlinkClick: (String) -> Unit = {},
    onComposeControllerAvailable: ((ComposeController) -> Unit)? = null,
    showFloatingCopyButton: Boolean = true
) {
    if (terminalEmulator !is TerminalEmulatorImpl) {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            Text("Unknown TerminalEmulator type")
        }
        return
    }

    val terminalEmulator: TerminalEmulatorImpl = terminalEmulator

    val density = LocalDensity.current
    val clipboardManager = LocalClipboardManager.current
    val hapticFeedback = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Track accessibility state - only enable accessibility features when needed
    val systemAccessibilityEnabled by rememberAccessibilityState()
    val accessibilityEnabled = forceAccessibilityEnabled ?: systemAccessibilityEnabled

    // Observe terminal state via StateFlow
    val screenState = rememberTerminalScreenState(terminalEmulator)

    // Keyboard handler (will be updated with selectionController after it's created)
    val keyboardHandler = remember(terminalEmulator) {
        KeyboardHandler(terminalEmulator, modifierManager)
    }

    // Font size and zoom state
    var zoomScale by remember(terminalEmulator) { mutableStateOf(1f) }
    var zoomOffset by remember(terminalEmulator) { mutableStateOf(Offset.Zero) }
    var zoomOrigin by remember(terminalEmulator) { mutableStateOf(TransformOrigin.Center) }
    var isZooming by remember(terminalEmulator) { mutableStateOf(false) }
    var calculatedFontSize by remember(terminalEmulator) { mutableStateOf(initialFontSize) }

    // Magnifying glass state
    var showMagnifier by remember(terminalEmulator) { mutableStateOf(false) }
    var magnifierPosition by remember(terminalEmulator) { mutableStateOf(Offset.Zero) }

    // Cursor blink state
    var cursorBlinkVisible by remember(terminalEmulator) { mutableStateOf(true) }

    // IME text field state (hidden BasicTextField for capturing IME input)
    val imeFocusRequester = remember { FocusRequester() }

    // Review Mode state for accessibility
    var isReviewMode by remember(terminalEmulator) { mutableStateOf(false) }
    val reviewFocusRequester = remember { FocusRequester() }

    // Manage focus and IME visibility
    // Determine if IME should be shown:
    // 1. keyboardEnabled is true (master switch)
    // 2. showSoftKeyboard is true (user wants IME visible)
    val shouldShowIme = keyboardEnabled && showSoftKeyboard

    // Keep reference to ImeInputView for controlling IME
    var imeInputView by remember { mutableStateOf<ImeInputView?>(null) }

    // Cleanup IME when component is disposed
    DisposableEffect(imeInputView) {
        onDispose {
            Log.d("Terminal", "Disposing Terminal - hiding IME")
            imeInputView?.hideIme()
        }
    }

    // React to IME state changes
    LaunchedEffect(shouldShowIme, imeInputView) {
        Log.d("Terminal", "IME state changed: shouldShowIme=$shouldShowIme (imeInputView=$imeInputView)")

        imeInputView?.let { view ->
            if (shouldShowIme) {
                Log.d("Terminal", "Showing IME via InputMethodManager")
                delay(IME_SHOW_DELAY_MS)
                view.showIme()
                Log.d("Terminal", "IME show completed")
                onImeVisibilityChanged(true)
            } else {
                Log.d("Terminal", "Hiding IME via InputMethodManager")
                view.hideIme()
                Log.d("Terminal", "IME hide completed")
                onImeVisibilityChanged(false)
            }
        }
    }

    // Manage focus based on Review Mode
    LaunchedEffect(isReviewMode) {
        if (isReviewMode) {
            // Entering Review Mode: hide keyboard, focus on accessibility overlay
            keyboardController?.hide()
            delay(UI_SETTLE_DELAY_MS)
            try {
                reviewFocusRequester.requestFocus()
            } catch (_: IllegalStateException) {
                // Focus requester not attached yet, ignore
            }
        } else {
            // Exiting Review Mode: return focus to input field if keyboard enabled
            if (keyboardEnabled && shouldShowIme) {
                delay(UI_SETTLE_DELAY_MS)
                imeFocusRequester.requestFocus()
                delay(KEYBOARD_SHOW_DELAY_MS)
                keyboardController?.show()
            }
        }
    }

    // Cursor blink animation
    LaunchedEffect(
        screenState.snapshot.cursorVisible,
        screenState.snapshot.cursorBlink,
        screenState.snapshot.cursorRow,
        screenState.snapshot.cursorCol
    ) {
        if (screenState.snapshot.cursorVisible) {
            cursorBlinkVisible = true
            if (screenState.snapshot.cursorBlink) {
                // Show cursor immediately when it moves or becomes visible
                while (true) {
                    delay(CURSOR_BLINK_RATE_MS)
                    cursorBlinkVisible = !cursorBlinkVisible
                }
            }
        } else {
            cursorBlinkVisible = false
        }
    }

    // Create TextPaint for measuring and drawing (base size)
    val textPaint = remember(typeface, calculatedFontSize) {
        TextPaint().apply {
            this.typeface = typeface
            textSize = with(density) { calculatedFontSize.toPx() }
            isAntiAlias = true
        }
    }

    // Base character dimensions (unzoomed)
    val baseCharWidth = remember(textPaint) {
        textPaint.measureText("M")
    }

    val baseCharHeight = remember(textPaint) {
        val metrics = textPaint.fontMetrics
        metrics.descent - metrics.ascent
    }

    val baseCharBaseline = remember(textPaint) {
        -textPaint.fontMetrics.ascent
    }

    // Scroll animation state
    val scrollOffset = remember(terminalEmulator) { Animatable(0f) }
    val maxScroll = remember(screenState.snapshot.scrollback.size, baseCharHeight) {
        screenState.snapshot.scrollback.size * baseCharHeight
    }

    // Selection manager
    val selectionManager = remember(terminalEmulator) {
        SelectionManager()
    }

    // Selection controller - expose API for external control
    val selectionController = remember(terminalEmulator, selectionManager) {
        object : SelectionController {
            override val isSelectionActive: Boolean
                get() = selectionManager.mode != SelectionMode.NONE

            override fun startSelection(mode: SelectionMode) {
                if (selectionManager.mode == SelectionMode.NONE) {
                    // Start at cursor position or center of screen
                    val row = screenState.snapshot.cursorRow.coerceIn(0, screenState.snapshot.rows - 1)
                    val col = screenState.snapshot.cursorCol.coerceIn(0, screenState.snapshot.cols - 1)
                    selectionManager.startSelection(row, col, mode)
                }
            }

            override fun toggleSelection() {
                if (selectionManager.mode == SelectionMode.NONE) {
                    startSelection()
                } else {
                    clearSelection()
                }
            }

            override fun moveSelectionUp() {
                selectionManager.moveSelectionUp(screenState.snapshot.rows)
            }

            override fun moveSelectionDown() {
                selectionManager.moveSelectionDown(screenState.snapshot.rows)
            }

            override fun moveSelectionLeft() {
                selectionManager.moveSelectionLeft(screenState.snapshot.cols)
            }

            override fun moveSelectionRight() {
                selectionManager.moveSelectionRight(screenState.snapshot.cols)
            }

            override fun toggleSelectionMode() {
                selectionManager.toggleMode(screenState.snapshot.cols)
            }

            override fun finishSelection() {
                selectionManager.endSelection()
            }

            override fun copySelection(): String {
                val text = selectionManager.getSelectedText(screenState.snapshot, screenState.scrollbackPosition)
                if (text.isNotEmpty()) {
                    clipboardManager.setText(AnnotatedString(text))
                    selectionManager.clearSelection()
                }
                return text
            }

            override fun getSelectedText(): String {
                return selectionManager.getSelectedText(screenState.snapshot, screenState.scrollbackPosition)
            }

            override fun moveStartAnchor(dRow: Int, dCol: Int) {
                val minRow = -(screenState.snapshot.scrollback.size - screenState.scrollbackPosition)
                val maxRow = screenState.snapshot.rows - 1 + screenState.scrollbackPosition
                val maxCol = (screenState.snapshot.cols - 1).coerceAtLeast(0)
                selectionManager.moveStartAnchor(dRow, dCol, minRow, maxRow, maxCol)
            }

            override fun moveEndAnchor(dRow: Int, dCol: Int) {
                val minRow = -(screenState.snapshot.scrollback.size - screenState.scrollbackPosition)
                val maxRow = screenState.snapshot.rows - 1 + screenState.scrollbackPosition
                val maxCol = (screenState.snapshot.cols - 1).coerceAtLeast(0)
                selectionManager.moveEndAnchor(dRow, dCol, minRow, maxRow, maxCol)
            }

            override fun getSelectionData(): SelectionData? {
                return selectionManager.getSelectionData(screenState.snapshot, screenState.scrollbackPosition)
            }

            override fun clearSelection() {
                selectionManager.clearSelection()
            }
        }
    }

    // Compose mode state
    val composeMode = remember(terminalEmulator) {
        ComposeMode()
    }

    // Compose controller - expose API for external control
    val composeController = remember(terminalEmulator, composeMode, selectionController) {
        object : ComposeController {
            override val isComposeModeActive: Boolean
                get() = composeMode.isActive

            override fun startComposeMode() {
                selectionController.clearSelection()
                composeMode.activate()
            }

            override fun stopComposeMode() {
                composeMode.cancel()
            }

            override fun toggleComposeMode() {
                if (composeMode.isActive) {
                    stopComposeMode()
                } else {
                    startComposeMode()
                }
            }

            override fun getComposedText(): String {
                return composeMode.buffer
            }
        }
    }

    // Wire compose mode into keyboard handler
    LaunchedEffect(composeMode) {
        keyboardHandler.composeMode = composeMode
    }

    // Provide selection controller to caller and keyboard handler
    LaunchedEffect(selectionController) {
        keyboardHandler.selectionController = selectionController
        onSelectionControllerAvailable?.invoke(selectionController)
    }

    // Provide compose controller to caller
    LaunchedEffect(composeController) {
        onComposeControllerAvailable?.invoke(composeController)
    }

    // Sync compose mode active state to ImeInputView so onCreateInputConnection returns the
    // correct outAttrs (and restartInput is called to apply the change).
    LaunchedEffect(composeMode.isActive, imeInputView) {
        imeInputView?.isComposeModeActive = composeMode.isActive
    }

    // Coroutine scope for animations
    val uiCoroutineScope = rememberCoroutineScope()

    // Setup keyboard input callback to reset scroll position
    LaunchedEffect(screenState, scrollOffset) {
        keyboardHandler.onInputProcessed = {
            screenState.scrollToBottom()
            uiCoroutineScope.launch {
                scrollOffset.snapTo(0f)
            }
        }
    }
    val viewConfiguration = LocalViewConfiguration.current

    var availableWidth by remember { mutableStateOf(0) }
    var availableHeight by remember { mutableStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                availableWidth = it.width
                availableHeight = it.height
            }
            .then(
                if (keyboardEnabled) {
                    Modifier
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            // In Review Mode, let accessibility system handle navigation keys
                            if (isReviewMode) {
                                // Allow arrow keys, Page Up/Down to navigate accessibility tree
                                when (event.key) {
                                    Key.DirectionUp,
                                    Key.DirectionDown,
                                    Key.DirectionLeft,
                                    Key.DirectionRight,
                                    Key.PageUp,
                                    Key.PageDown -> false // Don't consume - let system handle
                                    else -> {
                                        // Any other key exits Review Mode and goes to shell
                                        isReviewMode = false
                                        keyboardHandler.onKeyEvent(event)
                                    }
                                }
                            } else {
                                // Input Mode: send all keys to shell
                                keyboardHandler.onKeyEvent(event)
                            }
                        }
                } else {
                    Modifier
                }
            )
    ) {

        // Calculate font size if forcedSize is specified
        if (forcedSize != null) {
            val (forcedRows, forcedCols) = forcedSize
            LaunchedEffect(availableWidth, availableHeight, forcedRows, forcedCols) {
                if (availableWidth == 0 || availableHeight == 0) {
                    return@LaunchedEffect
                }

                val optimalSize = findOptimalFontSize(
                    targetRows = forcedRows,
                    targetCols = forcedCols,
                    availableWidth = availableWidth,
                    availableHeight = availableHeight,
                    minSize = minFontSize.value,
                    maxSize = maxFontSize.value,
                    typeface = typeface,
                    density = density.density
                )
                calculatedFontSize = optimalSize.sp
            }
        } else {
            // When not forcing size, reset the font size to the initial value.
            LaunchedEffect(initialFontSize) {
                if (calculatedFontSize != initialFontSize) {
                    calculatedFontSize = initialFontSize
                }
            }
        }

        // Resize terminal when dimensions change
        LaunchedEffect(terminalEmulator, availableWidth, availableHeight, forcedSize, baseCharWidth, baseCharHeight) {
            if (availableWidth == 0 || availableHeight == 0) {
                return@LaunchedEffect
            }

            // Use base dimensions for terminal sizing (not zoomed dimensions)
            val newCols =
                forcedSize?.second ?: charsPerDimension(availableWidth, baseCharWidth)
            val newRows =
                forcedSize?.first ?: charsPerDimension(availableHeight, baseCharHeight)

            val dimensions = terminalEmulator.dimensions
            if (newRows != dimensions.rows || newCols != dimensions.columns) {
                terminalEmulator.resize(newRows, newCols)
            }
        }

        // Use base dimensions for terminal sizing (not zoomed dimensions)
        val newCols =
            forcedSize?.second ?: charsPerDimension(availableWidth, baseCharWidth)
        val newRows =
            forcedSize?.first ?: charsPerDimension(availableHeight, baseCharHeight)

        // Auto-scroll to bottom when new content arrives (if not manually scrolled)
        val wasAtBottom = screenState.scrollbackPosition == 0
        LaunchedEffect(screenState.snapshot.lines.size, screenState.snapshot.scrollback.size) {
            // Only auto-scroll if user was already at bottom
            if (wasAtBottom && screenState.scrollbackPosition != 0) {
                screenState.scrollToBottom()
                scrollOffset.snapTo(0f)
            }
        }

        // Sync scrollOffset when scrollbackPosition changes externally (but not during user scrolling)
        LaunchedEffect(screenState.scrollbackPosition) {
            val targetOffset = screenState.scrollbackPosition * baseCharHeight
            if (!scrollOffset.isRunning && scrollOffset.value != targetOffset) {
                scrollOffset.snapTo(targetOffset)
            }
        }

        // Calculate actual terminal dimensions in pixels
        val terminalWidthPx = newCols * baseCharWidth
        val terminalHeightPx = newRows * baseCharHeight

        // Draw terminal content with context menu overlay
        Box(
            modifier = (if (forcedSize != null && !isZooming && zoomScale == 1f) {
                // Add border outside the terminal content (only when not zooming)
                Modifier
                    .size(
                        width = with(density) { terminalWidthPx.toDp() },
                        height = with(density) { terminalHeightPx.toDp() }
                    )
                    .border(
                        width = TERMINAL_BORDER_WIDTH,
                        color = Color(0xFF4CAF50).copy(alpha = 0.6f)
                    )
            } else {
                Modifier.fillMaxSize()
            }).pointerInput(terminalEmulator, baseCharHeight) {
                val touchSlopSquared =
                    viewConfiguration.touchSlop * viewConfiguration.touchSlop
                val handleHitRadiusPx = with(density) { HANDLE_HIT_RADIUS_DP.toPx() }
                val handleBarWidthPx = with(density) { SELECTION_HANDLE_WIDTH.toPx() }
                val handleDotRadiusPx = with(density) { SELECTION_HANDLE_DOT_RADIUS.toPx() }
                val handleGapPx = with(density) { SELECTION_HANDLE_GAP.toPx() }
                val handleOutlinePadPx = with(density) { SELECTION_HANDLE_OUTLINE_PAD.toPx() }

                fun computeEdgeScroll(touchY: Float, viewportHeightPx: Float): Pair<Int, Long> {
                    val outerEdge = baseCharHeight * EDGE_SCROLL_OUTER_ROWS
                    val innerEdge = baseCharHeight * EDGE_SCROLL_INNER_ROWS
                    return when {
                        touchY < outerEdge &&
                            screenState.scrollbackPosition < screenState.snapshot.scrollback.size -> {
                            val interval = if (touchY < innerEdge) {
                                EDGE_SCROLL_FAST_INTERVAL_MS
                            } else {
                                EDGE_SCROLL_SLOW_INTERVAL_MS
                            }
                            1 to interval
                        }
                        touchY > viewportHeightPx - outerEdge &&
                            screenState.scrollbackPosition > 0 -> {
                            val interval = if (touchY > viewportHeightPx - innerEdge) {
                                EDGE_SCROLL_FAST_INTERVAL_MS
                            } else {
                                EDGE_SCROLL_SLOW_INTERVAL_MS
                            }
                            -1 to interval
                        }
                        else -> 0 to EDGE_SCROLL_SLOW_INTERVAL_MS
                    }
                }

                fun handleAnchorOffset(row: Int, col: Int, isEnd: Boolean): Offset {
                    val clampedRow = row.coerceIn(0, (screenState.snapshot.rows - 1).coerceAtLeast(0))
                    val line = screenState.getVisibleLine(clampedRow)
                    val cellStartX = cellVisualX(line, col, baseCharWidth)
                    val cellWidth = baseCharWidth * (line.cells.getOrNull(col)?.width?.coerceAtLeast(1) ?: 1)
                    val x = if (isEnd) cellStartX + cellWidth else cellStartX
                    val y = clampedRow * baseCharHeight + baseCharHeight / 2f
                    return Offset(x, y)
                }

                fun handleTerminalTap(position: Offset) {
                    if (selectionManager.mode != SelectionMode.NONE) {
                        selectionManager.clearSelection()
                        return
                    }

                    val tapCol = (position.x / baseCharWidth).toInt()
                        .coerceIn(0, screenState.snapshot.cols - 1)
                    val tapRow = (position.y / baseCharHeight).toInt()
                        .coerceIn(0, screenState.snapshot.rows - 1)
                    val line = screenState.getVisibleLine(tapRow)
                    val hyperlinkUrl = line.getHyperlinkUrlAt(tapCol)

                    if (hyperlinkUrl != null) {
                        onHyperlinkClick(hyperlinkUrl)
                    } else {
                        if (keyboardEnabled) {
                            screenState.scrollToBottom()
                            uiCoroutineScope.launch {
                                scrollOffset.snapTo(0f)
                            }
                            focusRequester.requestFocus()
                        }
                        onTerminalTap()
                    }
                }

                coroutineScope {
                    awaitEachGesture {
                        var gestureType: GestureType = GestureType.Undetermined
                        val down = awaitFirstDown(requireUnconsumed = false)

                        // 1. Check if touching a selection handle first
                        if (selectionManager.mode != SelectionMode.NONE && !selectionManager.isSelecting) {
                            val range = selectionManager.selectionRange
                            if (range != null) {
                                val handleHit = findTouchedHandle(
                                    touchPos = down.position,
                                    range = range,
                                    screenState = screenState,
                                    viewportWidthPx = size.width.toFloat(),
                                    viewportHeightPx = size.height.toFloat(),
                                    charWidth = baseCharWidth,
                                    charHeight = baseCharHeight,
                                    hitRadiusPx = handleHitRadiusPx,
                                    barWidthPx = handleBarWidthPx,
                                    dotRadiusPx = handleDotRadiusPx,
                                    gapPx = handleGapPx,
                                    outlinePadPx = handleOutlinePadPx
                                )
                                if (handleHit != HandleHit.NONE) {
                                    gestureType = GestureType.HandleDrag
                                    selectionManager.normalizeRange()
                                    var draggingStart = handleHit == HandleHit.START
                                    val initialNorm = selectionManager.selectionRange!!

                                    showMagnifier = true
                                    magnifierPosition = if (draggingStart) {
                                        handleAnchorOffset(initialNorm.startRow, initialNorm.startCol, isEnd = false)
                                    } else {
                                        handleAnchorOffset(initialNorm.endRow, initialNorm.endCol, isEnd = true)
                                    }

                                    var lastTouchY = down.position.y
                                    var lastTouchX = down.position.x
                                    var lastEdgeScrollMs = 0L
                                    var lastRange = selectionManager.selectionRange

                                    while (true) {
                                        val event = withTimeoutOrNull(40L) {
                                            awaitPointerEvent(PointerEventPass.Main)
                                        }
                                        val changes = event?.changes.orEmpty()
                                        val active = changes.firstOrNull { it.id == down.id }
                                        if (active != null) {
                                            lastTouchY = active.position.y
                                            lastTouchX = active.position.x
                                            active.consume()
                                        }
                                        if (changes.isNotEmpty() && changes.all { !it.pressed }) break

                                        val viewportRows = screenState.snapshot.rows
                                        val viewportHeightPx = viewportRows * baseCharHeight

                                        // Throttled two-speed edge auto-scroll so content beyond
                                        // a single viewport can be selected cleanly without runaway speed.
                                        val (scrollDir, scrollIntervalMs) = computeEdgeScroll(lastTouchY, viewportHeightPx)
                                        val nowMs = System.currentTimeMillis()
                                        if (scrollDir != 0 && nowMs - lastEdgeScrollMs >= scrollIntervalMs) {
                                            screenState.scrollBy(scrollDir)
                                            lastEdgeScrollMs = nowMs
                                            val minBufferViewportRow =
                                                -(screenState.snapshot.scrollback.size - screenState.scrollbackPosition)
                                            val maxBufferViewportRow =
                                                viewportRows - 1 + screenState.scrollbackPosition
                                            val cur = selectionManager.selectionRange
                                            if (cur != null) {
                                                if (draggingStart) {
                                                    val shiftedEndRow = (cur.endRow + scrollDir)
                                                        .coerceIn(minBufferViewportRow, maxBufferViewportRow)
                                                    selectionManager.updateSelectionEnd(shiftedEndRow, cur.endCol)
                                                } else {
                                                    val shiftedStartRow = (cur.startRow + scrollDir)
                                                        .coerceIn(minBufferViewportRow, maxBufferViewportRow)
                                                    selectionManager.updateSelectionStart(shiftedStartRow, cur.startCol)
                                                }
                                            }
                                        }

                                        // Update dragged anchor, automatically swapping roles if it crosses the other anchor.
                                        val newRow = (lastTouchY / baseCharHeight).toInt()
                                            .coerceIn(0, (viewportRows - 1).coerceAtLeast(0))
                                        val line = screenState.getVisibleLine(newRow)
                                        val cur = selectionManager.selectionRange ?: break

                                        if (draggingStart) {
                                            val newCol = if (line.cells.isEmpty()) {
                                                0
                                            } else {
                                                cellGapIndexAtX(
                                                    line = line,
                                                    x = lastTouchX,
                                                    charWidth = baseCharWidth,
                                                    preferLeft = true,
                                                ).coerceIn(0, line.cells.lastIndex)
                                            }
                                            if (newRow > cur.endRow || (newRow == cur.endRow && newCol > cur.endCol)) {
                                                val swappedEndCol = if (line.cells.isEmpty()) {
                                                    0
                                                } else {
                                                    (cellGapIndexAtX(
                                                        line = line,
                                                        x = lastTouchX,
                                                        charWidth = baseCharWidth,
                                                        preferLeft = false,
                                                    ) - 1).coerceIn(0, line.cells.lastIndex)
                                                }
                                                selectionManager.updateSelectionRange(
                                                    cur.endRow, cur.endCol, newRow, swappedEndCol
                                                )
                                                draggingStart = false
                                                magnifierPosition = handleAnchorOffset(newRow, swappedEndCol, isEnd = true)
                                            } else {
                                                selectionManager.updateSelectionStart(newRow, newCol)
                                                magnifierPosition = handleAnchorOffset(newRow, newCol, isEnd = false)
                                            }
                                        } else {
                                            val newCol = if (line.cells.isEmpty()) {
                                                0
                                            } else {
                                                (cellGapIndexAtX(
                                                    line = line,
                                                    x = lastTouchX,
                                                    charWidth = baseCharWidth,
                                                    preferLeft = false,
                                                ) - 1).coerceIn(0, line.cells.lastIndex)
                                            }
                                            if (newRow < cur.startRow || (newRow == cur.startRow && newCol < cur.startCol)) {
                                                val swappedStartCol = if (line.cells.isEmpty()) {
                                                    0
                                                } else {
                                                    cellGapIndexAtX(
                                                        line = line,
                                                        x = lastTouchX,
                                                        charWidth = baseCharWidth,
                                                        preferLeft = true,
                                                    ).coerceIn(0, line.cells.lastIndex)
                                                }
                                                selectionManager.updateSelectionRange(
                                                    newRow, swappedStartCol, cur.startRow, cur.startCol
                                                )
                                                draggingStart = true
                                                magnifierPosition = handleAnchorOffset(newRow, swappedStartCol, isEnd = false)
                                            } else {
                                                selectionManager.updateSelectionEnd(newRow, newCol)
                                                magnifierPosition = handleAnchorOffset(newRow, newCol, isEnd = true)
                                            }
                                        }

                                        val updatedRange = selectionManager.selectionRange
                                        if (updatedRange != lastRange) {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            lastRange = updatedRange
                                        }
                                    }

                                    showMagnifier = false
                                    return@awaitEachGesture
                                }
                            }
                        }

                        // 2. Start long press detection for selection
                        // Only start selection if no selection is already active
                        var longPressDetected = false
                        var movedBeyondTouchSlop = false
                        var gestureEnded = false
                        var longPressAnchorRange: SelectionRange? = null
                        val longPressJob = launch {
                            delay(viewConfiguration.longPressTimeoutMillis)
                            // Only trigger long press if gesture is still undetermined AND still in progress
                            if (gestureType == GestureType.Undetermined &&
                                selectionManager.mode == SelectionMode.NONE &&
                                !movedBeyondTouchSlop &&
                                !gestureEnded
                            ) {
                                longPressDetected = true
                                gestureType = GestureType.Selection
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)

                                // Start selection
                                val row = (down.position.y / baseCharHeight).toInt()
                                    .coerceIn(0, (screenState.snapshot.rows - 1).coerceAtLeast(0))
                                val col = cellIndexAtX(
                                    line = screenState.getVisibleLine(row),
                                    x = down.position.x,
                                    charWidth = baseCharWidth,
                                )
                                selectionManager.startSelection(
                                    row,
                                    col,
                                    SelectionMode.BLOCK
                                )
                                // Expand the single-cell selection to the whole
                                // word/token under the finger so the two drag
                                // handles start out separated (otherwise both
                                // sit on one cell and are hard to grab).
                                selectionManager.expandSelectionToWord(
                                    screenState.getVisibleLine(row)
                                )
                                longPressAnchorRange = selectionManager.selectionRange?.normalized()
                                showMagnifier = true
                                val anchor = longPressAnchorRange
                                magnifierPosition = if (anchor != null) {
                                    handleAnchorOffset(anchor.endRow, anchor.endCol, isEnd = true)
                                } else {
                                    down.position
                                }
                            }
                        }

                        // 3. Check for multi-touch (zoom)
                        var primaryReleasedDuringZoomProbe = false
                        val secondPointer: PointerInputChange? = withTimeoutOrNull(WAIT_FOR_SECOND_TOUCH_MS) {
                            var candidate: PointerInputChange? = null
                            while (candidate == null && !primaryReleasedDuringZoomProbe) {
                                val event = awaitPointerEvent()
                                candidate = event.changes
                                    .firstOrNull { it.id != down.id && it.pressed }

                                if (candidate == null && event.changes.any { it.id == down.id && !it.pressed }) {
                                    primaryReleasedDuringZoomProbe = true
                                }
                            }
                            candidate
                        }

                        if (primaryReleasedDuringZoomProbe) {
                            gestureEnded = true
                            longPressJob.cancel()
                            handleTerminalTap(down.position)
                            return@awaitEachGesture
                        }

                        if (secondPointer != null) {
                            longPressJob.cancel()
                            gestureType = GestureType.Zoom

                            // Handle zoom using Compose's built-in gesture calculations
                            isZooming = true

                            val centerX = (down.position.x + secondPointer.position.x) / 2f
                            val centerY = (down.position.y + secondPointer.position.y) / 2f
                            zoomOrigin = TransformOrigin(
                                pivotFractionX = centerX / size.width,
                                pivotFractionY = centerY / size.height
                            )

                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.all { !it.pressed }) break

                                if (event.changes.size > 1) {
                                    val gestureZoom = event.calculateZoom()
                                    val gesturePan = event.calculatePan()

                                    val oldScale = zoomScale
                                    val newScale =
                                        (oldScale * gestureZoom).coerceIn(
                                            MIN_ZOOM_SCALE,
                                            MAX_ZOOM_SCALE
                                        )

                                    zoomOffset += gesturePan
                                    zoomScale = newScale

                                    event.changes.forEach { it.consume() }
                                }
                            }

                            // Gesture ended - reset
                            isZooming = false
                            zoomScale = 1f
                            zoomOffset = Offset.Zero

                            return@awaitEachGesture
                        }

                        // 4. Track velocity for scroll fling
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        // 5. Event loop for single-touch gestures
                        var lastSelectionTouchPos = down.position
                        var lastSelectionEdgeScrollMs = 0L
                        var lastSelectionRange = selectionManager.selectionRange
                        while (true) {
                            val event: PointerEvent? = if (gestureType == GestureType.Selection) {
                                withTimeoutOrNull(40L) {
                                    awaitPointerEvent(PointerEventPass.Main)
                                }
                            } else {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                            if (event != null && event.changes.all { !it.pressed }) break

                            val change = event?.changes?.firstOrNull()
                            if (change != null) {
                                lastSelectionTouchPos = change.position
                                velocityTracker.addPosition(
                                    change.uptimeMillis,
                                    change.position
                                )
                                val dragAmount = change.positionChange()

                                // Determine gesture if still undetermined
                                if (gestureType == GestureType.Undetermined && !longPressDetected) {
                                    val totalDrag = change.position - down.position
                                    if (totalDrag.getDistanceSquared() > touchSlopSquared) {
                                        movedBeyondTouchSlop = true
                                        longPressJob.cancel()
                                        gestureType = GestureType.Scroll
                                        // Clear any active selection when scrolling starts
                                        if (selectionManager.mode != SelectionMode.NONE) {
                                            selectionManager.clearSelection()
                                        }
                                    }
                                }

                                if (gestureType == GestureType.Scroll) {
                                    // Update scroll offset
                                    // Drag down (positive dragAmount.y) = view older content (increase scrollbackPosition)
                                    // Drag up (negative dragAmount.y) = view newer content (decrease scrollbackPosition)
                                    val newOffset = (scrollOffset.value + dragAmount.y)
                                        .coerceIn(0f, maxScroll)
                                    uiCoroutineScope.launch {
                                        scrollOffset.snapTo(newOffset)
                                    }

                                    // Update terminal buffer scrollback position
                                    val scrolledLines =
                                        (newOffset / baseCharHeight).toInt()
                                    screenState.scrollBy(scrolledLines - screenState.scrollbackPosition)
                                }

                                change.consume()
                            }

                            if (gestureType == GestureType.Selection && selectionManager.isSelecting) {
                                val viewportRows = screenState.snapshot.rows
                                val viewportHeightPx = viewportRows * baseCharHeight

                                // Edge auto-scroll during direct long-press drag
                                val (scrollDir, scrollIntervalMs) = computeEdgeScroll(
                                    lastSelectionTouchPos.y,
                                    viewportHeightPx
                                )
                                val nowMs = System.currentTimeMillis()
                                if (scrollDir != 0 && nowMs - lastSelectionEdgeScrollMs >= scrollIntervalMs) {
                                    screenState.scrollBy(scrollDir)
                                    lastSelectionEdgeScrollMs = nowMs
                                    val minBufferViewportRow =
                                        -(screenState.snapshot.scrollback.size - screenState.scrollbackPosition)
                                    val maxBufferViewportRow =
                                        viewportRows - 1 + screenState.scrollbackPosition
                                    longPressAnchorRange = longPressAnchorRange?.let { a ->
                                        a.copy(
                                            startRow = (a.startRow + scrollDir)
                                                .coerceIn(minBufferViewportRow, maxBufferViewportRow),
                                            endRow = (a.endRow + scrollDir)
                                                .coerceIn(minBufferViewportRow, maxBufferViewportRow)
                                        )
                                    }
                                }

                                val dragRow = (lastSelectionTouchPos.y / baseCharHeight).toInt()
                                    .coerceIn(0, (viewportRows - 1).coerceAtLeast(0))
                                val dragLine = screenState.getVisibleLine(dragRow)
                                val probeCol = cellIndexAtX(
                                    line = dragLine,
                                    x = lastSelectionTouchPos.x,
                                    charWidth = baseCharWidth,
                                )
                                val anchor = longPressAnchorRange
                                if (anchor != null) {
                                    when {
                                        dragRow < anchor.startRow ||
                                            (dragRow == anchor.startRow && probeCol < anchor.startCol) -> {
                                            val startCol = if (dragLine.cells.isEmpty()) {
                                                0
                                            } else {
                                                cellGapIndexAtX(
                                                    line = dragLine,
                                                    x = lastSelectionTouchPos.x,
                                                    charWidth = baseCharWidth,
                                                    preferLeft = true,
                                                ).coerceIn(0, dragLine.cells.lastIndex)
                                            }
                                            selectionManager.updateSelectionRange(
                                                dragRow, startCol, anchor.endRow, anchor.endCol
                                            )
                                            magnifierPosition = handleAnchorOffset(dragRow, startCol, isEnd = false)
                                        }
                                        dragRow > anchor.endRow ||
                                            (dragRow == anchor.endRow && probeCol > anchor.endCol) -> {
                                            val endCol = if (dragLine.cells.isEmpty()) {
                                                0
                                            } else {
                                                (cellGapIndexAtX(
                                                    line = dragLine,
                                                    x = lastSelectionTouchPos.x,
                                                    charWidth = baseCharWidth,
                                                    preferLeft = false,
                                                ) - 1).coerceIn(0, dragLine.cells.lastIndex)
                                            }
                                            selectionManager.updateSelectionRange(
                                                anchor.startRow, anchor.startCol, dragRow, endCol
                                            )
                                            magnifierPosition = handleAnchorOffset(dragRow, endCol, isEnd = true)
                                        }
                                        else -> {
                                            selectionManager.updateSelectionRange(
                                                anchor.startRow, anchor.startCol, anchor.endRow, anchor.endCol
                                            )
                                            magnifierPosition = Offset(
                                                lastSelectionTouchPos.x,
                                                dragRow * baseCharHeight + baseCharHeight / 2f
                                            )
                                        }
                                    }
                                } else {
                                    val endCol = if (dragLine.cells.isEmpty()) {
                                        0
                                    } else {
                                        (cellGapIndexAtX(
                                            line = dragLine,
                                            x = lastSelectionTouchPos.x,
                                            charWidth = baseCharWidth,
                                            preferLeft = false,
                                        ) - 1).coerceIn(0, dragLine.cells.lastIndex)
                                    }
                                    selectionManager.updateSelection(dragRow, endCol)
                                    magnifierPosition = handleAnchorOffset(dragRow, endCol, isEnd = true)
                                }

                                val updatedRange = selectionManager.selectionRange
                                if (updatedRange != lastSelectionRange) {
                                    hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    lastSelectionRange = updatedRange
                                }
                            }
                        }

                        // 6. Gesture ended - cleanup
                        gestureEnded = true
                        longPressJob.cancel()

                        when (gestureType) {
                            GestureType.Scroll -> {
                                // Apply fling animation
                                val velocity = velocityTracker.calculateVelocity()
                                uiCoroutineScope.launch {
                                    var targetValue = scrollOffset.targetValue
                                    scrollOffset.animateDecay(
                                        initialVelocity = velocity.y,
                                        animationSpec = splineBasedDecay(density)
                                    ) {
                                        targetValue = value
                                        // Update terminal buffer during animation
                                        val scrolledLines =
                                            (value / baseCharHeight).toInt()
                                        screenState.scrollBy(scrolledLines - screenState.scrollbackPosition)
                                    }

                                    // Clamp final position if needed
                                    if (targetValue < 0f) {
                                        scrollOffset.snapTo(0f)
                                        screenState.scrollToBottom()
                                    } else if (targetValue > maxScroll) {
                                        scrollOffset.snapTo(maxScroll)
                                        screenState.scrollToTop()
                                    }
                                }
                            }

                            GestureType.Selection -> {
                                showMagnifier = false
                                if (selectionManager.isSelecting) {
                                    selectionManager.endSelection()
                                }
                            }

                            GestureType.Undetermined -> {
                                // This is a tap. If a selection is active, clear it.
                                // Otherwise, check for hyperlink or forward the tap.
                                handleTerminalTap(down.position)
                            }

                            else -> {}
                        }
                    }
                }
            }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clearAndSetSemantics {
                        // Hide Canvas from accessibility tree - AccessibilityOverlay provides semantic structure
                    }
                    .graphicsLayer {
                        translationX = zoomOffset.x * zoomScale
                        translationY = zoomOffset.y * zoomScale
                        scaleX = zoomScale
                        scaleY = zoomScale
                        transformOrigin = zoomOrigin
                    }
            ) {
                // Fill background
                drawRect(
                    color = backgroundColor,
                    size = size
                )

                // Draw each line (zoom/pan applied via graphicsLayer)
                for (row in 0 until screenState.snapshot.rows) {
                    val line = screenState.getVisibleLine(row)
                    drawLine(
                        line = line,
                        row = row,
                        charWidth = baseCharWidth,
                        charHeight = baseCharHeight,
                        charBaseline = baseCharBaseline,
                        textPaint = textPaint,
                        defaultFg = foregroundColor,
                        defaultBg = backgroundColor,
                        selectionManager = selectionManager
                    )
                }

                // Draw cursor (only when viewing current screen, not scrollback)
                if (screenState.snapshot.cursorVisible && screenState.scrollbackPosition == 0 && cursorBlinkVisible) {
                    drawCursor(
                        row = screenState.snapshot.cursorRow,
                        col = screenState.snapshot.cursorCol,
                        charWidth = baseCharWidth,
                        charHeight = baseCharHeight,
                        foregroundColor = foregroundColor,
                        cursorShape = screenState.snapshot.cursorShape
                    )
                }

                // Draw compose mode overlay
                if (composeMode.isActive && screenState.scrollbackPosition == 0) {
                    drawComposeOverlay(
                        buffer = composeMode.buffer,
                        cursorRow = screenState.snapshot.cursorRow,
                        cursorCol = screenState.snapshot.cursorCol,
                        totalCols = screenState.snapshot.cols,
                        charWidth = baseCharWidth,
                        charHeight = baseCharHeight,
                        charBaseline = baseCharBaseline,
                        textPaint = textPaint
                    )
                }

                // Draw selection handles (only for anchors currently inside the visible viewport)
                if (selectionManager.mode != SelectionMode.NONE && !selectionManager.isSelecting) {
                    val range = selectionManager.selectionRange
                    if (range != null) {
                        val visibleRows = 0 until screenState.snapshot.rows

                        // Start handle
                        val startPosition = range.getStartPosition()
                        if (startPosition.first in visibleRows) {
                            drawSelectionHandle(
                                line = screenState.getVisibleLine(startPosition.first),
                                row = startPosition.first,
                                col = startPosition.second,
                                charWidth = baseCharWidth,
                                charHeight = baseCharHeight,
                                pointingDown = false,
                                isEnd = false,
                            )
                        }

                        // End handle
                        val endPosition = range.getEndPosition()
                        if (endPosition.first in visibleRows) {
                            drawSelectionHandle(
                                line = screenState.getVisibleLine(endPosition.first),
                                row = endPosition.first,
                                col = endPosition.second,
                                charWidth = baseCharWidth,
                                charHeight = baseCharHeight,
                                pointingDown = true,
                                isEnd = true,
                            )
                        }
                    }
                }
            }

            if (accessibilityEnabled) {
                AccessibilityOverlay(
                    screenState = screenState,
                    charHeight = baseCharHeight,
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(reviewFocusRequester)
                        .focusable(),
                    onToggleReviewMode = { isReviewMode = !isReviewMode },
                    isReviewMode = isReviewMode
                )

                if (!isReviewMode && keyboardEnabled) {
                    LiveOutputRegion(
                        screenState = screenState,
                        enabled = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Exclude edge selection handles from Android's system back swipe gesture
        // so dragging a handle on a full-width line doesn't trigger navigation back.
        if (selectionManager.mode != SelectionMode.NONE && !selectionManager.isSelecting &&
            availableWidth > 0 && availableHeight > 0
        ) {
            val range = selectionManager.selectionRange
            if (range != null) {
                val visibleRows = 0 until screenState.snapshot.rows
                val exclusionWidthPx = with(density) { HANDLE_EXCLUSION_WIDTH.toPx() }
                val exclusionHalfHeightPx = with(density) { HANDLE_EXCLUSION_HALF_HEIGHT.toPx() }
                val widthF = availableWidth.toFloat()
                val heightF = availableHeight.toFloat()

                val startPos = range.getStartPosition()
                if (startPos.first in visibleRows) {
                    val startX = cellVisualX(screenState.getVisibleLine(startPos.first), startPos.second, baseCharWidth)
                    val startY = startPos.first * baseCharHeight + baseCharHeight / 2f
                    val nearLeft = startX < exclusionWidthPx
                    val nearRight = startX > widthF - exclusionWidthPx
                    if (nearLeft || nearRight) {
                        val left = if (nearLeft) 0f else (widthF - exclusionWidthPx).coerceAtLeast(0f)
                        val right = if (nearLeft) exclusionWidthPx.coerceAtMost(widthF) else widthF
                        val top = (startY - exclusionHalfHeightPx).coerceIn(0f, heightF)
                        val bottom = (startY + exclusionHalfHeightPx).coerceIn(top, heightF)
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = with(density) { left.toDp() },
                                    y = with(density) { top.toDp() }
                                )
                                .size(
                                    width = with(density) { (right - left).toDp() },
                                    height = with(density) { (bottom - top).toDp() }
                                )
                                .systemGestureExclusion()
                        )
                    }
                }

                val endPos = range.getEndPosition()
                if (endPos.first in visibleRows) {
                    val endLine = screenState.getVisibleLine(endPos.first)
                    val endCellW = baseCharWidth * (endLine.cells.getOrNull(endPos.second)?.width?.coerceAtLeast(1) ?: 1)
                    val endX = cellVisualX(endLine, endPos.second, baseCharWidth) + endCellW
                    val endY = endPos.first * baseCharHeight + baseCharHeight / 2f
                    val nearLeft = endX < exclusionWidthPx
                    val nearRight = endX > widthF - exclusionWidthPx
                    if (nearLeft || nearRight) {
                        val left = if (nearLeft) 0f else (widthF - exclusionWidthPx).coerceAtLeast(0f)
                        val right = if (nearLeft) exclusionWidthPx.coerceAtMost(widthF) else widthF
                        val top = (endY - exclusionHalfHeightPx).coerceIn(0f, heightF)
                        val bottom = (endY + exclusionHalfHeightPx).coerceIn(top, heightF)
                        Box(
                            modifier = Modifier
                                .offset(
                                    x = with(density) { left.toDp() },
                                    y = with(density) { top.toDp() }
                                )
                                .size(
                                    width = with(density) { (right - left).toDp() },
                                    height = with(density) { (bottom - top).toDp() }
                                )
                                .systemGestureExclusion()
                        )
                    }
                }
            }
        }

        // Magnifying glass
        if (showMagnifier) {
            MagnifyingGlass(
                position = magnifierPosition,
                availableWidth = availableWidth,
                availableHeight = availableHeight,
                screenState = screenState,
                baseCharWidth = baseCharWidth,
                baseCharHeight = baseCharHeight,
                baseCharBaseline = baseCharBaseline,
                textPaint = textPaint,
                backgroundColor = backgroundColor,
                foregroundColor = foregroundColor,
                selectionManager = selectionManager
            )
        }

        // Copy button when text is selected (optional; host apps with their own toolbar can disable it)
        if (showFloatingCopyButton && selectionManager.mode != SelectionMode.NONE && !selectionManager.isSelecting) {
            val range = selectionManager.selectionRange
            if (range != null) {
                val endPosition = range.getEndPosition()
                val clampedRow = endPosition.first.coerceIn(0, (screenState.snapshot.rows - 1).coerceAtLeast(0))
                val buttonSizePx = with(density) { COPY_BUTTON_SIZE.toPx() }
                val rawButtonX = cellVisualX(
                    line = screenState.getVisibleLine(clampedRow),
                    index = endPosition.second,
                    charWidth = baseCharWidth,
                )
                val buttonX = rawButtonX.coerceIn(0f, (availableWidth - buttonSizePx).coerceAtLeast(0f))
                val buttonY = clampedRow * baseCharHeight - with(density) { COPY_BUTTON_OFFSET.toPx() }

                Box(
                    modifier = Modifier
                        .offset(
                            x = with(density) { buttonX.toDp() },
                            y = with(density) { buttonY.coerceAtLeast(0f).toDp() }
                        )
                ) {
                    FloatingActionButton(
                        onClick = {
                            val selectedText =
                                selectionManager.getSelectedText(screenState.snapshot, screenState.scrollbackPosition)
                            clipboardManager.setText(AnnotatedString(selectedText))
                            selectionManager.clearSelection()
                        },
                        modifier = Modifier.size(COPY_BUTTON_SIZE),
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ) {
                        Text("Copy", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Hidden AndroidView with custom InputConnection for IME (software keyboard) input
        // This provides proper backspace, enter key, and keyboard type handling
        // Must have non-zero size for Android to accept IME focus
        if (keyboardEnabled) {
            AndroidView(
                factory = { context ->
                    ImeInputView(context, keyboardHandler).apply {
                        // Set up key event handling
                        setOnKeyListener { _, _, event ->
                            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                                resetImeBuffer()
                            }
                            keyboardHandler.onKeyEvent(
                                androidx.compose.ui.input.key.KeyEvent(event)
                            )
                        }
                        // Store reference for IME control
                        imeInputView = this
                    }
                },
                modifier = Modifier
                    .size(1.dp)
                    .focusable()
                    .focusRequester(focusRequester)
            )
        }
    }

}

/**
 * Draw a single terminal line.
 */
private fun DrawScope.drawLine(
    line: TerminalLine,
    row: Int,
    charWidth: Float,
    charHeight: Float,
    charBaseline: Float,
    textPaint: TextPaint,
    defaultFg: Color,
    defaultBg: Color,
    selectionManager: SelectionManager
) {
    val y = row * charHeight
    val baselineY = y + charBaseline
    val nativeCanvas = drawContext.canvas.nativeCanvas
    val hasHyperlinks = line.semanticSegments.isNotEmpty()
    val runBuf = StringBuilder()

    var runStartX = 0f
    var runFgArgb = 0
    var runBold = false
    var runItalic = false
    var runUnderline = false
    var runStrike = false

    fun flushRun() {
        if (runBuf.isEmpty()) return
        textPaint.color = runFgArgb
        textPaint.isFakeBoldText = runBold
        textPaint.textSkewX = if (runItalic) -0.25f else 0f
        textPaint.isUnderlineText = runUnderline
        textPaint.isStrikeThruText = runStrike
        nativeCanvas.drawText(runBuf, 0, runBuf.length, runStartX, baselineY, textPaint)
        runBuf.setLength(0)
    }

    var x = 0f
    val cells = line.cells
    for (col in cells.indices) {
        val cell = cells[col]
        val cellWidth = charWidth * cell.width

        // Check if this cell is selected
        val isSelected = selectionManager.isCellSelected(row, col)

        // Check if this cell is part of a hyperlink (skip scan when line has no segments)
        val isHyperlink = hasHyperlinks && line.getHyperlinkUrlAt(col) != null

        // Determine colors (handle reverse video and selection)
        val fgColor = if (cell.reverse) cell.bgColor else cell.fgColor
        val bgColor = if (cell.reverse) cell.fgColor else cell.bgColor

        // Draw background (with selection highlight)
        val finalBgColor = if (isSelected) SELECTION_HIGHLIGHT_COLOR else bgColor
        if (finalBgColor != defaultBg || isSelected) {
            flushRun()
            drawRect(
                color = finalBgColor,
                topLeft = Offset(x, y),
                size = Size(cellWidth, charHeight)
            )
        }

        // Draw character
        val hasCombining = cell.combiningChars.isNotEmpty()
        if (cell.char != ' ' || hasCombining) {
            val fgArgb = fgColor.toArgb()
            val underline = cell.underline == 1 || isHyperlink
            val isBatchableAscii = cell.width == 1 && !hasCombining && cell.char.code in 0x21..0x7E

            if (isBatchableAscii) {
                if (runBuf.isNotEmpty() && (
                        runFgArgb != fgArgb ||
                        runBold != cell.bold ||
                        runItalic != cell.italic ||
                        runUnderline != underline ||
                        runStrike != cell.strike
                    )
                ) {
                    flushRun()
                }
                if (runBuf.isEmpty()) {
                    runStartX = x
                    runFgArgb = fgArgb
                    runBold = cell.bold
                    runItalic = cell.italic
                    runUnderline = underline
                    runStrike = cell.strike
                }
                runBuf.append(cell.char)
            } else {
                flushRun()
                runBuf.append(cell.char)
                if (hasCombining) {
                    for (c in cell.combiningChars) runBuf.append(c)
                }
                textPaint.color = fgArgb
                textPaint.isFakeBoldText = cell.bold
                textPaint.textSkewX = if (cell.italic) -0.25f else 0f
                textPaint.isUnderlineText = underline
                textPaint.isStrikeThruText = cell.strike
                nativeCanvas.drawText(runBuf, 0, runBuf.length, x, baselineY, textPaint)
                runBuf.setLength(0)
            }

            // Draw double underline if needed
            if (cell.underline == 2) {
                flushRun()
                drawDoubleUnderline(
                    x = x,
                    y = baselineY,
                    width = cellWidth,
                    color = fgColor
                )
            }

            // Draw curly underline if needed
            if (cell.underline == 3) {
                flushRun()
                drawCurlyUnderline(
                    x = x,
                    y = baselineY,
                    width = cellWidth,
                    charWidth = charWidth,
                    color = fgColor
                )
            }
        } else if (runBuf.isNotEmpty()) {
            flushRun()
        }

        x += cellWidth
    }
    flushRun()
}

/**
 * Draw a double underline (two parallel lines).
 *
 * @param x Start x position
 * @param y Baseline y position
 * @param width Width to draw the underline
 * @param color Color of the underline
 */
private fun DrawScope.drawDoubleUnderline(
    x: Float,
    y: Float,
    width: Float,
    color: Color
) {
    val paint = Paint().apply {
        this.color = color.toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 1f
        isAntiAlias = true
    }

    val baseY = y + 2f
    val canvas = drawContext.canvas.nativeCanvas

    // Draw first line
    canvas.drawLine(x, baseY, x + width, baseY, paint)

    // Draw second line below the first
    canvas.drawLine(x, baseY + DOUBLE_UNDERLINE_SPACING, x + width, baseY + DOUBLE_UNDERLINE_SPACING, paint)
}

/**
 * Draw a curly/zigzag underline pattern (like spell-check underlines).
 * The pattern repeats seamlessly across characters by aligning with the character grid.
 * Each character starts at the same phase (top of wave) ensuring perfect continuity.
 *
 * @param x Start x position
 * @param y Baseline y position
 * @param width Width to draw the underline
 * @param charWidth Base character width (used to calculate wavelength)
 * @param color Color of the underline
 */
private fun DrawScope.drawCurlyUnderline(
    x: Float,
    y: Float,
    width: Float,
    charWidth: Float,
    color: Color
) {
    val path = Path()
    val wavelength = charWidth / CURLY_UNDERLINE_CYCLES_PER_CHAR
    val amplitude = CURLY_UNDERLINE_AMPLITUDE
    val halfWave = wavelength / 2

    val baseY = y + 3f

    // Start at the top of the wave (phase = 0)
    path.moveTo(x, baseY - amplitude)

    // Draw zigzag pattern across the width
    var currentX = x
    var goingDown = true // Start by going down from the top

    while (currentX < x + width) {
        currentX += halfWave
        if (currentX > x + width) {
            currentX = x + width
        }

        val nextY = if (goingDown) baseY + amplitude else baseY - amplitude
        path.lineTo(currentX, nextY)

        goingDown = !goingDown
    }

    // Draw the path
    drawContext.canvas.nativeCanvas.drawPath(
        path,
        Paint().apply {
            this.color = color.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = 1f
            isAntiAlias = true
        }
    )
}

/**
 * Check if a touch position hits either selection handle, using normalized
 * handle positions (matching [drawSelectionHandle]) and density-independent hit bounds.
 * When both handles are within hit range, picks the one whose grip dot is closer.
 */
private fun findTouchedHandle(
    touchPos: Offset,
    range: SelectionRange,
    screenState: TerminalScreenState,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    charWidth: Float,
    charHeight: Float,
    hitRadiusPx: Float,
    barWidthPx: Float,
    dotRadiusPx: Float,
    gapPx: Float,
    outlinePadPx: Float
): HandleHit {
    val visibleRows = 0 until screenState.snapshot.rows
    val (startRow, startCol) = range.getStartPosition()
    val (endRow, endCol) = range.getEndPosition()
    val minDotX = dotRadiusPx + outlinePadPx
    val maxDotX = (viewportWidthPx - dotRadiusPx - outlinePadPx).coerceAtLeast(minDotX)
    val minDotY = dotRadiusPx + outlinePadPx
    val maxDotY = (viewportHeightPx - dotRadiusPx - outlinePadPx).coerceAtLeast(minDotY)

    var startDistSq: Float? = null
    if (startRow in visibleRows) {
        val startLine = screenState.getVisibleLine(startRow)
        val edgeX = cellVisualX(startLine, startCol, charWidth)
        val barLeft = (edgeX - barWidthPx).coerceAtLeast(0f)
        val barCenterX = barLeft + barWidthPx / 2f
        val dotCenterX = barCenterX.coerceIn(minDotX, maxDotX)
        val charY = startRow * charHeight
        val dotCenterY = (charY - gapPx - dotRadiusPx).coerceAtLeast(minDotY)
        val barTop = minOf(dotCenterY - dotRadiusPx, charY)
        val barBottom = charY + charHeight
        if (kotlin.math.abs(touchPos.x - dotCenterX) <= hitRadiusPx &&
            touchPos.y in (barTop - hitRadiusPx * 0.6f)..(barBottom + hitRadiusPx * 0.4f)
        ) {
            val dx = touchPos.x - dotCenterX
            val dy = touchPos.y - dotCenterY
            startDistSq = dx * dx + dy * dy
        }
    }

    var endDistSq: Float? = null
    if (endRow in visibleRows) {
        val endLine = screenState.getVisibleLine(endRow)
        val endCellWidth = charWidth * (endLine.cells.getOrNull(endCol)?.width?.coerceAtLeast(1) ?: 1)
        val edgeX = cellVisualX(endLine, endCol, charWidth) + endCellWidth
        val barLeft = edgeX.coerceAtMost((viewportWidthPx - barWidthPx).coerceAtLeast(0f))
        val barCenterX = barLeft + barWidthPx / 2f
        val dotCenterX = barCenterX.coerceIn(minDotX, maxDotX)
        val charY = endRow * charHeight
        val dotCenterY = (charY + charHeight + gapPx + dotRadiusPx).coerceAtMost(maxDotY)
        val barTop = charY
        val barBottom = maxOf(dotCenterY + dotRadiusPx, charY + charHeight)
        if (kotlin.math.abs(touchPos.x - dotCenterX) <= hitRadiusPx &&
            touchPos.y in (barTop - hitRadiusPx * 0.4f)..(barBottom + hitRadiusPx * 0.6f)
        ) {
            val dx = touchPos.x - dotCenterX
            val dy = touchPos.y - dotCenterY
            endDistSq = dx * dx + dy * dy
        }
    }

    return when {
        startDistSq != null && endDistSq != null ->
            if (startDistSq <= endDistSq) HandleHit.START else HandleHit.END
        startDistSq != null -> HandleHit.START
        endDistSq != null -> HandleHit.END
        else -> HandleHit.NONE
    }
}

private fun cellIndexAtX(
    line: TerminalLine,
    x: Float,
    charWidth: Float,
): Int {
    if (line.cells.isEmpty()) return 0

    var currentX = 0f
    line.cells.forEachIndexed { index, cell ->
        val nextX = currentX + charWidth * cell.width.coerceAtLeast(1)
        if (x < nextX) return index
        currentX = nextX
    }
    return line.cells.lastIndex
}

/**
 * Return the gap index (cursor position) at the given x: 0 means before the
 * first cell, `cells.size` means after the last cell, k means the boundary
 * between cell k-1 and cell k. Used so selection handles land on character
 * gaps rather than cell centers.
 *
 * If [preferLeft] is true, a touch in the right half of a cell snaps to the
 * gap before it (used for the start handle so dragging leftward into a cell
 * still selects it); otherwise the right half snaps to the gap after it
 * (used for the end handle so dragging rightward into a cell selects it).
 */
private fun cellGapIndexAtX(
    line: TerminalLine,
    x: Float,
    charWidth: Float,
    preferLeft: Boolean,
): Int {
    if (line.cells.isEmpty()) return 0

    var currentX = 0f
    line.cells.forEachIndexed { index, cell ->
        val cellW = charWidth * cell.width.coerceAtLeast(1)
        val nextX = currentX + cellW
        if (x < nextX) {
            // Inside this cell: pick the gap on the preferred side of midpoint.
            val mid = currentX + cellW / 2
            return if (preferLeft) {
                if (x < mid) index else index + 1
            } else {
                if (x <= mid) index else index + 1
            }
        }
        currentX = nextX
    }
    return line.cells.size
}

private fun cellVisualX(
    line: TerminalLine,
    index: Int,
    charWidth: Float,
): Float {
    if (line.cells.isEmpty()) return 0f

    var x = 0f
    val lastBefore = index.coerceIn(0, line.cells.lastIndex)
    for (i in 0 until lastBefore) {
        x += charWidth * line.cells[i].width.coerceAtLeast(1)
    }
    return x
}

/**
 * Magnifying glass for text selection.
 */
@Composable
private fun MagnifyingGlass(
    position: Offset,
    availableWidth: Int,
    availableHeight: Int,
    screenState: TerminalScreenState,
    baseCharWidth: Float,
    baseCharHeight: Float,
    baseCharBaseline: Float,
    textPaint: TextPaint,
    backgroundColor: Color,
    foregroundColor: Color,
    selectionManager: SelectionManager
) {
    val magnifierSize = MAGNIFIER_SIZE_DP.dp
    val magnifierScale = MAGNIFIER_SCALE
    val density = LocalDensity.current
    val magnifierSizePx = with(density) { magnifierSize.toPx() }
    val verticalOffset = with(density) { MAGNIFIER_VERTICAL_OFFSET.toPx() }

    // Keep loupe within horizontal bounds; flip below the finger near the top edge.
    val maxX = (availableWidth - magnifierSizePx).coerceAtLeast(0f)
    val maxY = (availableHeight - magnifierSizePx).coerceAtLeast(0f)
    val aboveY = position.y - verticalOffset - magnifierSizePx
    val loupeY = if (aboveY >= 0f) {
        aboveY
    } else {
        (position.y + verticalOffset).coerceIn(0f, maxY)
    }
    val magnifierPos = Offset(
        x = (position.x - magnifierSizePx / 2f).coerceIn(0f, maxX),
        y = loupeY
    )

    Box(
        modifier = Modifier
            .offset(
                x = with(density) { magnifierPos.x.toDp() },
                y = with(density) { magnifierPos.y.toDp() }
            )
            .size(magnifierSize)
            .border(
                width = MAGNIFIER_BORDER_WIDTH,
                color = SELECTION_HIGHLIGHT_COLOR,
                shape = CircleShape
            )
            .background(
                color = backgroundColor.copy(alpha = MAGNIFIER_BACKGROUND_ALPHA),
                shape = CircleShape
            )
            .clip(CircleShape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                color = backgroundColor,
                size = size
            )

            // Center `position` exactly at (size.width / 2, size.height / 2) using origin pivot.
            val tx = size.width / 2f - position.x * magnifierScale
            val ty = size.height / 2f - position.y * magnifierScale
            translate(tx, ty) {
                scale(magnifierScale, magnifierScale, pivot = Offset.Zero) {
                    val centerRow = (position.y / baseCharHeight).toInt()
                        .coerceIn(0, (screenState.snapshot.rows - 1).coerceAtLeast(0))

                    for (rowOffset in -MAGNIFIER_ROW_RANGE..MAGNIFIER_ROW_RANGE) {
                        val row = centerRow + rowOffset
                        if (row !in 0 until screenState.snapshot.rows) continue
                        val line = screenState.getVisibleLine(row)
                        drawLine(
                            line = line,
                            row = row,
                            charWidth = baseCharWidth,
                            charHeight = baseCharHeight,
                            charBaseline = baseCharBaseline,
                            textPaint = textPaint,
                            defaultFg = foregroundColor,
                            defaultBg = backgroundColor,
                            selectionManager = selectionManager
                        )
                    }
                }
            }

            // Hairline indicator marking the exact character boundary at the center of the loupe.
            drawLine(
                color = SELECTION_HIGHLIGHT_COLOR.copy(alpha = 0.85f),
                start = Offset(size.width / 2f, size.height * 0.18f),
                end = Offset(size.width / 2f, size.height * 0.82f),
                strokeWidth = 1.5.dp.toPx()
            )
        }
    }
}

/**
 * Draw a selection handle as a thin vertical bar with a grip dot positioned
 * completely outside the selected characters so glyphs are never obscured:
 * - Start handle bar sits flush to the left (outer) side of the first selected cell,
 *   with its grip dot above the row with a clear gap.
 * - End handle bar sits flush to the right (outer) side of the last selected cell,
 *   with its grip dot below the row with a clear gap.
 * Grip dots are clamped inside the viewport bounds so handles on full-width lines
 * remain fully visible and easy to grab without triggering edge navigation gestures.
 */
private fun DrawScope.drawSelectionHandle(
    line: TerminalLine,
    row: Int,
    col: Int,
    charWidth: Float,
    charHeight: Float,
    pointingDown: Boolean,
    isEnd: Boolean,
    color: Color = Color.White,
) {
    val barWidth = SELECTION_HANDLE_WIDTH.toPx()
    val dotRadius = SELECTION_HANDLE_DOT_RADIUS.toPx()
    val gap = SELECTION_HANDLE_GAP.toPx()
    val outlinePad = SELECTION_HANDLE_OUTLINE_PAD.toPx()
    val outlineColor = Color.Black.copy(alpha = 0.55f)

    // Align the bar to the outer side of the selected text so it doesn't cover glyphs.
    val cellStartX = cellVisualX(line, col, charWidth)
    val cellWidth = charWidth * (line.cells.getOrNull(col)?.width?.coerceAtLeast(1) ?: 1)
    val edgeX = if (isEnd) cellStartX + cellWidth else cellStartX
    val barLeft = if (isEnd) {
        edgeX.coerceAtMost((size.width - barWidth).coerceAtLeast(0f))
    } else {
        (edgeX - barWidth).coerceAtLeast(0f)
    }
    val barCenterX = barLeft + barWidth / 2f

    // Keep the grip dot fully inside the viewport when the handle is at the screen edge.
    val minDotX = dotRadius + outlinePad
    val maxDotX = (size.width - dotRadius - outlinePad).coerceAtLeast(minDotX)
    val dotCenterX = barCenterX.coerceIn(minDotX, maxDotX)

    val charY = row * charHeight
    val minDotY = dotRadius + outlinePad
    val maxDotY = (size.height - dotRadius - outlinePad).coerceAtLeast(minDotY)
    val dotCenterY = if (pointingDown) {
        (charY + charHeight + gap + dotRadius).coerceAtMost(maxDotY)
    } else {
        (charY - gap - dotRadius).coerceAtLeast(minDotY)
    }

    val (barTop, barBottom) = if (pointingDown) {
        charY to maxOf(dotCenterY, charY + charHeight)
    } else {
        minOf(dotCenterY, charY) to (charY + charHeight)
    }

    // Dark outline for high contrast on light backgrounds
    val outlineBarWidth = barWidth + outlinePad * 2
    drawRoundRect(
        color = outlineColor,
        topLeft = Offset(barLeft - outlinePad, barTop - outlinePad),
        size = Size(outlineBarWidth, (barBottom - barTop) + outlinePad * 2),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(outlineBarWidth / 2, outlineBarWidth / 2),
    )
    drawCircle(
        color = outlineColor,
        radius = dotRadius + outlinePad,
        center = Offset(dotCenterX, dotCenterY),
    )

    // Foreground handle bar and grip dot
    drawRoundRect(
        color = color,
        topLeft = Offset(barLeft, barTop),
        size = Size(barWidth, barBottom - barTop),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2, barWidth / 2),
    )
    drawCircle(
        color = color,
        radius = dotRadius,
        center = Offset(dotCenterX, dotCenterY),
    )
}

/**
 * Draw the cursor with shape support (block, underline, bar).
 */
private fun DrawScope.drawCursor(
    row: Int,
    col: Int,
    charWidth: Float,
    charHeight: Float,
    foregroundColor: Color,
    cursorShape: CursorShape = CursorShape.BLOCK
) {
    val x = col * charWidth
    val y = row * charHeight

    when (cursorShape) {
        CursorShape.BLOCK -> {
            // Block cursor - full cell rectangle outline
            drawRect(
                color = foregroundColor,
                topLeft = Offset(x, y),
                size = Size(charWidth, charHeight),
                alpha = CURSOR_BLOCK_ALPHA
            )
        }

        CursorShape.UNDERLINE -> {
            // Underline cursor - line at bottom of cell
            val underlineHeight = charHeight * CURSOR_UNDERLINE_HEIGHT_RATIO
            drawRect(
                color = foregroundColor,
                topLeft = Offset(x, y + charHeight - underlineHeight),
                size = Size(charWidth, underlineHeight),
                alpha = CURSOR_LINE_ALPHA
            )
        }

        CursorShape.BAR_LEFT -> {
            // Bar cursor - vertical line at left of cell
            val barWidth = charWidth * CURSOR_BAR_WIDTH_RATIO
            drawRect(
                color = foregroundColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, charHeight),
                alpha = CURSOR_LINE_ALPHA
            )
        }
    }
}

/**
 * Background color for the compose mode overlay.
 */
private val COMPOSE_OVERLAY_BACKGROUND = Color(0xFF2E7D32).copy(alpha = 0.85f)

/**
 * Width of the compose mode cursor bar in pixels.
 */
private const val COMPOSE_CURSOR_BAR_WIDTH = 2f

/**
 * Draw the compose mode overlay at the cursor position.
 *
 * Displays the buffered text with a slide-left behavior when the buffer
 * exceeds available space. Shows an ellipsis at the left edge when text
 * is truncated.
 */
private fun DrawScope.drawComposeOverlay(
    buffer: String,
    cursorRow: Int,
    cursorCol: Int,
    totalCols: Int,
    charWidth: Float,
    charHeight: Float,
    charBaseline: Float,
    textPaint: TextPaint
) {
    val x = cursorCol * charWidth
    val y = cursorRow * charHeight
    val availableCols = totalCols - cursorCol

    // Determine displayed text with slide-left behavior
    val displayText = if (buffer.length > availableCols) {
        "\u2026" + buffer.takeLast(availableCols - 1)
    } else {
        buffer
    }

    val displayWidth = displayText.length * charWidth

    // Draw background
    drawRect(
        color = COMPOSE_OVERLAY_BACKGROUND,
        topLeft = Offset(x, y),
        size = Size(displayWidth.coerceAtLeast(charWidth), charHeight)
    )

    // Draw text
    if (displayText.isNotEmpty()) {
        val savedColor = textPaint.color
        val savedBold = textPaint.isFakeBoldText
        val savedSkew = textPaint.textSkewX
        val savedUnderline = textPaint.isUnderlineText
        val savedStrike = textPaint.isStrikeThruText

        textPaint.color = Color.White.toArgb()
        textPaint.isFakeBoldText = false
        textPaint.textSkewX = 0f
        textPaint.isUnderlineText = false
        textPaint.isStrikeThruText = false

        drawContext.canvas.nativeCanvas.drawText(
            displayText,
            x,
            y + charBaseline,
            textPaint
        )

        textPaint.color = savedColor
        textPaint.isFakeBoldText = savedBold
        textPaint.textSkewX = savedSkew
        textPaint.isUnderlineText = savedUnderline
        textPaint.isStrikeThruText = savedStrike
    }

    // Draw cursor bar at end of displayed text
    val cursorX = x + displayText.length * charWidth
    drawRect(
        color = Color.White,
        topLeft = Offset(cursorX, y),
        size = Size(COMPOSE_CURSOR_BAR_WIDTH, charHeight),
        alpha = CURSOR_LINE_ALPHA
    )
}

/**
 * Calculate pixel dimensions for a specific row/column count at a given font size.
 *
 * @param rows Number of rows
 * @param cols Number of columns
 * @param fontSize Font size in sp
 * @param typeface The typeface to use for measurement
 * @param density Screen density for sp to px conversion
 * @return Pair of (width in pixels, height in pixels)
 */
private fun calculateDimensions(
    rows: Int,
    cols: Int,
    fontSize: Float,
    typeface: Typeface,
    density: Float
): Pair<Float, Float> {
    val textPaint = TextPaint().apply {
        this.typeface = typeface
        textSize = fontSize * density
    }

    val charWidth = textPaint.measureText("M")
    val metrics = textPaint.fontMetrics
    val charHeight = metrics.descent - metrics.ascent

    val width = cols * charWidth
    val height = rows * charHeight

    return Pair(width, height)
}

/**
 * Find the optimal font size that allows the terminal to fit within the available space
 * while maintaining the exact target rows and columns.
 *
 * Uses binary search to efficiently find the largest font size that fits.
 *
 * @param targetRows Target number of rows
 * @param targetCols Target number of columns
 * @param availableWidth Available width in pixels
 * @param availableHeight Available height in pixels
 * @param minSize Minimum font size in sp
 * @param maxSize Maximum font size in sp
 * @param typeface The typeface to use for measurement
 * @param density Screen density for sp to px conversion
 * @return Optimal font size in sp
 */
private fun findOptimalFontSize(
    targetRows: Int,
    targetCols: Int,
    availableWidth: Int,
    availableHeight: Int,
    minSize: Float,
    maxSize: Float,
    typeface: Typeface,
    density: Float
): Float {
    var minSizeCurrent = minSize
    var maxSizeCurrent = maxSize

    // Binary search for optimal font size
    while (maxSizeCurrent - minSizeCurrent > FONT_SIZE_SEARCH_EPSILON) {
        val midSize = (minSizeCurrent + maxSizeCurrent) / 2f
        val (width, height) = calculateDimensions(
            rows = targetRows,
            cols = targetCols,
            fontSize = midSize,
            typeface = typeface,
            density = density
        )

        if (width <= availableWidth && height <= availableHeight) {
            // This size fits, try larger
            minSizeCurrent = midSize
        } else {
            // This size doesn't fit, try smaller
            maxSizeCurrent = midSize
        }
    }

    // Return the largest size that fits
    return minSizeCurrent.coerceIn(minSize, maxSize)
}

private fun charsPerDimension(pixels: Int, charPixels: Float) =
    (pixels / charPixels).toInt().coerceAtLeast(1)

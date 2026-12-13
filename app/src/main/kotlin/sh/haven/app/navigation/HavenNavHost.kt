package com.hension.havenx.navigation
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import sh.haven.core.data.preferences.UserPreferencesRepository
import sh.haven.core.data.update.AppUpdateManager
import sh.haven.feature.connections.ConnectionsScreen
import sh.haven.feature.keys.KeysScreen
import sh.haven.feature.settings.SettingsScreen
import sh.haven.feature.sftp.SftpScreen
import sh.haven.feature.terminal.TerminalScreen
import kotlin.math.abs

@Composable
fun HavenNavHost(
    preferencesRepository: UserPreferencesRepository,
    appUpdateManager: AppUpdateManager,
) {
    val context = LocalContext.current
    val currentVersionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
    val autoCheckUpdates by preferencesRepository.autoCheckUpdates
        .collectAsState(initial = null)
    val updateState by appUpdateManager.updateState.collectAsState()
    val hasUpdateBadge = updateState is AppUpdateManager.UpdateState.Available

    LaunchedEffect(autoCheckUpdates, currentVersionName) {
        if (autoCheckUpdates == true && currentVersionName.isNotEmpty()) {
            appUpdateManager.checkOnStartupIfNeeded(currentVersionName)
        }
    }

    val screens = Screen.entries
    val pagerState = rememberPagerState { screens.size }
    val coroutineScope = rememberCoroutineScope()
    val pageAlpha = remember { Animatable(1f) }

    fun navigateToPage(targetIndex: Int) {
        if (targetIndex == pagerState.currentPage && !pagerState.isScrollInProgress) return
        coroutineScope.launch {
            if (abs(targetIndex - pagerState.currentPage) > 1) {
                // Non-adjacent switch: jump directly with a subtle fade-in instead of
                // flashing across intermediate tabs and triggering their effects.
                pageAlpha.snapTo(0.85f)
                pagerState.scrollToPage(targetIndex)
                pageAlpha.animateTo(1f, animationSpec = tween(160, easing = FastOutSlowInEasing))
            } else {
                // Adjacent switch: crisp smooth slide.
                pagerState.animateScrollToPage(
                    page = targetIndex,
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    // Profile ID to focus when navigating to terminal
    var pendingTerminalProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    // Profile ID for opening a new session (new tab) on an existing connection
    var pendingNewSessionProfileId by rememberSaveable { mutableStateOf<String?>(null) }

    // VNC auto-connect params
    var pendingVncHost by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingVncPort by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingVncPassword by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingVncSshForward by rememberSaveable { mutableStateOf(false) }
    var pendingVncSshSessionId by rememberSaveable { mutableStateOf<String?>(null) }

    // SMB auto-connect params
    var pendingSmbProfileId by rememberSaveable { mutableStateOf<String?>(null) }

    // RDP auto-connect params
    var pendingRdpHost by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRdpPort by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingRdpUsername by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRdpPassword by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRdpDomain by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRdpSshForward by rememberSaveable { mutableStateOf(false) }
    var pendingRdpSshSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRdpSshProfileId by rememberSaveable { mutableStateOf<String?>(null) }

    // Disable pager swipe while terminal text selection is active
    var terminalSelectionActive by remember { mutableStateOf(false) }

    // Desktop fullscreen hides bottom nav and system bars
    var desktopFullscreen by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.ime),
        bottomBar = {
            if (!desktopFullscreen) {
                Column {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                    NavigationBar(tonalElevation = 2.dp) {
                        screens.forEachIndexed { index, screen ->
                            val label = stringResource(screen.labelRes)
                            val selected = pagerState.targetPage == index
                            NavigationBarItem(
                                icon = {
                                    val iconContent: @Composable () -> Unit = {
                                        Icon(
                                            imageVector = if (selected) screen.icon else screen.unselectedIcon,
                                            contentDescription = label,
                                        )
                                    }
                                    if (screen == Screen.Settings && hasUpdateBadge) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = MaterialTheme.colorScheme.error)
                                            },
                                        ) {
                                            iconContent()
                                        }
                                    } else {
                                        iconContent()
                                    }
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                },
                                selected = selected,
                                onClick = { navigateToPage(index) },
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            userScrollEnabled = pagerState.currentPage != Screen.Terminal.ordinal,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .graphicsLayer { alpha = pageAlpha.value },
        ) { page ->
            when (screens[page]) {
                Screen.Connections -> ConnectionsScreen(
                    onNavigateToTerminal = { profileId ->
                        pendingTerminalProfileId = profileId
                        navigateToPage(Screen.Terminal.ordinal)
                    },
                    onNavigateToNewSession = { profileId ->
                        pendingNewSessionProfileId = profileId
                        navigateToPage(Screen.Terminal.ordinal)
                    },
                    onNavigateToVnc = { host, port, password ->
                        pendingVncHost = host
                        pendingVncPort = port
                        pendingVncPassword = password
                        pendingVncSshForward = false
                        pendingVncSshSessionId = null
                        navigateToPage(Screen.Desktop.ordinal)
                    },
                    onNavigateToRdp = { host, port, username, password, domain, sshForward, sshProfileId, sshSessionId ->
                        pendingRdpHost = host
                        pendingRdpPort = port
                        pendingRdpUsername = username
                        pendingRdpPassword = password
                        pendingRdpDomain = domain
                        pendingRdpSshForward = sshForward
                        pendingRdpSshProfileId = sshProfileId
                        pendingRdpSshSessionId = sshSessionId
                        navigateToPage(Screen.Desktop.ordinal)
                    },
                    onNavigateToSmb = { profileId ->
                        pendingSmbProfileId = profileId
                        navigateToPage(Screen.Sftp.ordinal)
                    },
                )
                Screen.Terminal -> {
                    val terminalFontSize by preferencesRepository.terminalFontSize
                        .collectAsState(initial = UserPreferencesRepository.DEFAULT_FONT_SIZE)
                    val toolbarLayout by preferencesRepository.toolbarLayout
                        .collectAsState(initial = sh.haven.core.data.preferences.ToolbarLayout.DEFAULT)
                    TerminalScreen(
                        navigateToProfileId = pendingTerminalProfileId,
                        newSessionProfileId = pendingNewSessionProfileId,
                        isActive = pagerState.settledPage == Screen.Terminal.ordinal,
                        fontSize = terminalFontSize,
                        toolbarLayout = toolbarLayout,
                        onNavigateToConnections = {
                            navigateToPage(Screen.Connections.ordinal)
                        },
                        onNavigateToVnc = { host, port, password, sshForward, sshSessionId ->
                            pendingVncHost = host
                            pendingVncPort = port
                            pendingVncPassword = password
                            pendingVncSshForward = sshForward
                            pendingVncSshSessionId = sshSessionId
                            navigateToPage(Screen.Desktop.ordinal)
                        },
                        onSelectionActiveChanged = { terminalSelectionActive = it },
                        terminalModifier = if (terminalSelectionActive) Modifier
                            else Modifier.pagerSwipeOverride(pagerState, coroutineScope),
                    )
                    LaunchedEffect(pendingTerminalProfileId) {
                        if (pendingTerminalProfileId != null) {
                            pendingTerminalProfileId = null
                        }
                    }
                    LaunchedEffect(pendingNewSessionProfileId) {
                        if (pendingNewSessionProfileId != null) {
                            pendingNewSessionProfileId = null
                        }
                    }
                }
                Screen.Desktop -> {
                    val toolbarLayout by preferencesRepository.toolbarLayout
                        .collectAsState(initial = sh.haven.core.data.preferences.ToolbarLayout.DEFAULT)
                    val consumePending = {
                        pendingVncHost = null
                        pendingVncPort = null
                        pendingVncPassword = null
                        pendingVncSshForward = false
                        pendingVncSshSessionId = null
                        pendingRdpHost = null
                        pendingRdpPort = null
                        pendingRdpUsername = null
                        pendingRdpPassword = null
                        pendingRdpDomain = null
                        pendingRdpSshForward = false
                        pendingRdpSshSessionId = null
                        pendingRdpSshProfileId = null
                    }
                    DesktopScreen(
                        isActive = pagerState.settledPage == Screen.Desktop.ordinal,
                        pendingVncHost = pendingVncHost,
                        pendingVncPort = pendingVncPort,
                        pendingVncPassword = pendingVncPassword,
                        pendingVncSshForward = pendingVncSshForward,
                        pendingVncSshSessionId = pendingVncSshSessionId,
                        pendingRdpHost = pendingRdpHost,
                        pendingRdpPort = pendingRdpPort,
                        pendingRdpUsername = pendingRdpUsername,
                        pendingRdpPassword = pendingRdpPassword,
                        pendingRdpDomain = pendingRdpDomain,
                        pendingRdpSshForward = pendingRdpSshForward,
                        pendingRdpSshSessionId = pendingRdpSshSessionId,
                        pendingRdpSshProfileId = pendingRdpSshProfileId,
                        toolbarLayout = toolbarLayout,
                        onPendingConsumed = consumePending,
                        onFullscreenChanged = { desktopFullscreen = it },
                    )
                }
                Screen.Sftp -> {
                    SftpScreen(
                        pendingSmbProfileId = pendingSmbProfileId,
                        isActive = pagerState.settledPage == Screen.Sftp.ordinal,
                    )
                    LaunchedEffect(pendingSmbProfileId) {
                        if (pendingSmbProfileId != null) {
                            pendingSmbProfileId = null
                        }
                    }
                }
                Screen.Keys -> KeysScreen()
                Screen.Settings -> SettingsScreen()
            }
        }
    }
}

/**
 * Intercepts horizontal drag gestures at [PointerEventPass.Initial] (before children)
 * and forwards them to the [PagerState]. Vertical drags and taps pass through to children.
 */
private fun Modifier.pagerSwipeOverride(
    pagerState: PagerState,
    scope: CoroutineScope,
): Modifier = pointerInput(pagerState) {
    val touchSlopPx = viewConfiguration.touchSlop
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var totalX = 0f
        var totalY = 0f
        var decided = false
        var isHorizontal = false

        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull() ?: break
            val delta = change.positionChange()
            totalX += delta.x
            totalY += delta.y

            if (!decided && totalX * totalX + totalY * totalY > touchSlopPx * touchSlopPx) {
                decided = true
                isHorizontal = abs(totalX) > abs(totalY)
            }

            if (isHorizontal) {
                change.consume()
                pagerState.dispatchRawDelta(-delta.x)
            }
        } while (change.pressed)

        if (isHorizontal) {
            val threshold = size.width / 4
            val target = when {
                totalX < -threshold -> pagerState.currentPage + 1
                totalX > threshold -> pagerState.currentPage - 1
                else -> pagerState.currentPage
            }.coerceIn(0, pagerState.pageCount - 1)
            scope.launch {
                pagerState.animateScrollToPage(
                    page = target,
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                )
            }
        }
    }
}

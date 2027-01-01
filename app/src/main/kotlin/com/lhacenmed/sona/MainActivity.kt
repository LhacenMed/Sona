package com.lhacenmed.sona

import android.content.Intent
import android.content.res.Resources
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.window.SplashScreenView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.content.res.use
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.lhacenmed.sona.core.common.entry.AppEntry
import com.lhacenmed.sona.core.common.lifecycle.AppOpening
import com.lhacenmed.sona.core.common.network.NetworkBanner
import com.lhacenmed.sona.core.common.network.NetworkMonitor
import com.lhacenmed.sona.core.common.permission.AppPermission
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.datastore.LibraryTab
import com.lhacenmed.sona.core.datastore.OnboardingSettings
import com.lhacenmed.sona.core.designsystem.MAX_FIRST_FRAME_HOLD_MILLIS
import com.lhacenmed.sona.core.designsystem.SonaActivity
import com.lhacenmed.sona.core.designsystem.component.LaunchEntrance
import com.lhacenmed.sona.core.designsystem.component.LaunchEntranceHost
import com.lhacenmed.sona.core.designsystem.component.LocalPlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.NetworkStatusHost
import com.lhacenmed.sona.core.designsystem.component.PlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.tip.WindowTips
import com.lhacenmed.sona.core.designsystem.theme.AppCoverStyle
import com.lhacenmed.sona.core.designsystem.theme.AppFastScrollTouchArea
import com.lhacenmed.sona.core.designsystem.theme.AppTheme
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.model.ThemeMode
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.stack.CoverableLayer
import com.lhacenmed.sona.core.navigation.stack.Layer
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.core.navigation.stack.ScreenStackHost
import com.lhacenmed.sona.core.navigation.stack.rememberTopNavigator
import com.lhacenmed.sona.feature.download.DownloadScreen
import com.lhacenmed.sona.feature.download.linkIn
import com.lhacenmed.sona.feature.library.ChannelDetailScreen
import com.lhacenmed.sona.feature.library.LibraryTabRequest
import com.lhacenmed.sona.feature.library.PlayingList
import com.lhacenmed.sona.feature.library.cleanup.CleanUpScreen
import com.lhacenmed.sona.feature.library.playingListOf
import com.lhacenmed.sona.feature.onboarding.OnboardingScreen
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.feature.scanner.MediaScanner
import com.lhacenmed.sona.feature.settings.StorageSetting
import com.lhacenmed.sona.feature.settings.backup.BackupScreen
import com.lhacenmed.sona.feature.settings.updates.UpdatesScreen
import com.lhacenmed.sona.feature.tageditor.autotag.AutoTagScreen
import com.lhacenmed.sona.feature.video.VideoHost
import com.lhacenmed.sona.feature.video.VideoPlayerLayer
import com.lhacenmed.sona.feature.video.VideoPlayerWindow
import com.lhacenmed.sona.feature.video.openVideoWindow
import com.lhacenmed.sona.player.SonaPlayer
import com.lhacenmed.sona.prompts.SonaAppPrompts
import com.lhacenmed.sona.prompts.StorageAccessPrompt
import com.lhacenmed.sona.shortcut.QuickPlayShortcut
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@AndroidEntryPoint
class MainActivity : SonaActivity() {

    @Inject
    lateinit var mediaScanner: MediaScanner

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var appTheme: AppTheme

    @Inject
    lateinit var appCoverStyle: AppCoverStyle

    @Inject
    lateinit var appFastScrollTouchArea: AppFastScrollTouchArea

    @Inject
    lateinit var appPrompts: SonaAppPrompts

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var onboardingSettings: OnboardingSettings

    /** The screens open over the library. */
    private val screens: ScreenStack by viewModels()

    /** The video player over them. */
    private val video: VideoPlayerWindow by viewModels()

    /** How high the player reaches up over the screens, for the floating video to stand clear of it. */
    private var playerHeight by mutableStateOf<PlayerSheetHeight?>(null)

    override val showsPrivateContent: Boolean get() = screens.isPrivate || video.isPrivate

    /** The library's tab a tap on the player from outside the app opened it on - see [arriveAtPlaying]. */
    private var playingTab by mutableStateOf<LibraryTab?>(null)

    /** The library's tab last asked for from the player - see [openLibraryTab]. */
    private var tabRequest by mutableStateOf<LibraryTabRequest?>(null)

    private val launchPermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    /** Whether the device's files could be read when the activity was last in front - see [onResume]. */
    private var hadStorageAccess = false

    /** Whether the first-launch setup is on screen in place of the library - until it is done. */
    private var isOnboarding by mutableStateOf(false)

    /** The library's entrance as it first shows - from the launch screen, or from the setup's last step - or none. */
    private var entrance by mutableStateOf<LaunchEntrance?>(null)

    /** The setup's entrance - from the launch screen, where the app opened on the setup - or none. */
    private var setupEntrance by mutableStateOf<LaunchEntrance?>(null)

    /** Whether the library is being built beneath the setup, as the setup ends - see [OnboardingScreen]. */
    private var isLibraryUnderSetup by mutableStateOf(false)

    /** Whether the setup has handed its shape to the library's entrance - gone from sight, if not yet taken apart. */
    private var isSetupHandedOver by mutableStateOf(false)

    /** Whether Android's launch screen has handed its icon over - see [handOffSplash]. */
    private var isSplashHandedOff = false

    /** When the app was opened, and its launch screen shown: as the process started, or now, in one running already. */
    private val openedAt = if (AppOpening.isUnderWay) Process.getStartElapsedRealtime() else SystemClock.elapsedRealtime()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // As the window becomes with the first video shown in it, the picture lying behind it: from the start, so it is not
        // made again, black for a moment, just then.
        window.setFormat(PixelFormat.TRANSLUCENT)

        // Only as the activity is first created: one recreated after a rotation or a process death
        // still carries the intent it was opened with, and must not go there a second time.
        val entry = if (savedInstanceState == null) AppEntry.of(intent) else null
        isOnboarding = onboardingSettings.progress.value != null
        // Before the first composition, so the player is drawn open from the first frame there is. A queue
        // not known in time is arrived at all the same when it is, over the library by then on screen.
        val opening = lifecycleScope.launch {
            if (entry == AppEntry.NOW_PLAYING) {
                withTimeoutOrNull(MAX_FIRST_FRAME_HOLD_MILLIS.milliseconds) { arriveAtPlaying().join() }
            } else {
                if (savedInstanceState == null) arriveAtScreenOf(intent, entry)
            }
            showContent()
        }
        // The launch screen's mark flies to its place as the app is opened from its icon - the library's bar, or the
        // setup's shape. Not on a recreation, nor where a tap opens something over the library.
        val splashEntrance = LaunchEntrance.fromSplash().takeIf { savedInstanceState == null && entry == null }
        if (isOnboarding) setupEntrance = splashEntrance else entrance = splashEntrance
        if (splashEntrance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) handOffSplash(splashEntrance)
        endOpening(splashEntrance)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) keepSplashScreenInThemeMode()

        // The first frame is held until the library is in memory and the theme is worked out, so the first thing the
        // user sees is a populated list in their own font and colours, rather than an empty one in the defaults that
        // fills in and restyles itself a moment later. On Android 12+ the launch screen stays up meanwhile.
        holdFirstFrameUntil(
            awaitReady = {
                libraryRepository.isReady.first { it }
                appTheme.awaitReady()
                opening.join()
                // The launch screen is left with its icon still, as the copy of it beneath is.
                if (splashEntrance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) delay(splashIconLeft())
            },
            onReleased = {
                when {
                    splashEntrance == null -> Unit
                    // Before Android 12 there is no launch screen: the mark starts in the middle as the first frame shows.
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> splashEntrance.flyFromCentre()
                    // A start Android showed no launch screen for never hands its icon over: once the first frame is
                    // drawn and a while has passed with nothing handed over, the mark starts without it.
                    else -> afterFirstDraw {
                        lifecycleScope.launch {
                            delay(SPLASH_HAND_OFF_WAIT_MILLIS.milliseconds)
                            if (!isSplashHandedOff) splashEntrance.fly()
                        }
                    }
                }
            },
        )

        // Every launch asks, in one dialog, for whatever the app is hardly usable without and has not
        // been granted. Android stops showing it for a permission the user keeps declining, so this
        // never nags; Settings > Permissions is where such a permission is granted after that. Not on
        // a recreation, which would stack a second dialog over the first. Access Android grants only
        // from its settings is asked for by StorageAccessPrompt instead, which says why first. The setup
        // asks for each itself, saying why, so not while it is on screen.
        if (savedInstanceState == null && !isOnboarding) {
            val missingPermissions = AppPermission.needed
                .filter { it.isAskedAtLaunch && !it.isGranted(this) }
                .mapNotNull { it.runtimePermission }
            if (missingPermissions.isNotEmpty()) launchPermissionsLauncher.launch(missingPermissions.toTypedArray())
        }

        // Only as the activity is first created: one recreated after a rotation or a process death
        // still carries the intent it was opened with, and must not play a second time.
        if (savedInstanceState == null && intent.action == QuickPlayShortcut.ACTION) {
            playbackController.quickPlay()
        }
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        AppOpening.onTouched()
    }

    /**
     * Scans as the activity opens with access to the device's files, and again the moment it comes back
     * with access it did not have - granted in Android's dialog, or on its settings page.
     */
    override fun onResume() {
        super.onResume()
        val hasStorageAccess = AppPermission.STORAGE.isGranted(this)
        // Fire-and-forget on the application scope: a scan is process-wide work, and tying it
        // to this activity meant every configuration change restarted it from the beginning.
        // It also no longer blocks anything - the library on screen comes from the database,
        // and the scan only reconciles what changed since last time (usually nothing). Held while the app
        // opens, so what it changes is not re-sorted and redrawn under the launch's frames or the first tap's.
        if (hasStorageAccess && !hadStorageAccess) {
            lifecycleScope.launch {
                AppOpening.awaitOver()
                mediaScanner.requestScan()
            }
        }
        hadStorageAccess = hasStorageAccess
    }

    /**
     * Takes the mark over from Android's launch screen: the app's first frame is the launch screen drawn again - its background, and
     * the mark still, exactly where the icon's cookie is and in its colours - and the mark is set flying once the launch screen is gone.
     *
     * Android hands the launch screen itself over too, as a view laid over the app's. Its icon is a surface of its own, though, which
     * only arrives with the app's next frame, while Android takes its own launch screen away at once: for as long as that frame took,
     * there was no mark at all. So that view is gone before it is laid out, which is when it would take the icon from Android's own,
     * and what shows from the moment Android's goes is the copy.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun handOffSplash(entrance: LaunchEntrance) {
        val splashTheme = ContextThemeWrapper(this, splashStyle(appTheme.config.value.mode, appTheme.config.value.pureBlack) ?: R.style.Theme_Sona)
        entrance.holdInCentre(
            // Drawn at the size Android gives an icon without a background.
            side = SPLASH_ICON_SIZE_DP * resources.displayMetrics.density * SPLASH_MARK_FRACTION,
            cookieColor = Color(MaterialColors.getColor(splashTheme, com.google.android.material.R.attr.colorPrimaryContainer, 0)),
            noteColor = Color(MaterialColors.getColor(splashTheme, com.google.android.material.R.attr.colorOnPrimaryContainer, 0)),
            backdropColor = splashTheme.obtainStyledAttributes(intArrayOf(android.R.attr.windowSplashScreenBackground)).use { Color(it.getColor(0, 0)) },
        )
        (window.decorView as ViewGroup).setOnHierarchyChangeListener(
            object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View, child: View) {
                    if (child is SplashScreenView) child.visibility = View.GONE
                }

                override fun onChildViewRemoved(parent: View, child: View) = Unit
            },
        )
        splashScreen.setOnExitAnimationListener { splash ->
            isSplashHandedOff = true
            splash.remove()
            entrance.fly()
        }
    }

    /** How long the launch screen's icon still moves. */
    private fun splashIconLeft(): Duration = (openedAt + SPLASH_ICON_MILLIS - SystemClock.elapsedRealtime()).milliseconds

    /** Lets what waits for the app to open go on - see [AppOpening] - once [entrance] is over, or the first frame drawn where there is none. */
    private fun endOpening(entrance: LaunchEntrance?) {
        if (entrance == null) return afterFirstDraw { AppOpening.end() }
        lifecycleScope.launch {
            entrance.awaitSettled()
            AppOpening.end()
        }
    }

    /** Runs [action] once, after the window next draws. */
    private fun afterFirstDraw(action: () -> Unit) {
        val decor = window.decorView
        var hasDrawn = false
        decor.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (hasDrawn) return
                hasDrawn = true
                // A draw listener cannot remove itself while the window draws.
                decor.post {
                    decor.viewTreeObserver.removeOnDrawListener(this)
                    action()
                }
            }
        })
    }

    /**
     * Keeps Android's launch screen light or dark as the app is, where the app is set to one whatever the system is:
     * Android reads it as the app is next opened, before any of the app runs.
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun keepSplashScreenInThemeMode() = lifecycleScope.launch {
        appTheme.config.map { it.mode to it.pureBlack }.distinctUntilChanged().collect { (mode, pureBlack) ->
            splashScreen.setSplashScreenTheme(splashStyle(mode, pureBlack) ?: Resources.ID_NULL)
        }
    }

    /** What the launch screen is drawn in with the app set to [mode] - null where it follows the system, in the app's own theme. */
    private fun splashStyle(mode: ThemeMode, pureBlack: Boolean): Int? = when (mode) {
        ThemeMode.SYSTEM -> null
        ThemeMode.LIGHT -> R.style.Theme_Sona_Splash_Light
        ThemeMode.DARK -> if (pureBlack) R.style.Theme_Sona_Splash_Black else R.style.Theme_Sona_Splash_Dark
    }

    private fun showContent() {
        setSonaContent {
            val themeConfig by appTheme.config.collectAsStateWithLifecycle()
            val coverStyle by appCoverStyle.style.collectAsStateWithLifecycle()
            val fastScrollTouchArea by appFastScrollTouchArea.touchArea.collectAsStateWithLifecycle()
            val networkBanner by networkMonitor.banner.collectAsStateWithLifecycle()

            SonaTheme(
                config = themeConfig,
                coverStyle = coverStyle,
                fastScrollTouchArea = fastScrollTouchArea,
            ) {
                val shownVideo = video.shown
                CoverableLayer(isCovered = shownVideo.coversScreens, isHidden = { shownVideo.hidesScreens }, back = shownVideo.back) {
                    CompositionLocalProvider(LocalNavigator provides rememberTopNavigator(screens)) {
                        AppUnderVideo(networkBanner)
                    }
                }
                VideoPlayerLayer(
                    window = video,
                    stack = screens,
                    themeConfig = themeConfig,
                    host = VideoHost.APP,
                    floor = { playerHeight?.restingValue ?: 0.dp },
                    onGoToChannel = { navigator, name -> navigator.go(ChannelDetailScreen(name)) },
                    openOwnWindow = { openVideoWindow(it) },
                )
            }
        }
    }

    /** The library, the screens over it, the player over them all and what is asked over that - and the first-launch setup. */
    @Composable
    private fun AppUnderVideo(networkBanner: NetworkBanner) {
        Box(modifier = Modifier.fillMaxSize()) {
            // The library - built beneath the setup from the moment it starts to end, so it is ready by the time
            // the setup's shape, as the mark, flies to it, and nothing is left to build as it does.
            if (!isOnboarding || isLibraryUnderSetup) {
                LaunchEntranceHost(entrance) {
                    NetworkStatusHost(networkBanner) {
                        WindowTips(coach = { if (!isOnboarding) appPrompts.Tips() }) {
                            SonaPlayer(screens, onOpenLibraryTab = ::openLibraryTab) { layer ->
                                val height = LocalPlayerSheetHeight.current
                                SideEffect { playerHeight = height }
                                ScreenStackHost(screens, modifier = layer.screens, player = layer.player, playerOpen = layer.open) {
                                    AppShell(playingTab = playingTab, tabRequest = tabRequest)
                                }
                            }
                        }
                        // Nothing asks anything while the setup is still on screen above.
                        if (!isOnboarding) {
                            appPrompts.Content()
                            StorageAccessPrompt()
                        }
                    }
                }
            }
            if (isOnboarding) {
                // Once handed over, kept - unseen, and touched through to nothing - until the library has arrived,
                // so taking it apart costs none of the entrance's frames.
                Box(modifier = if (isSetupHandedOver) Modifier.fillMaxSize().graphicsLayer { alpha = 0f }.blockingTouches() else Modifier) {
                    LaunchEntranceHost(setupEntrance) {
                        OnboardingScreen(
                            onEndInSight = {
                                if (!isLibraryUnderSetup) {
                                    entrance = LaunchEntrance.fromSetup()
                                    isLibraryUnderSetup = true
                                }
                            },
                            onFinished = { markBounds, cookieColor, noteColor ->
                                val libraryEntrance = entrance
                                libraryEntrance?.holdAt(markBounds, cookieColor, noteColor)
                                libraryEntrance?.fly()
                                isSetupHandedOver = true
                                lifecycleScope.launch {
                                    libraryEntrance?.awaitSettled()
                                    isOnboarding = false
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    /** A notification, tapped while the app is already open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        arriveAtScreenOf(intent, AppEntry.of(intent))
    }

    private fun openLibraryTab(tab: LibraryTab) {
        screens.closeAll()
        tabRequest = LibraryTabRequest(tab)
    }

    /**
     * Opens the list the queue plays from - its own screen, or the library's tab - at its playing row, the full
     * player over it. Read once the queue and the tracks are known, so a process the tap started opens the list the
     * restored queue plays from, and the player can draw its track at once.
     */
    private fun arriveAtPlaying() = lifecycleScope.launch {
        libraryRepository.loadedTracksById.first { it != null }
        val playback = playbackController.playbackState.first { it.isReady }
        if (!playback.opensNowPlaying) return@launch
        when (val list = playingListOf(playback.parent)) {
            is PlayingList.OnScreen -> screens.arriveAt(list.screen, atPlaying = true)
            is PlayingList.OnTab -> {
                playingTab = list.tab
                screens.call(Layer.PLAYER)
            }
        }
    }

    /** Opens the screen [entry] names, where it names one - the download screen on the link shared, where one was. */
    private fun arriveAtScreenOf(intent: Intent, entry: AppEntry?) {
        val sharedLink = linkIn(intent.getStringExtra(Intent.EXTRA_TEXT))
        val screen = when (entry) {
            AppEntry.UPDATES -> UpdatesScreen
            AppEntry.BACKUP -> BackupScreen
            AppEntry.STORAGE -> StorageSetting
            AppEntry.AUTO_TAG -> AutoTagScreen()
            AppEntry.DOWNLOADS -> DownloadScreen(sharedLink, AppEntry.itemOf(intent))
            AppEntry.CLEAN_UP -> CleanUpScreen
            AppEntry.NOW_PLAYING, AppEntry.AS_LEFT, null -> return
        }
        screens.arriveAt(screen)
    }
}

/** How big Android draws a launch screen's icon that has no background of its own, in dp: its splash screen guidelines' 288. */
private const val SPLASH_ICON_SIZE_DP = 288f

/** The mark's share of the launch screen's icon: 202 of its 432 units - see `ic_splash_anim`. */
private const val SPLASH_MARK_FRACTION = 202f / 432f

/**
 * How long after the app is opened the launch screen's icon is still: the second it moves for - see `ic_splash_anim` - and what Android
 * takes to show it.
 */
private const val SPLASH_ICON_MILLIS = 1_150L

/** How long after the first frame is drawn the launch screen has to hand its icon over before the mark starts without it. */
private const val SPLASH_HAND_OFF_WAIT_MILLIS = 500L

/** Takes every touch, so nothing beneath - or within - is reached. */
private fun Modifier.blockingTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
    }
}

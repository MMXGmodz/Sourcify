/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.ui.player

import com.metrolist.music.lyrics.rememberTranslatedSongTitle
import androidx.lifecycle.repeatOnLifecycle

import androidx.activity.compose.BackHandler
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Player.STATE_ENDED
import androidx.navigation.NavController
import androidx.palette.graphics.Palette
import com.metrolist.music.LocalNavController
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalDownloadUtil
import com.metrolist.music.LocalListenTogetherManager
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.constants.CropAlbumArtKey
import com.metrolist.music.constants.DarkModeKey
import com.metrolist.music.constants.HidePlayerThumbnailKey
import com.metrolist.music.constants.HideStatusBarOnFullscreenKey
import com.metrolist.music.constants.KeepScreenOn
import com.metrolist.music.constants.CanvasEnabledKey
import com.metrolist.music.constants.AutomaticCanvasKey
import com.metrolist.music.utils.CanvasVideoSource
import com.metrolist.music.utils.rememberAutomaticCanvas
import com.metrolist.music.utils.rememberCanvasSelection
import com.metrolist.music.utils.rememberSelectedCanvas
import com.metrolist.music.constants.PlayerBackgroundStyle
import com.metrolist.music.constants.PlayerBackgroundStyleKey
import com.metrolist.music.constants.PlayerButtonsStyle
import com.metrolist.music.constants.PlayerButtonsStyleKey
import com.metrolist.music.constants.PlayerHorizontalPadding
import com.metrolist.music.constants.QueuePeekHeight
import com.metrolist.music.constants.SleepTimerDefaultKey
import com.metrolist.music.constants.SleepTimerFadeOutKey
import com.metrolist.music.constants.SleepTimerStopAfterCurrentSongKey
import com.metrolist.music.constants.SliderStyle
import com.metrolist.music.constants.LandscapeShowCoverKey
import com.metrolist.music.constants.SliderStyleKey
import com.metrolist.music.constants.SquigglySliderKey
import com.metrolist.music.constants.ThumbnailCornerRadius
import com.metrolist.music.constants.UseNewPlayerDesignKey
import com.metrolist.music.db.entities.LyricsEntity
import com.metrolist.music.lyrics.saveFetchedLyricsIfMissing
import com.metrolist.music.extensions.metadata
import com.metrolist.music.extensions.togglePlayPause
import com.metrolist.music.extensions.toggleRepeatMode
import com.metrolist.music.listentogether.RoomRole
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.BottomSheet
import com.metrolist.music.ui.component.BottomSheetState
import com.metrolist.music.ui.component.LocalBottomSheetPageState
import com.metrolist.music.ui.component.ExpandableBottomSheet
import com.metrolist.music.ui.component.LocalMenuState
import com.metrolist.music.ui.component.Lyrics
import com.metrolist.music.ui.component.PlayerSliderTrack
import com.metrolist.music.ui.component.ResizableIconButton
import com.metrolist.music.ui.component.SquigglySlider
import com.metrolist.music.ui.component.WavySlider
import com.metrolist.music.ui.menu.PlayerMenu
import com.metrolist.music.ui.screens.settings.DarkMode
import com.metrolist.music.ui.theme.PlayerColorExtractor
import com.metrolist.music.ui.theme.PlayerSliderColors
import com.metrolist.music.ui.utils.ShowMediaInfo
import com.metrolist.music.ui.utils.ShowOffsetDialog
import com.metrolist.music.utils.dataStore
import com.metrolist.music.utils.makeTimeString
import com.metrolist.music.soundcloud.TimedSoundCloudComment
import com.metrolist.music.soundcloud.isSoundCloudId
import com.metrolist.music.utils.rememberEnumPreference
import com.metrolist.music.utils.rememberPreference
import com.metrolist.music.utils.safeDataStoreEdit
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt
import com.metrolist.music.ui.component.Icon as MIcon


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetPlayer(
    state: BottomSheetState,
    navController: NavController,
    modifier: Modifier = Modifier,
    pureBlack: Boolean,
) {
    val context = LocalContext.current
    val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val menuState = LocalMenuState.current
    val sleepTimerDefaultSetTemplate = stringResource(R.string.sleep_timer_default_set)
    val copiedTitleStr = stringResource(R.string.copied_title)
    val copiedArtistStr = stringResource(R.string.copied_artist)
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val lyricsAvailable = mediaMetadata?.let { EnsureSongLyrics(it) }
    val playbackShuffle by playerConnection.shuffleModeEnabled.collectAsStateWithLifecycle()
    val playerScrollState = rememberScrollState()
    var canvasFullscreen by rememberSaveable(mediaMetadata?.id) { mutableStateOf(false) }
    var showPlayerSettings by rememberSaveable { mutableStateOf(false) }

    val musicVideoState by playerConnection.service.musicVideoState.collectAsStateWithLifecycle()
    val musicVideoRequested = musicVideoState.currentSongId == mediaMetadata?.id &&
        musicVideoState.requested

    val automaticCanvasEnabled by rememberPreference(AutomaticCanvasKey, true)
    val editedCanvas = com.metrolist.music.utils.rememberSongEditCanvas(mediaMetadata?.id)
    val canvasSelection = com.metrolist.music.utils.rememberPlaybackCanvasSelection(mediaMetadata?.id, automaticCanvasEnabled)
    val canvasGlobalEnabled by rememberPreference(CanvasEnabledKey, true)
    val canvasEnabled = canvasGlobalEnabled && com.metrolist.music.utils.rememberCanvasEnabled(mediaMetadata?.id) && !musicVideoRequested
    val automaticCanvas = rememberAutomaticCanvas(
        mediaMetadata,
        canvasEnabled && state.isExpanded && automaticCanvasEnabled && canvasSelection == null && editedCanvas == null,
    )
    val selectedCanvas = rememberSelectedCanvas(canvasSelection, canvasEnabled && state.isExpanded && editedCanvas == null)
    val canvasSource = editedCanvas?.takeUnless { it.isImage }?.let { CanvasVideoSource(it.uri) }
        ?: if (editedCanvas == null) { if (canvasSelection != null) selectedCanvas else automaticCanvas } else null
    var canvasFailed by remember(mediaMetadata?.id, canvasSource, editedCanvas) { mutableStateOf(false) }
    var canvasAttempt by remember(canvasSource) { mutableStateOf(0) }
    val songColor = com.metrolist.music.ui.theme.LocalSongColor.current
    val editedSongColor = com.metrolist.music.utils.rememberSongEditColor(mediaMetadata?.id)
    val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
    val canvasViewport = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val canvasInView by remember(portrait, canvasViewport) { derivedStateOf { !portrait || playerScrollState.value < canvasViewport } }
    val showCanvas = canvasEnabled && (canvasSource != null || editedCanvas?.isImage == true) && !canvasFailed && state.isExpanded
    val landscapePlayer = !portrait && !showCanvas
    val landscapeShowCover by rememberPreference(LandscapeShowCoverKey, true)
    val landscapeBackground = rememberLandscapeBackground(mediaMetadata, landscapePlayer && state.isExpanded && !musicVideoRequested)
    val controlsHorizontalPadding = PlayerHorizontalPadding
    KeepCanvasPlayerPortrait(showCanvas)
    LaunchedEffect(state.isExpanded) { if (!state.isExpanded) showPlayerSettings = false }
    LaunchedEffect(showCanvas) { if (!showCanvas) canvasFullscreen = false }

    val (useNewPlayerDesign, onUseNewPlayerDesignChange) =
        rememberPreference(
            UseNewPlayerDesignKey,
            defaultValue = true,
        )
    val (hidePlayerThumbnail, onHidePlayerThumbnailChange) = rememberPreference(HidePlayerThumbnailKey, false)
    val (hideStatusBarOnFullscreen) = rememberPreference(HideStatusBarOnFullscreenKey, false)
    val cropAlbumArt by rememberPreference(CropAlbumArtKey, false)

    val coverLyricsRequested by rememberPreference(com.metrolist.music.constants.CoverLyricsEnabledKey, false)
    val coverLyricsEnabled = coverLyricsRequested && rememberSongLyricsVisible(mediaMetadata?.id.orEmpty())
    val mediaControlsSpacing by animateDpAsState(
        targetValue = if (landscapePlayer) 0.dp else if (musicVideoRequested || coverLyricsEnabled) 12.dp else 24.dp,
        animationSpec = PlayerVideoMorphSpec, label = "videoControlsSpacing")

    var showInlineLyrics by rememberSaveable {
        mutableStateOf(false)
    }

    var isFullScreen by rememberSaveable {
        mutableStateOf(false)
    }

    val selectedPlayerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = PlayerBackgroundStyle.GRADIENT,
    )
    val playerBackground = if (showCanvas || landscapePlayer) PlayerBackgroundStyle.GRADIENT else selectedPlayerBackground
    val playerButtonsStyle by rememberEnumPreference(
        key = PlayerButtonsStyleKey,
        defaultValue = PlayerButtonsStyle.DEFAULT,
    )

    val playButtonStyle by rememberEnumPreference(
        com.metrolist.music.constants.PlayButtonStyleKey,
        com.metrolist.music.constants.PlayButtonStyle.STANDARD,
    )

    val isSystemInDarkTheme = isSystemInDarkTheme()
    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.ON)
    val useDarkTheme =
        remember(darkTheme, isSystemInDarkTheme) {
            if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
        }

    val shouldUseDarkButtonColors =
        remember(playerBackground, useDarkTheme) {
            when (playerBackground) {
                PlayerBackgroundStyle.BLUR, PlayerBackgroundStyle.GRADIENT -> true
                PlayerBackgroundStyle.DEFAULT -> useDarkTheme
            }
        }

    val isPlaying by playerConnection.isPlaying.collectAsStateWithLifecycle()
    val isKeepScreenOn by rememberPreference(KeepScreenOn, false)
    val keepScreenOn = isPlaying && isKeepScreenOn

    val videoOverlayVisible = LocalMusicVideoPresentation.current?.let { it.fullscreen != null || it.inPip } == true
    DisposableEffect(playerBackground, state.isExpanded, useDarkTheme, keepScreenOn, isFullScreen, hideStatusBarOnFullscreen, videoOverlayVisible, landscapePlayer) {
        val window = (context as? android.app.Activity)?.window
        val navigationWasVisible = window?.let { androidx.core.view.ViewCompat.getRootWindowInsets(it.decorView)?.isVisible(WindowInsetsCompat.Type.navigationBars()) } ?: true
        if (window != null && state.isExpanded) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)

            if (!videoOverlayVisible) {
            when (playerBackground) {
                PlayerBackgroundStyle.BLUR, PlayerBackgroundStyle.GRADIENT -> {
                    insetsController.isAppearanceLightStatusBars = false
                }

                PlayerBackgroundStyle.DEFAULT -> {
                    insetsController.isAppearanceLightStatusBars = !useDarkTheme
                }
            }

            if (landscapePlayer || (isFullScreen && hideStatusBarOnFullscreen)) {
                insetsController.hide(if (landscapePlayer) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.statusBars())
                insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                insetsController.show(WindowInsetsCompat.Type.statusBars())
            }
            }

            if (keepScreenOn && state.isExpanded) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        onDispose {
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, window.decorView)
                if (!videoOverlayVisible) {
                    insetsController.isAppearanceLightStatusBars = !useDarkTheme
                    insetsController.show(WindowInsetsCompat.Type.statusBars())
                    if (landscapePlayer) {
                        if (navigationWasVisible) insetsController.show(WindowInsetsCompat.Type.navigationBars())
                        else insetsController.hide(WindowInsetsCompat.Type.navigationBars())
                    }
                }
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    BackHandler(enabled = state.isExpanded) {
        if (canvasFullscreen) canvasFullscreen = false else state.collapseSoft()
    }

    val onBackgroundColor =
        when (playerBackground) {
            PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.onSurface
        }
    val useBlackBackground =
        remember(isSystemInDarkTheme, darkTheme, pureBlack) {
            val useDarkTheme =
                if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
            useDarkTheme && pureBlack
        }

    val playbackState by playerConnection.playbackState.collectAsStateWithLifecycle()
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    val automix by playerConnection.service.automixItems.collectAsStateWithLifecycle()
    val repeatMode by playerConnection.repeatMode.collectAsStateWithLifecycle()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsStateWithLifecycle()
    val canSkipNext by playerConnection.canSkipNext.collectAsStateWithLifecycle()
    val isMuted by playerConnection.isMuted.collectAsStateWithLifecycle()

    val sliderStyle by rememberEnumPreference(SliderStyleKey, SliderStyle.DEFAULT)
    val squigglySlider by rememberPreference(SquigglySliderKey, defaultValue = false)

    // Listen Together state (reactive)
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsStateWithLifecycle(initialValue = RoomRole.NONE)
    val isListenTogetherGuest = listenTogetherRoleState?.value == RoomRole.GUEST

    // Cast state - safely access castConnectionHandler to prevent crashes during service lifecycle changes
    val castHandler =
        remember(playerConnection) {
            try {
                playerConnection.service.castConnectionHandler
            } catch (e: Exception) {
                null
            }
        }
    val isCasting by castHandler?.isCasting?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
    val castPosition by castHandler?.castPosition?.collectAsStateWithLifecycle() ?: remember { mutableLongStateOf(0L) }
    val castDuration by castHandler?.castDuration?.collectAsStateWithLifecycle() ?: remember { mutableLongStateOf(0L) }
    val castIsPlaying by castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(state.isExpanded) {
        if (state.isExpanded) {
            delay(100)
            try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
                // Ignore if focus request fails
            }
        }
    }

    // Use Cast state when casting, otherwise local player
    val effectiveIsPlaying = if (isCasting) castIsPlaying else isPlaying

    // Use State objects for position/duration to pass to MiniPlayer without causing recomposition
    // These states persist across playback state changes to ensure continuous progress updates.
    // Seed from the player's current values so re-entering composition on resume shows the real
    // time immediately instead of flashing 0:00 until the first poll fires. runCatching guards the
    // player-not-ready race; the poll loop corrects duration if it isn't known yet.
    val positionState = remember { mutableLongStateOf(runCatching { playerConnection.player.currentPosition }.getOrDefault(0L)) }
    val durationState = remember {
        mutableLongStateOf(
            (mediaMetadata?.duration?.takeIf { it > 0 }?.toLong()?.times(1000L))
                ?: runCatching { playerConnection.player.duration }.getOrDefault(0L).coerceAtLeast(0L),
        )
    }

    // Convenience accessors for local use
    var position by positionState
    var duration by durationState

    val effectivePosition by remember {
        derivedStateOf {
            if (isCasting) {
                castPosition
            } else {
                position
            }
        }
    }

    val readPosition: () -> Long = remember { { effectivePosition } }
    var sliderPosition by remember {
        mutableStateOf<Long?>(null)
    }
    // Track when we last manually set position to avoid Cast overwriting it
    var lastManualSeekTime by remember { mutableLongStateOf(0L) }
    val onLyricsSeek: (Long) -> Unit = { target ->
        position = target
        lastManualSeekTime = System.currentTimeMillis()
        playerConnection.seekTo(target)
    }

    var gradientColors by remember {
        mutableStateOf<List<Color>>(emptyList())
    }
    val gradientColorsCache = remember { android.util.LruCache<String, List<Color>>(32) }

    LaunchedEffect(playerConnection, canSkipNext, automix) {
        if (!canSkipNext && automix.isNotEmpty()) {
            playerConnection.service.addToQueueAutomix(automix[0], 0)
        }
    }

    val defaultGradientColors = listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surfaceVariant)
    val fallbackColor = MaterialTheme.colorScheme.surface.toArgb()

    LaunchedEffect(mediaMetadata?.id, mediaMetadata?.thumbnailUrl, playerBackground, showCanvas, editedSongColor) {
        if (playerBackground == PlayerBackgroundStyle.GRADIENT && !showCanvas && editedSongColor != null) {
            val color = Color(editedSongColor)
            gradientColors = listOf(color, androidx.compose.ui.graphics.lerp(color, Color.Black, .65f))
        } else if (playerBackground == PlayerBackgroundStyle.GRADIENT && !showCanvas) {
            gradientColors = emptyList()
            val currentMetadata = mediaMetadata
            if (currentMetadata != null && currentMetadata.thumbnailUrl != null) {
                val cacheKey = currentMetadata.id + "|" + currentMetadata.thumbnailUrl
                val cachedColors = gradientColorsCache[cacheKey]
                if (cachedColors != null) {
                    gradientColors = cachedColors
                    return@LaunchedEffect
                }
                withContext(Dispatchers.IO) {
                    val request =
                        ImageRequest
                            .Builder(context)
                            .data(currentMetadata.thumbnailUrl)
                            .size(100, 100)
                            .allowHardware(false)
                            .memoryCacheKey("gradient_$cacheKey")
                            .build()

                    val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
                    if (result != null) {
                        val bitmap = result.image?.toBitmap()
                        if (bitmap != null) {
                            val palette =
                                withContext(Dispatchers.Default) {
                                    Palette
                                        .from(bitmap)
                                        .maximumColorCount(8)
                                        .resizeBitmapArea(100 * 100)
                                        .generate()
                                }
                            val extractedColors =
                                PlayerColorExtractor.extractGradientColors(
                                    palette = palette,
                                    fallbackColor = fallbackColor,
                                )
                            gradientColorsCache.put(cacheKey, extractedColors)
                            withContext(Dispatchers.Main) { gradientColors = extractedColors }
                        }
                    }
                }
            }
        } else {
            gradientColors = emptyList()
        }
    }

    val TextBackgroundColor by animateColorAsState(
        targetValue =
            when (playerBackground) {
                PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.onBackground
                PlayerBackgroundStyle.BLUR -> Color.White
                PlayerBackgroundStyle.GRADIENT -> Color.White
            },
        label = "TextBackgroundColor",
    )

    val icBackgroundColor by animateColorAsState(
        targetValue =
            when (playerBackground) {
                PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.surface
                PlayerBackgroundStyle.BLUR -> Color.Black
                PlayerBackgroundStyle.GRADIENT -> Color.Black
            },
        label = "icBackgroundColor",
    )

    val (textButtonColor, iconButtonColor) =
        when {
            playerBackground == PlayerBackgroundStyle.BLUR ||
                playerBackground == PlayerBackgroundStyle.GRADIENT -> {
                when (playerButtonsStyle) {
                    PlayerButtonsStyle.DEFAULT -> {
                        Pair(Color.White, Color.Black)
                    }

                    PlayerButtonsStyle.PRIMARY -> {
                        Pair(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.onPrimary,
                        )
                    }

                    PlayerButtonsStyle.TERTIARY -> {
                        Pair(
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.onTertiary,
                        )
                    }
                }
            }

            else -> {
                when (playerButtonsStyle) {
                    PlayerButtonsStyle.DEFAULT -> {
                        if (useDarkTheme) {
                            Pair(Color.White, Color.Black)
                        } else {
                            Pair(Color.Black, Color.White)
                        }
                    }

                    PlayerButtonsStyle.PRIMARY -> {
                        Pair(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.onPrimary,
                        )
                    }

                    PlayerButtonsStyle.TERTIARY -> {
                        Pair(
                            MaterialTheme.colorScheme.tertiary,
                            MaterialTheme.colorScheme.onTertiary,
                        )
                    }
                }
            }
        }

    // Separate colors for Previous/Next buttons in PRIMARY/TERTIARY modes
    val (sideButtonContainerColor, sideButtonContentColor) =
        when {
            playerBackground == PlayerBackgroundStyle.BLUR ||
                playerBackground == PlayerBackgroundStyle.GRADIENT -> {
                when (playerButtonsStyle) {
                    PlayerButtonsStyle.DEFAULT -> {
                        Pair(
                            Color.White.copy(alpha = 0.2f),
                            Color.White,
                        )
                    }

                    PlayerButtonsStyle.PRIMARY -> {
                        Pair(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }

                    PlayerButtonsStyle.TERTIARY -> {
                        Pair(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }

            else -> {
                when (playerButtonsStyle) {
                    PlayerButtonsStyle.DEFAULT -> {
                        Pair(
                            MaterialTheme.colorScheme.surfaceContainerHighest,
                            MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    PlayerButtonsStyle.PRIMARY -> {
                        Pair(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }

                    PlayerButtonsStyle.TERTIARY -> {
                        Pair(
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }
        }

    val download by LocalDownloadUtil.current
        .getDownload(mediaMetadata?.id ?: "")
        .collectAsStateWithLifecycle(initialValue = null)



    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    // Position update - only for local playback
    // When casting, we use castPosition directly to avoid sync issues
    // Use isPlaying instead of playbackState to ensure continuous updates during playback
    val positionLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isPlaying, isCasting, positionLifecycle) {
        positionLifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            if (!isCasting) {
                do {
                    if (sliderPosition == null) {
                        position = playerConnection.player.currentPosition
                        playerConnection.player.duration.takeIf { it > 0 }?.let { duration = it }
                    }
                    if (!isPlaying) break
                    delay(100)
                } while (isActive)
            }
        }
    }

    // Also update position when playback state changes (e.g., song change, seek)
    LaunchedEffect(playbackState, mediaMetadata?.id) {
        if (!isCasting) {
            position = playerConnection.player.currentPosition
            // Prefer the song's known duration (from metadata, available instantly from the restored
            // queue) so the slider range is right even when restored paused / before the stream
            // resolves; fall back to the player's duration once it is known.
            duration = (mediaMetadata?.duration?.takeIf { it > 0 }?.toLong()?.times(1000L))
                ?: playerConnection.player.duration
        }
    }

    // Auto-switch from repeat one to repeat all when song ends naturally
    var previousMediaId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(playbackState, mediaMetadata?.id) {
        val currentId = mediaMetadata?.id

        // Only switch from REPEAT_ONE to REPEAT_ALL when playback naturally ended
        // (i.e., the player transitioned to ENDED state and then moved to next track).
        // Do NOT switch on manual skips.
        if (currentId != null &&
            currentId != previousMediaId &&
            previousMediaId != null &&
            playbackState == Player.STATE_ENDED &&
            repeatMode == Player.REPEAT_MODE_ONE &&
            !isListenTogetherGuest) {
            playerConnection.player.setRepeatMode(Player.REPEAT_MODE_ALL)
        }

        previousMediaId = currentId
    }

    // When casting, use Cast position/duration directly
    // But wait a bit after manual seeks to let Cast catch up
    LaunchedEffect(isCasting, castHandler) {
        if (isCasting) {
            androidx.compose.runtime.snapshotFlow { castPosition to castDuration }.collect { (elapsed, total) ->
                if (sliderPosition == null && System.currentTimeMillis() - lastManualSeekTime > 1500) {
                    position = elapsed
                    if (total > 0) duration = total
                }
            }
        }
    }

    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showConnect by rememberSaveable { mutableStateOf(false) }
    val connectState by playerConnection.service.connectController.state.collectAsStateWithLifecycle()
    fun showSongOptions(song: MediaMetadata) {
        showPlayerSettings = false
        menuState.show {
            PlayerMenu(mediaMetadata = song, playerBottomSheetState = state,
                onShowDetailsDialog = { bottomSheetPageState.show { ShowMediaInfo(song.id) } },
                onDismiss = menuState::dismiss, onOpenQueue = { showQueue = true })
        }
    }

    val bottomSheetBackgroundColor =
        when (playerBackground) {
            PlayerBackgroundStyle.BLUR, PlayerBackgroundStyle.GRADIENT -> {
                MaterialTheme.colorScheme.surfaceContainer
            }

            else -> {
                if (useBlackBackground) {
                    Color.Black
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                }
            }
        }


    BottomSheet(
        state = state,
        modifier = modifier,
        background = {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = state.progress.coerceIn(0f, 1f) }
                        .background(if (showCanvas || playerBackground != PlayerBackgroundStyle.DEFAULT) Color.Black else bottomSheetBackgroundColor),
            ) {
                if (!showCanvas) when (playerBackground) {
                    PlayerBackgroundStyle.BLUR -> {
                        AnimatedContent(
                            targetState = mediaMetadata?.thumbnailUrl,
                            transitionSpec = {
                                fadeIn(tween(800)).togetherWith(fadeOut(tween(800)))
                            },
                            label = "blurBackground",
                        ) { thumbnailUrl ->
                            if (thumbnailUrl != null) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    AsyncImage(
                                        model =
                                            ImageRequest
                                                .Builder(context)
                                                .data(thumbnailUrl)
                                                .size(100, 100)
                                                .allowHardware(false)
                                                .build(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .blur(if (useDarkTheme) 150.dp else 100.dp),
                                    )
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.6f)),
                                    )
                                }
                            }
                        }
                    }

                    PlayerBackgroundStyle.GRADIENT -> {
                        AnimatedContent(
                            targetState = gradientColors,
                            transitionSpec = {
                                fadeIn(tween(800)).togetherWith(fadeOut(tween(800)))
                            },
                            label = "gradientBackground",
                        ) { colors ->
                            if (colors.isNotEmpty()) {
                                val gradientColorStops =
                                    if (colors.size >= 3) {
                                        arrayOf(
                                            0.0f to com.metrolist.music.ui.theme.readablePlayerBackdrop(colors[0]),
                                            0.5f to com.metrolist.music.ui.theme.readablePlayerBackdrop(colors[1]),
                                            1.0f to com.metrolist.music.ui.theme.readablePlayerBackdrop(colors[2]),
                                        )
                                    } else {
                                        arrayOf(
                                            0.0f to com.metrolist.music.ui.theme.readablePlayerBackdrop(colors[0]),
                                            0.6f to com.metrolist.music.ui.theme.readablePlayerBackdrop(colors[0]).copy(alpha = 0.7f),
                                            1.0f to Color.Black,
                                        )
                                    }
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Brush.verticalGradient(colorStops = gradientColorStops))
                                        .background(Color.Black.copy(alpha = 0.2f)),
                                )
                            }
                        }
                    }

                    else -> {
                        PlayerBackgroundStyle.DEFAULT
                    }
                }
                if (showCanvas) {
                    CanvasBackdrop(scrollOffset = { if (portrait && !canvasFullscreen) playerScrollState.value.toFloat() else 0f }, fullscreen = canvasFullscreen) {
                        androidx.compose.runtime.key(mediaMetadata?.id, canvasAttempt) {
                            if (editedCanvas?.isImage == true) {
                                CanvasImageBackground(editedCanvas.uri, onError = { canvasFailed = true }, fullscreen = canvasFullscreen)
                            } else if (canvasSource != null) {
                                CanvasVideoBackground(
                                    source = canvasSource,
                                    fullscreen = canvasFullscreen,
                                    isPlaying = isPlaying && (canvasInView || canvasFullscreen),
                                    onError = { if (canvasAttempt == 0) canvasAttempt++ else canvasFailed = true },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
                if (portrait && !canvasFullscreen) Box(Modifier.fillMaxSize().drawBehind {
                    val fadeEnd = size.height * 0.62f - playerScrollState.value
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to if (playerBackground == PlayerBackgroundStyle.DEFAULT) bottomSheetBackgroundColor else Color.Black,
                        startY = fadeEnd - size.height * 0.3f, endY = fadeEnd.coerceAtLeast(1f)))
                })
            }
        },
        onDismiss =
            if (!isListenTogetherGuest) {
                {
                    playerConnection.service.clearAutomix()
                    playerConnection.player.stop()
                    playerConnection.player.clearMediaItems()
                }
            } else {
                null
            },
        collapsedContent = {
            MiniPlayer(
                positionState = positionState,
                durationState = durationState,
                onClick = { state.expandSoft() },
            )
        },
    ) {
        val controlsContent: @Composable ColumnScope.(MediaMetadata) -> Unit = { mediaMetadata ->
            val mainPlayIcon = when {
                isListenTogetherGuest -> if (isMuted) R.drawable.volume_off else R.drawable.volume_up
                playbackState == STATE_ENDED -> R.drawable.replay
                effectiveIsPlaying -> R.drawable.pause
                else -> R.drawable.play
            }
            val mainPlayDescription = stringResource(when {
                isListenTogetherGuest -> if (isMuted) R.string.unmute else R.string.mute
                effectiveIsPlaying && playbackState != STATE_ENDED -> R.string.player_pause
                else -> R.string.play
            })
            val onMainPlay: () -> Unit = {
                when {
                    isListenTogetherGuest -> playerConnection.toggleMute()
                    isCasting -> if (castIsPlaying) castHandler?.pause() else castHandler?.play()
                    playbackState == STATE_ENDED -> {
                        playerConnection.player.seekTo(0, 0)
                        playerConnection.player.playWhenReady = true
                    }
                    else -> playerConnection.togglePlayPause()
                }
            }
            val playPauseRoundness by animateDpAsState(
                targetValue = if (isPlaying) 24.dp else 36.dp,
                animationSpec = tween(durationMillis = 90, easing = LinearEasing),
                label = "playPauseRoundness",
            )

            val artistNames: @Composable () -> Unit = {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (mediaMetadata.explicit) MIcon.Explicit()

                        if (mediaMetadata.artists.any { it.name.isNotBlank() }) {
                            val annotatedString =
                                buildAnnotatedString {
                                    mediaMetadata.artists.forEachIndexed { index, artist ->
                                        val tag = "artist_${artist.id.orEmpty()}"
                                        pushStringAnnotation(tag = tag, annotation = artist.id.orEmpty())
                                        withStyle(SpanStyle(color = if (landscapePlayer) Color.White.copy(alpha = .75f) else TextBackgroundColor, fontSize = if (landscapePlayer) 10.sp else 16.sp)) {
                                            append(artist.name)
                                        }
                                        pop()
                                        if (index != mediaMetadata.artists.lastIndex) append(", ")
                                    }
                                }

                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .basicMarquee(iterations = 1, initialDelayMillis = 3000, velocity = 30.dp)
                                        .padding(end = 12.dp),
                            ) {
                                var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
                                var clickOffset by remember { mutableStateOf<Offset?>(null) }
                                Text(
                                    text = annotatedString,
                                    style = if (landscapePlayer) MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp)
                                        else MaterialTheme.typography.titleMedium.copy(color = TextBackgroundColor),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { layoutResult = it },
                                    modifier =
                                        Modifier
                                            .pointerInput(Unit) {
                                                awaitPointerEventScope {
                                                    while (true) {
                                                        val event = awaitPointerEvent()
                                                        val tapPosition = event.changes.firstOrNull()?.position
                                                        if (tapPosition != null) {
                                                            clickOffset = tapPosition
                                                        }
                                                    }
                                                }
                                            }.combinedClickable(
                                                enabled = true,
                                                indication = null,
                                                interactionSource = remember { MutableInteractionSource() },
                                                onClick = {
                                                    val tapPosition = clickOffset
                                                    val layout = layoutResult
                                                    if (tapPosition != null && layout != null) {
                                                        val offset = layout.getOffsetForPosition(tapPosition)
                                                        annotatedString
                                                            .getStringAnnotations(offset, offset)
                                                            .firstOrNull()
                                                            ?.let { ann ->
                                                                val artistId = ann.item
                                                                if (artistId.isNotBlank()) {
                                                                    navController.navigate("artist/$artistId")
                                                                    state.collapseSoft()
                                                                }
                                                            }
                                                    }
                                                },
                                                onLongClick = {
                                                    val clip =
                                                        ClipData.newPlainText(
                                                            copiedArtistStr,
                                                            annotatedString,
                                                        )
                                                    clipboardManager.setPrimaryClip(clip)
                                                    Toast
                                                        .makeText(
                                                            context,
                                                            copiedArtistStr,
                                                            Toast.LENGTH_SHORT,
                                                        ).show()
                                                },
                                            ),
                                )
                            }
                        }
                    }
            }
            if (landscapePlayer) {
                LandscapeTrackRow(mediaMetadata.thumbnailUrl, rememberTranslatedSongTitle(mediaMetadata.title),
                    currentSong?.song?.liked == true, playerConnection::toggleLike,
                    onTitleClick = {
                        val album = mediaMetadata.album?.id ?: currentSong?.album?.id ?: currentSong?.song?.albumId
                        if (album != null) { navController.navigate("album/$album"); state.collapseSoft() }
                    },
                    onTitleLongClick = {
                        clipboardManager.setPrimaryClip(ClipData.newPlainText(copiedTitleStr, mediaMetadata.title))
                        Toast.makeText(context, copiedTitleStr, Toast.LENGTH_SHORT).show()
                    }, showCover = landscapeShowCover, artists = artistNames)
            } else {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = controlsHorizontalPadding),
            ) {
                AnimatedContent(
                    targetState = showCanvas,
                    label = "ThumbnailAnimation",
                ) { showLyrics ->
                    if (showLyrics) {
                        Row {
                            if (hidePlayerThumbnail && !showCanvas) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(ThumbnailCornerRadius))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.small_icon),
                                        contentDescription = null,
                                        modifier =
                                            Modifier
                                                .size(32.dp),
                                        tint = textButtonColor.copy(alpha = 0.7f),
                                    )
                                }
                            } else {
                                AsyncImage(
                                    model = mediaMetadata.thumbnailUrl,
                                    contentDescription = null,
                                    contentScale = if (cropAlbumArt) ContentScale.Crop else ContentScale.Fit,
                                    modifier =
                                        Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(ThumbnailCornerRadius)),
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(0.dp))
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                ) {
                    AnimatedContent(
                        targetState = rememberTranslatedSongTitle(mediaMetadata.title),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "",
                    ) { title ->
                        Text(
                            text = title,
                            style = if (landscapePlayer) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = TextBackgroundColor,
                            modifier =
                                Modifier
                                    .basicMarquee(iterations = 1, initialDelayMillis = 3000, velocity = 30.dp)
                                    .combinedClickable(
                                        enabled = true,
                                        indication = null,
                                        interactionSource = remember { MutableInteractionSource() },
                                        onClick = {
                                            val albumId = mediaMetadata.album?.id
                                                ?: currentSong?.album?.id
                                                ?: currentSong?.song?.albumId
                                            if (albumId != null) {
                                                navController.navigate("album/$albumId")
                                                state.collapseSoft()
                                            }
                                        },
                                        onLongClick = {
                                            val clip = ClipData.newPlainText(copiedTitleStr, mediaMetadata.title)
                                            clipboardManager.setPrimaryClip(clip)
                                            Toast
                                                .makeText(context, copiedTitleStr, Toast.LENGTH_SHORT)
                                                .show()
                                        },
                                    ),
                        )
                    }

                    artistNames()
                }

                Spacer(modifier = Modifier.width(12.dp))

                if (useNewPlayerDesign) {
                    val shareShape =
                        RoundedCornerShape(
                            topStart = 14.dp,
                            bottomStart = 14.dp,
                            topEnd = 14.dp,
                            bottomEnd = 14.dp,
                        )

                    val favShape =
                        RoundedCornerShape(
                            topStart = 14.dp,
                            bottomStart = 14.dp,
                            topEnd = 14.dp,
                            bottomEnd = 14.dp,
                        )

                    val middleShape = RoundedCornerShape(3.dp)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        

                        AnimatedContent(targetState = showInlineLyrics, label = "LikeButton") { showLyrics ->
                            if (showLyrics) {
                                val currentLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
                                FilledIconButton(
                                    onClick = {
                                        menuState.show {
                                            com.metrolist.music.ui.menu.LyricsMenu(
                                                lyricsProvider = { currentLyrics },
                                                songProvider = { currentSong?.song },
                                                mediaMetadataProvider = { mediaMetadata },
                                                onDismiss = menuState::dismiss,
                                                onShowOffsetDialog = {
                                                    bottomSheetPageState.show {
                                                        ShowOffsetDialog(
                                                            songProvider = { currentSong?.song },
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                    },
                                    shape = favShape,
                                    colors =
                                        IconButtonDefaults.filledIconButtonColors(
                                            containerColor = textButtonColor,
                                            contentColor = iconButtonColor,
                                        ),
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.more_horiz),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            } else {
                                // For episodes, show saved state (inLibrary); for songs, show liked state
                                val isEpisode = currentSong?.song?.isEpisode == true
                                val isFavorite = if (isEpisode) currentSong?.song?.inLibrary != null else currentSong?.song?.liked == true
                                FilledIconButton(
                                    onClick = playerConnection::toggleLike,
                                    shape = favShape,
                                    colors =
                                        IconButtonDefaults.filledIconButtonColors(
                                            containerColor = textButtonColor,
                                            contentColor = iconButtonColor,
                                        ),
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Icon(
                                        painter =
                                            painterResource(
                                                if (isFavorite) {
                                                    R.drawable.favorite
                                                } else {
                                                    R.drawable.favorite_border
                                                },
                                            ),
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    

                    Spacer(modifier = Modifier.size(12.dp))

                    AnimatedContent(targetState = showInlineLyrics, label = "LikeButton") { showLyrics ->
                        if (showLyrics) {
                            val currentLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
                            Box(
                                modifier =
                                    Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(textButtonColor)
                                        .clickable {
                                            menuState.show {
                                                com.metrolist.music.ui.menu.LyricsMenu(
                                                    lyricsProvider = { currentLyrics },
                                                    songProvider = { currentSong?.song },
                                                    mediaMetadataProvider = { mediaMetadata },
                                                    onDismiss = menuState::dismiss,
                                                    onShowOffsetDialog = {
                                                        bottomSheetPageState.show {
                                                            ShowOffsetDialog(
                                                                songProvider = { currentSong?.song },
                                                            )
                                                        }
                                                    },
                                                )
                                            }
                                        },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.more_horiz),
                                    contentDescription = null,
                                    tint = iconButtonColor,
                                    modifier =
                                        Modifier
                                            .align(Alignment.Center)
                                            .size(24.dp),
                                )
                            }
                        } else {
                            Unit
                        }
                    }
                }
            }

            }

            if ((landscapePlayer || showInlineLyrics || musicVideoRequested) && isSoundCloudId(mediaMetadata.id)) {
                Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
                    if (state.isExpanded) TimedSoundCloudComment(mediaMetadata.id, readPosition, compact = true)
                }
            } else Spacer(Modifier.height(mediaControlsSpacing))

            val dynamicMusic by rememberPreference(com.metrolist.music.constants.DynamicProgressMusicKey, true)
            val dynamicIntensity by rememberPreference(com.metrolist.music.constants.DynamicProgressIntensityKey, 100)
            var dynamicAmplitude by remember { mutableFloatStateOf(0f) }
            val dynamicLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
            LaunchedEffect(sliderStyle, dynamicMusic, dynamicIntensity > 0, effectiveIsPlaying, isCasting, state.isExpanded, dynamicLifecycle) {
                if (sliderStyle == SliderStyle.DYNAMIC && dynamicMusic && dynamicIntensity > 0 && effectiveIsPlaying && !isCasting && state.isExpanded) {
                    dynamicLifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                        try {
                            while (true) {
                                dynamicAmplitude = playerConnection.service.dynamicAudioLevel()
                                kotlinx.coroutines.delay(50)
                            }
                        } finally { dynamicAmplitude = 0f; playerConnection.service.stopDynamicAudioMeter() }
                    }
                } else { dynamicAmplitude = 0f; playerConnection.service.stopDynamicAudioMeter() }
            }

            PlayerProgressContent({ sliderPosition ?: readPosition() }) { elapsed ->
                when (if (useNewPlayerDesign && sliderStyle == SliderStyle.DEFAULT) SliderStyle.SLIM else sliderStyle) {
                    SliderStyle.DEFAULT -> {
                        val range = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat())
                        val progressState = remember(range) { SliderState(value = 0f, trackRange = range) }
                        progressState.value = (elapsed).toFloat()
                        Slider(
                            state = progressState,
                            thumb = { com.metrolist.music.ui.component.PlayerProgressThumb(textButtonColor) },
                            onValueChange = {
                                if (!isListenTogetherGuest) {
                                    sliderPosition = it.toLong()
                                }
                            },
                            onValueChangeFinished = {
                                if (!isListenTogetherGuest) {
                                    sliderPosition?.let {
                                        if (isCasting) {
                                            castHandler?.seekTo(it)
                                            lastManualSeekTime = System.currentTimeMillis()
                                        } else {
                                            playerConnection.player.seekTo(it)
                                        }
                                        position = it
                                    }
                                    sliderPosition = null
                                }
                            },
                            enabled = !isListenTogetherGuest,
                            colors = PlayerSliderColors.getSliderColors(textButtonColor, playerBackground, useDarkTheme),
                            modifier = Modifier.padding(horizontal = controlsHorizontalPadding).then(
                                if (landscapePlayer && sliderStyle != SliderStyle.DYNAMIC) Modifier.height(24.dp).offset(y = 6.dp) else Modifier),
                        )
                    }

                    SliderStyle.WAVY -> {
                        if (squigglySlider) {
                            SquigglySlider(
                                value = (elapsed).toFloat(),
                                valueRange = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat()),
                                onValueChange = {
                                    sliderPosition = it.toLong()
                                },
                                onValueChangeFinished = {
                                    sliderPosition?.let {
                                        if (isCasting) {
                                            castHandler?.seekTo(it)
                                            lastManualSeekTime = System.currentTimeMillis()
                                        } else {
                                            playerConnection.player.seekTo(it)
                                        }
                                        position = it
                                    }
                                    sliderPosition = null
                                },
                                modifier = Modifier.padding(horizontal = controlsHorizontalPadding).then(
                                if (landscapePlayer && sliderStyle != SliderStyle.DYNAMIC) Modifier.height(24.dp).offset(y = 6.dp) else Modifier),
                                colors = PlayerSliderColors.getSliderColors(textButtonColor, playerBackground, useDarkTheme),
                                isPlaying = effectiveIsPlaying,
                            )
                        } else {
                            WavySlider(
                                value = (elapsed).toFloat(),
                                valueRange = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat()),
                                onValueChange = {
                                    sliderPosition = it.toLong()
                                },
                                onValueChangeFinished = {
                                    sliderPosition?.let {
                                        if (isCasting) {
                                            castHandler?.seekTo(it)
                                            lastManualSeekTime = System.currentTimeMillis()
                                        } else {
                                            playerConnection.player.seekTo(it)
                                        }
                                        position = it
                                    }
                                    sliderPosition = null
                                },
                                colors = PlayerSliderColors.getSliderColors(textButtonColor, playerBackground, useDarkTheme),
                                modifier = Modifier.padding(horizontal = controlsHorizontalPadding).then(
                                if (landscapePlayer && sliderStyle != SliderStyle.DYNAMIC) Modifier.height(24.dp).offset(y = 6.dp) else Modifier),
                                isPlaying = effectiveIsPlaying,
                            )
                        }
                    }

                    SliderStyle.DYNAMIC -> {
                        val sliderValue = (elapsed).toFloat()
                        val sliderRange = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat())
                        val sliderState = remember(sliderRange) {
                            SliderState(value = sliderValue, trackRange = sliderRange)
                        }
                        sliderState.value = sliderValue
                        com.metrolist.music.ui.component.DynamicSlider(
                            amplitude = { dynamicAmplitude * dynamicIntensity.coerceIn(0, 100) / 100f },
                            color = songColor,
                            state = sliderState,
                            onValueChange = {
                                if (!isListenTogetherGuest) {
                                    sliderPosition = it.toLong()
                                }
                            },
                            onValueChangeFinished = {
                                if (!isListenTogetherGuest) {
                                    sliderPosition?.let {
                                        if (isCasting) {
                                            castHandler?.seekTo(it)
                                            lastManualSeekTime = System.currentTimeMillis()
                                        } else {
                                            playerConnection.player.seekTo(it)
                                        }
                                        position = it
                                    }
                                    sliderPosition = null
                                }
                            },
                            enabled = !isListenTogetherGuest,
                            modifier = Modifier.padding(horizontal = controlsHorizontalPadding).then(
                                if (landscapePlayer && sliderStyle != SliderStyle.DYNAMIC) Modifier.height(24.dp).offset(y = 6.dp) else Modifier),
                        )
                    }
                    SliderStyle.SLIM -> {
                        val sliderValue = (elapsed).toFloat()
                        val sliderRange = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat())
                        val sliderState = remember(sliderRange) {
                            SliderState(value = sliderValue, trackRange = sliderRange)
                        }
                        sliderState.value = sliderValue
                        Slider(
                            state = sliderState,
                            onValueChange = {
                                if (!isListenTogetherGuest) {
                                    sliderPosition = it.toLong()
                                }
                            },
                            onValueChangeFinished = {
                                if (!isListenTogetherGuest) {
                                    sliderPosition?.let {
                                        if (isCasting) {
                                            castHandler?.seekTo(it)
                                            lastManualSeekTime = System.currentTimeMillis()
                                        } else {
                                            playerConnection.player.seekTo(it)
                                        }
                                        position = it
                                    }
                                    sliderPosition = null
                                }
                            },
                            enabled = !isListenTogetherGuest,
                            thumb = { if (!landscapePlayer) com.metrolist.music.ui.component.PlayerProgressThumb(textButtonColor) },
                            track = { sliderState ->
                                PlayerSliderTrack(
                                    sliderState = sliderState,
                                    trackHeight = if (landscapePlayer) 2.dp else 10.dp,
                                    colors = PlayerSliderColors.getSliderColors(textButtonColor, playerBackground, useDarkTheme),
                                )
                            },
                            modifier = Modifier.padding(horizontal = controlsHorizontalPadding).then(
                                if (landscapePlayer && sliderStyle != SliderStyle.DYNAMIC) Modifier.height(24.dp).offset(y = 6.dp) else Modifier),
                        )
                    }
                }

                Spacer(Modifier.height(if (landscapePlayer) 0.dp else 4.dp))

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = controlsHorizontalPadding + 4.dp),
                ) {
                    Text(
                        text = remember(elapsed / 1000) { makeTimeString(elapsed) },
                        style = if (landscapePlayer) MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp) else MaterialTheme.typography.labelMedium,
                        color = TextBackgroundColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Text(
                        text = remember(duration) { makeTimeString(duration) },
                        style = if (landscapePlayer) MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp) else MaterialTheme.typography.labelMedium,
                        color = TextBackgroundColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(mediaControlsSpacing))

            if (landscapePlayer) {
                LandscapeTransport(mainPlayIcon, mainPlayDescription, playButtonStyle, songColor, playbackShuffle, repeatMode,
                    canSkipPrevious, canSkipNext, isListenTogetherGuest,
                    onShuffle = { playerConnection.player.shuffleModeEnabled = !playbackShuffle },
                    onPrevious = playerConnection::seekToPrevious, onPlay = onMainPlay,
                    onNext = playerConnection::seekToNext, onRepeat = { playerConnection.player.toggleRepeatMode() },
                    playModifier = Modifier.focusRequester(focusRequester))
                Row(Modifier.fillMaxWidth().padding(horizontal = controlsHorizontalPadding), verticalAlignment = Alignment.CenterVertically) {
                    ConnectButton(connectState, { showConnect = true }, Modifier.weight(1f))
                    IconButton(onClick = { showQueue = true }) { Icon(painterResource(R.drawable.queue_music), stringResource(R.string.queue), tint = Color.White) }
                }
            } else
            AnimatedVisibility(
                visible = !isFullScreen,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                PlayerTransportActions(useNewPlayerDesign, { showQueue = true }, connect = {
                    ConnectButton(connectState, { showConnect = true }, Modifier.weight(1f))
                }) {
                    if (useNewPlayerDesign) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = controlsHorizontalPadding),
                        ) {
                            val backInteractionSource = remember { MutableInteractionSource() }
                            val nextInteractionSource = remember { MutableInteractionSource() }
                            val playPauseInteractionSource = remember { MutableInteractionSource() }

                            IconButton(onClick = { playerConnection.player.shuffleModeEnabled = !playbackShuffle }, enabled = !isListenTogetherGuest, modifier = Modifier.size(40.dp)) {
                                Icon(painterResource(R.drawable.shuffle), stringResource(R.string.player_shuffle), tint = if (playbackShuffle) MaterialTheme.colorScheme.primary else Color.White)
                            }
                            FilledIconButton(
                                onClick = playerConnection::seekToPrevious,
                                enabled = canSkipPrevious && !isListenTogetherGuest,
                                shape = CircleShape,
                                interactionSource = backInteractionSource,
                                colors =
                                    IconButtonDefaults.filledIconButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = Color.White,
                                        disabledContainerColor = Color.Transparent,
                                        disabledContentColor = Color.White.copy(alpha = 0.3f),
                                    ),
                                modifier =
                                    Modifier
                                        .size(56.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.skip_previous),
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp),
                                )
                            }


                            if (playButtonStyle == com.metrolist.music.constants.PlayButtonStyle.METAL_RING) {
                                com.metrolist.music.ui.component.PlayerPlayButton(
                                    modifier = Modifier.size(64.dp).focusRequester(focusRequester),
                                    onClick = onMainPlay,
                                    iconRes = mainPlayIcon,
                                    contentDescription = mainPlayDescription,
                                    style = playButtonStyle,
                                    accentColor = songColor,
                                )
                            } else {
                                FilledIconButton(
                                    onClick = {
                                        if (isListenTogetherGuest) {
                                            playerConnection.toggleMute()
                                            return@FilledIconButton
                                        }
                                        if (isCasting) {
                                            if (castIsPlaying) {
                                                castHandler?.pause()
                                            } else {
                                                castHandler?.play()
                                            }
                                        } else if (playbackState == STATE_ENDED) {
                                            playerConnection.player.seekTo(0, 0)
                                            playerConnection.player.playWhenReady = true
                                        } else {
                                            playerConnection.togglePlayPause()
                                        }
                                    },
                                    shape = CircleShape,
                                    interactionSource = playPauseInteractionSource,
                                    colors =
                                        IconButtonDefaults.filledIconButtonColors(
                                            containerColor = Color.White,
                                            contentColor = Color.Black,
                                        ),
                                    modifier =
                                        Modifier
                                            .size(64.dp)
                                            .focusRequester(focusRequester),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            painter =
                                                painterResource(
                                                    if (isListenTogetherGuest) {
                                                        if (isMuted) R.drawable.volume_off else R.drawable.volume_up
                                                    } else {
                                                        if (effectiveIsPlaying) R.drawable.pause else R.drawable.play
                                                    },
                                                ),
                                            contentDescription =
                                                if (isListenTogetherGuest) {
                                                    if (isMuted) stringResource(R.string.unmute) else stringResource(R.string.mute)
                                                } else {
                                                    if (effectiveIsPlaying) stringResource(R.string.player_pause) else stringResource(R.string.play)
                                                },
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                            }

                            FilledIconButton(
                                onClick = playerConnection::seekToNext,
                                enabled = canSkipNext && !isListenTogetherGuest,
                                shape = CircleShape,
                                interactionSource = nextInteractionSource,
                                colors =
                                    IconButtonDefaults.filledIconButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = Color.White,
                                        disabledContainerColor = Color.Transparent,
                                        disabledContentColor = Color.White.copy(alpha = 0.3f),
                                    ),
                                modifier =
                                    Modifier
                                        .size(56.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.skip_next),
                                    contentDescription = null,
                                    modifier = Modifier.size(32.dp),
                                )
                            }
                            IconButton(onClick = { playerConnection.player.toggleRepeatMode() }, enabled = !isListenTogetherGuest, modifier = Modifier.size(40.dp)) {
                                Icon(painterResource(if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat),
                                    stringResource(R.string.sourcify_player_repeat), tint = if (repeatMode == Player.REPEAT_MODE_OFF) Color.White.copy(alpha = .5f) else Color.White)
                            }

                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = controlsHorizontalPadding),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                ResizableIconButton(
                                    icon =
                                        when (repeatMode) {
                                            Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL -> R.drawable.repeat
                                            Player.REPEAT_MODE_ONE -> R.drawable.repeat_one
                                            else -> throw IllegalStateException()
                                        },
                                    color = TextBackgroundColor,
                                    modifier =
                                        Modifier
                                            .size(32.dp)
                                            .padding(4.dp)
                                            .align(Alignment.Center)
                                            .alpha(
                                                if (isListenTogetherGuest || repeatMode == Player.REPEAT_MODE_OFF) 0.5f else 1f,
                                            ),
                                    enabled = !isListenTogetherGuest,
                                    onClick = {
                                        playerConnection.player.toggleRepeatMode()
                                    },
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                ResizableIconButton(
                                    icon = R.drawable.skip_previous,
                                    enabled = canSkipPrevious && !isListenTogetherGuest,
                                    color = TextBackgroundColor,
                                    modifier =
                                        Modifier
                                            .size(32.dp)
                                            .align(Alignment.Center)
                                            .alpha(if (isListenTogetherGuest) 0.5f else 1f),
                                    onClick = playerConnection::seekToPrevious,
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            if (playButtonStyle == com.metrolist.music.constants.PlayButtonStyle.METAL_RING) {
                                com.metrolist.music.ui.component.PlayerPlayButton(
                                    modifier = Modifier.size(72.dp).focusRequester(focusRequester),
                                    onClick = onMainPlay,
                                    iconRes = mainPlayIcon,
                                    contentDescription = mainPlayDescription,
                                    style = playButtonStyle,
                                    accentColor = songColor,
                                )
                            } else {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(playPauseRoundness))
                                            .background(textButtonColor)
                                            .clickable {
                                                if (isListenTogetherGuest) {
                                                    playerConnection.toggleMute()
                                                    return@clickable
                                                }
                                                if (isCasting) {
                                                    if (castIsPlaying) {
                                                        castHandler?.pause()
                                                    } else {
                                                        castHandler?.play()
                                                    }
                                                } else if (playbackState == STATE_ENDED) {
                                                    playerConnection.player.seekTo(0, 0)
                                                    playerConnection.player.playWhenReady = true
                                                } else {
                                                    playerConnection.player.togglePlayPause()
                                                }
                                            }
                                            .focusRequester(focusRequester),
                                ) {
                                    Image(
                                        painter =
                                            painterResource(
                                                if (isListenTogetherGuest) {
                                                    if (isMuted) R.drawable.volume_off else R.drawable.volume_up
                                                } else if (playbackState ==
                                                    STATE_ENDED
                                                ) {
                                                    R.drawable.replay
                                                } else if (effectiveIsPlaying) {
                                                    R.drawable.pause
                                                } else {
                                                    R.drawable.play
                                                },
                                            ),
                                        contentDescription = null,
                                        colorFilter = ColorFilter.tint(iconButtonColor),
                                        modifier =
                                            Modifier
                                                .align(Alignment.Center)
                                                .size(36.dp),
                                    )
                                }
                            }

                            Spacer(Modifier.width(8.dp))

                            Box(modifier = Modifier.weight(1f)) {
                                ResizableIconButton(
                                    icon = R.drawable.skip_next,
                                    enabled = canSkipNext && !isListenTogetherGuest,
                                    color = TextBackgroundColor,
                                    modifier =
                                        Modifier
                                            .size(32.dp)
                                            .align(Alignment.Center)
                                            .alpha(if (isListenTogetherGuest) 0.5f else 1f),
                                    onClick = playerConnection::seekToNext,
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                // For episodes, show saved state (inLibrary); for songs, show liked state
                                val isEpisode = currentSong?.song?.isEpisode == true
                                val isFavorite = if (isEpisode) currentSong?.song?.inLibrary != null else currentSong?.song?.liked == true
                                ResizableIconButton(
                                    icon = if (isFavorite) R.drawable.favorite else R.drawable.favorite_border,
                                    color = if (isFavorite) MaterialTheme.colorScheme.error else TextBackgroundColor,
                                    modifier =
                                        Modifier
                                            .size(32.dp)
                                            .padding(4.dp)
                                            .align(Alignment.Center),
                                    onClick = playerConnection::toggleLike,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!canvasFullscreen) when (landscapePlayer) {
            true -> {
                PlayerLandscapeLayout(
                    artwork = {
                        if (musicVideoRequested) MusicVideoDisplay(playerConnection.service,
                            Modifier.fillMaxSize().padding(top = WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + 66.dp))
                        else LandscapeBackground(landscapeBackground, songColor, isPlaying && state.isExpanded)
                    },
                    controls = { mediaMetadata?.let { controlsContent(it) } },
                )
            }

            else -> {
                val bottomPadding by animateDpAsState(
                    targetValue = if (isFullScreen) 0.dp else WindowInsets.systemBars.asPaddingValues().calculateBottomPadding() + 16.dp,
                    label = "bottomPadding",
                )
                PlayerPortraitLayout(musicVideoRequested, playerScrollState, bottomPadding) {
                    val timeline = rememberPlayerLyrics(mediaMetadata?.id)
                    val lyricsOffset = currentSong?.takeIf { it.song.id == mediaMetadata?.id }?.song?.lyricsOffset ?: 0
                    PlayerMediaSlot(
                        videoRequested = musicVideoRequested,
                        videoAspectRatio = musicVideoState.aspectRatio,
                        artworkHeight = if (coverLyricsEnabled) (LocalConfiguration.current.screenWidthDp + 32).dp
                            else (LocalConfiguration.current.screenHeightDp * .46f).dp,
                        video = { MusicVideoDisplay(playerConnection.service, Modifier.fillMaxSize()) },
                        artwork = {
                        // Remember lambdas to prevent unnecessary recomposition
                        val sliderPositionProvider = remember { { sliderPosition } }
                        val isExpandedProvider = remember(state) { { state.isExpanded } }
                        CoverLyricsFrame(enabled = coverLyricsEnabled && !showInlineLyrics,
                            modifier = Modifier.fillMaxSize(),
                            lyrics = { mediaMetadata?.let { CoverLyricsDisplay(timeline, readPosition, lyricsOffset, TextBackgroundColor) } }) {
                        AnimatedContent(
                            targetState = showInlineLyrics,
                            label = "Lyrics",
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                        ) { showLyrics ->
                            if (showLyrics) {
                                mediaMetadata?.let { SongLyricsCard(it, timeline, readPosition, lyricsOffset, onSongOptions = ::showSongOptions, onSeekRequested = onLyricsSeek, lyricsAvailable = lyricsAvailable) }
                            } else if (showCanvas) {
                                Box(Modifier.fillMaxSize().clickable(onClickLabel = stringResource(R.string.s7_canvas_fullscreen)) { canvasFullscreen = true }) {
                                    IconButton(onClick = { canvasFullscreen = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                                        Icon(painterResource(R.drawable.fullscreen), stringResource(R.string.s7_canvas_fullscreen), tint = Color.White)
                                    }
                                }
                            } else {
                                Thumbnail(
                                    sliderPositionProvider = sliderPositionProvider,
                                    modifier = Modifier.nestedScroll(state.preUpPostDownNestedScrollConnection),
                                    isPlayerExpanded = isExpandedProvider,
                                    isListenTogetherGuest = isListenTogetherGuest,
                                    compactLyrics = coverLyricsEnabled,
                                )
                            }
                        }
                        if (state.isExpanded && !showInlineLyrics && !musicVideoRequested) {
                            mediaMetadata?.id?.takeIf(::isSoundCloudId)?.let { trackId ->
                                Box(
                                    Modifier.fillMaxSize().padding(
                                        start = 16.dp, end = if (showCanvas) 72.dp else 16.dp, bottom = 12.dp,
                                    ),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    TimedSoundCloudComment(trackId, readPosition)
                                }
                            }
                        }
                        }
                        },
                    )

                    mediaMetadata?.let {
                        controlsContent(it)
                    }

                    Spacer(Modifier.height(mediaControlsSpacing))
                    mediaMetadata?.let { song ->
                        SongLyricsCard(song, timeline, readPosition, lyricsOffset, onSongOptions = ::showSongOptions, onSeekRequested = onLyricsSeek, lyricsAvailable = lyricsAvailable)
                    }
                    if (canvasEnabled && canvasFailed) {
                        androidx.compose.material3.TextButton(onClick = { canvasFailed = false; canvasAttempt++ }) {
                            Text(stringResource(R.string.canvas_retry))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    mediaMetadata?.let { song ->
                        if (!com.metrolist.music.soundcloud.isSoundCloudId(song.id)) com.metrolist.music.ui.screens.artist.PlayerConcertCard(
                            song = song,
                            enabled = state.isExpanded,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                            onAllEvents = { artist ->
                                state.collapseSoft()
                                navController.navigate("concerts?artist=${android.net.Uri.encode(artist)}")
                            },
                        )
                        PlayerContextCards(song, beforeSongInfo = { PlayerNextCard(onOpenQueue = { showQueue = true }) }, onNavigate = { route ->
                            state.collapseSoft()
                            navController.navigate(route)
                        })
                    }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }

        if (mediaMetadata != null && !canvasFullscreen) {
            Box(Modifier.align(Alignment.TopCenter)) {
                ScrollAwarePlayerHeader(playerScrollState, landscapePlayer) { headerFraction ->
                    PlayerScrollHeader(mediaMetadata!!, headerFraction,
                        if (landscapePlayer) Color.Transparent else if (showCanvas) Color.Black else androidx.compose.ui.graphics.lerp(songColor, Color.Black, .75f),
                        currentSong?.song?.liked == true, effectiveIsPlaying,
                        if (headerFraction == 0f) 0f else (effectivePosition.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f),
                        onCollapse = { state.collapseSoft() }, onLike = playerConnection::toggleLike, onPlay = playerConnection::togglePlayPause,
                        more = {
                            IconButton(onClick = { showPlayerSettings = true }) {
                                Icon(painterResource(if (landscapePlayer) R.drawable.settings else R.drawable.more_horiz), stringResource(R.string.s16_player_options), tint = Color.White)
                            }
                        }, landscape = landscapePlayer)
                }
            }
        }
        if (showConnect) ConnectSheet(playerConnection.service.connectController,
            mediaMetadata?.let { it.title + " — " + it.artists.joinToString { artist -> artist.name } }.orEmpty(),
            onDismiss = { showConnect = false })

        if (showPlayerSettings && mediaMetadata != null) {
            PlayerSettingsSheet(mediaMetadata!!, onDismiss = { showPlayerSettings = false },
                onCanvasSettings = { showPlayerSettings = false; state.collapseSoft(); navController.navigate("settings/canvas") },
                onQueue = { showPlayerSettings = false; showQueue = true },
                onSongOptions = { showSongOptions(mediaMetadata!!) })
        }
        AnimatedVisibility(visible = canvasFullscreen && showCanvas,
            enter = fadeIn(tween(250)), exit = fadeOut(tween(180))) {
            mediaMetadata?.let { song ->
                CanvasFullscreenControls(song, currentSong?.song?.liked == true, effectiveIsPlaying,
                    (effectivePosition.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f),
                    onExit = { canvasFullscreen = false }, onLike = playerConnection::toggleLike, onPlay = playerConnection::togglePlayPause)
            }
        }

        if (showQueue && !isFullScreen && !canvasFullscreen) {
            ExpandableBottomSheet(
                onDismissRequest = { showQueue = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 1f),
                containerBrush = com.metrolist.music.ui.theme.screenHeaderBrush(),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Queue(
                    playerBottomSheetState = state,
                )
            }
        }
        // Override the sheet's predictive back while the Canvas owns the screen.
        BackHandler(enabled = canvasFullscreen) { canvasFullscreen = false }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InlineLyricsView(
    mediaMetadata: MediaMetadata?,
    showLyrics: Boolean,
    positionProvider: () -> Long,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val currentLyrics by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
    val queueWindows by playerConnection.queueWindows.collectAsStateWithLifecycle(initialValue = emptyList())
    val currentWindowIndex by playerConnection.currentWindowIndex.collectAsStateWithLifecycle(initialValue = -1)
    val lyrics = remember(currentLyrics) { currentLyrics?.lyrics?.trim() }
    val context = LocalContext.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()

    var appInForeground by remember {
        mutableStateOf(
            ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
        )
    }
    DisposableEffect(Unit) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer =
            LifecycleEventObserver { _, _ ->
                appInForeground = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val nextMetadata =
        remember(queueWindows, currentWindowIndex) {
            if (currentWindowIndex >= 0 && currentWindowIndex + 1 < queueWindows.size) {
                queueWindows[currentWindowIndex + 1].mediaItem.metadata
            } else {
                null
            }
        }

    LaunchedEffect(mediaMetadata?.id, currentLyrics) {
        if (mediaMetadata != null && currentLyrics == null) {
            delay(500)
            coroutineScope.launch(Dispatchers.IO) {
                try {
                    val entryPoint =
                        EntryPointAccessors.fromApplication(
                            context.applicationContext,
                            com.metrolist.music.di.LyricsHelperEntryPoint::class.java,
                        )
                    val lyricsHelper = entryPoint.lyricsHelper()
                    val fetchedLyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
                    database.saveFetchedLyricsIfMissing(LyricsEntity(mediaMetadata.id, fetchedLyricsWithProvider.lyrics, fetchedLyricsWithProvider.provider))
                } catch (e: Exception) {
                    // Handle error
                }
            }
        }
    }

    // Prefetch lyrics for the next queue item only while the lyrics pane is visible, the app is in the
    // foreground, and the current track's lyrics row has finished loading (avoids competing with the
    // active fetch).
    LaunchedEffect(
        nextMetadata?.id,
        showLyrics,
        appInForeground,
        mediaMetadata?.id,
        currentLyrics,
    ) {
        if (!showLyrics || !appInForeground || nextMetadata == null) return@LaunchedEffect
        val loadedForCurrent =
            currentLyrics?.let { lyrics ->
                mediaMetadata == null || lyrics.id == mediaMetadata.id
            } == true
        if (mediaMetadata != null && !loadedForCurrent) return@LaunchedEffect
        val nextId = nextMetadata.id
        delay(400)
        if (!showLyrics || !appInForeground || !isActive) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val existing = database.lyrics(nextId).first()
                if (existing != null) return@withContext
                val entryPoint =
                    EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        com.metrolist.music.di.LyricsHelperEntryPoint::class.java,
                    )
                val lyricsHelper = entryPoint.lyricsHelper()
                val fetched = lyricsHelper.getLyrics(nextMetadata)
                database.saveFetchedLyricsIfMissing(LyricsEntity(nextId, fetched.lyrics, fetched.provider))
            } catch (_: Exception) {
            }
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            lyrics == null -> {
                ContainedLoadingIndicator()
            }

            lyrics == LyricsEntity.LYRICS_NOT_FOUND -> {
                Text(
                    text = stringResource(R.string.lyrics_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }

            else -> {
                val lyricsContent: @Composable () -> Unit = {
                    Lyrics(
                        sliderPositionProvider = positionProvider,
                        modifier = Modifier.padding(horizontal = 24.dp),
                        showLyrics = showLyrics,
                    )
                }
                ProvideTextStyle(
                    value =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        ),
                ) {
                    lyricsContent()
                }
            }
        }
    }
}

// Keep position ticks and scroll animations out of the parent playback controls.
@Composable
private fun PlayerProgressContent(position: () -> Long, content: @Composable (Long) -> Unit) {
    content(position())
}

@Composable
private fun ScrollAwarePlayerHeader(
    scroll: androidx.compose.foundation.ScrollState,
    landscape: Boolean,
    content: @Composable (Float) -> Unit,
) {
    val threshold = with(LocalDensity.current) { (LocalConfiguration.current.screenHeightDp * 0.7f).dp.toPx() }
    val distance = with(LocalDensity.current) { 64.dp.toPx() }
    val target by remember(scroll, landscape, threshold, distance) {
        derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy()) {
            if (landscape) 0f else compactHeaderProgress(scroll.value.toFloat(), threshold, distance)
        }
    }
    val fraction by animateFloatAsState(target, animationSpec = tween(140), label = "compactSongHeader")
    content(if (landscape) 0f else fraction)
}

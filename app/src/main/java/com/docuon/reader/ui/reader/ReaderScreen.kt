package com.docuon.reader.ui.reader

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.docuon.reader.R
import com.docuon.reader.epub.ReaderTheme
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: String,
    viewModelStoreOwner: ViewModelStoreOwner,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    val viewModel: ReaderViewModel = viewModel(
        viewModelStoreOwner = viewModelStoreOwner,
        key = "reader_$bookId",
        factory = ReaderViewModel.Factory(app, bookId),
    )

    val state by viewModel.state.collectAsStateWithLifecycle()
    val style by viewModel.style.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var unlockPillVisible by remember { mutableStateOf(false) }
    var unlockPillTrigger by remember { mutableLongStateOf(0L) }
    var showToc by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var fragmentReqSeq by remember { mutableLongStateOf(0L) }
    var fragmentReq by remember { mutableStateOf<Pair<Long, String>?>(null) }

    // Auto-hide the floating Unlock pill after 2.5s
    LaunchedEffect(isLocked, unlockPillTrigger) {
        if (isLocked && unlockPillVisible) {
            delay(2500L)
            unlockPillVisible = false
        }
    }

    BackHandler {
        if (isLocked) {
            unlockPillVisible = true
            unlockPillTrigger += 1L
        } else {
            onBack()
        }
    }

    // Hide/show system bars with reader controls and restore appearance on exit
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val systemDark = isSystemInDarkTheme()
    val barsVisible = controlsVisible && !isLocked
    LaunchedEffect(barsVisible, style.theme, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val lightBars = style.theme != ReaderTheme.DARK
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
        if (barsVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity, systemDark) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !systemDark
            controller.isAppearanceLightNavigationBars = !systemDark
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val bgColor = remember(style.theme) {
        Color(android.graphics.Color.parseColor(style.theme.bg))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        when {
            state.error != null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.error.orEmpty(),
                        color = Color(android.graphics.Color.parseColor(style.theme.fg)),
                    )
                }
            }

            state.html == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            else -> {
                ChapterWebView(
                    html = state.html!!,
                    loadId = state.loadId,
                    restoreProgressProvider = { viewModel.latestProgress() },
                    restoreFragment = state.restoreFragment,
                    scrollToFragmentRequest = fragmentReq,
                    isLocked = isLocked,
                    style = style,
                    resourceServer = viewModel.resourceServer,
                    onScroll = { viewModel.onScroll(it) },
                    onTap = {
                        if (isLocked) {
                            unlockPillVisible = !unlockPillVisible
                            if (unlockPillVisible) unlockPillTrigger += 1L
                        } else {
                            controlsVisible = !controlsVisible
                        }
                    },
                    onNextChapter = { viewModel.next() },
                    onPrevChapter = { viewModel.prev(atEnd = true) },
                    onInternalLink = { zipPath, fragment ->
                        if (isLocked) return@ChapterWebView
                        val target = viewModel.linkToChapter(zipPath)
                        if (target != null) {
                            if (target == state.index) {
                                if (!fragment.isNullOrEmpty()) {
                                    fragmentReqSeq += 1L
                                    fragmentReq = fragmentReqSeq to fragment
                                }
                            } else {
                                viewModel.goTo(target, 0f, fragment)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                )
            }
        }

        // Top overlay bar
        AnimatedVisibility(
            visible = controlsVisible && !isLocked,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val chapterTitle = state.chapters.getOrNull(state.index)?.title ?: state.title
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back_desc),
                            )
                        }
                    },
                    title = {
                        Text(
                            text = chapterTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                isLocked = true
                                controlsVisible = false
                                showToc = false
                                showSettings = false
                                unlockPillVisible = true
                                unlockPillTrigger += 1L
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = stringResource(R.string.lock_screen_desc),
                            )
                        }
                        IconButton(
                            onClick = { showToc = true },
                            enabled = state.chapters.isNotEmpty(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.List,
                                contentDescription = stringResource(R.string.toc_desc),
                            )
                        }
                        TextButton(onClick = { showSettings = true }) {
                            Text(
                                text = "Aa",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    },
                )
            }
        }

        // Bottom chapter navigation bar
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && state.chapters.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = { viewModel.prev() },
                        enabled = state.index > 0,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                        )
                        Text(text = stringResource(R.string.prev_chapter))
                    }

                    Text(
                        text = stringResource(
                            R.string.chapter_counter,
                            state.index + 1,
                            state.chapters.size,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )

                    TextButton(
                        onClick = { viewModel.next() },
                        enabled = state.index + 1 < state.chapters.size,
                    ) {
                        Text(text = stringResource(R.string.next_chapter))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    }
                }
            }
        }

        // Floating Unlock pill when screen is locked and tapped
        AnimatedVisibility(
            visible = isLocked && unlockPillVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            FilledTonalButton(
                onClick = {
                    isLocked = false
                    unlockPillVisible = false
                    controlsVisible = true
                },
                shape = RoundedCornerShape(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.unlock_screen))
            }
        }
    }

    if (showToc && !isLocked && state.chapters.isNotEmpty()) {
        TocSheet(
            chapters = state.chapters,
            currentIndex = state.index,
            onSelect = { viewModel.goTo(it, 0f) },
            onDismiss = { showToc = false },
        )
    }

    if (showSettings && !isLocked) {
        SettingsSheet(
            style = style,
            onStyleChange = { viewModel.updateStyle(it) },
            onDismiss = { showSettings = false },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

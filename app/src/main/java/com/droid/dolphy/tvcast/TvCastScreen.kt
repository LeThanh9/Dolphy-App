package com.droid.dolphy.tvcast

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.NavController
import com.droid.dolphy.BlurHeaderBox
import com.droid.dolphy.MaterialButton
import com.droid.dolphy.MaterialCard
import com.droid.dolphy.R
import com.droid.dolphy.getSegmentedShape

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
fun SmartTvCastScreen(navController: NavController, model: TvCastViewModel = viewModel()) {
    val context = LocalContext.current
    val state by model.state.collectAsState()
    val scheme = MaterialTheme.colorScheme

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(model::importVideo)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        model.discover()
    }

    fun launchDiscovery() {
        if (Build.VERSION.SDK_INT >= 36 &&
            ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
        } else {
            model.discover()
        }
    }

    LaunchedEffect(Unit) {
        launchDiscovery()
    }

    BlurHeaderBox(
        title = stringResource(R.string.smarttv_cast_title),
        onBack = { navController.popBackStack() },
        accentColor = scheme.primary,
    ) { headerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = headerPadding + 12.dp,
                bottom = 132.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "video_picker_preview") {
                VideoPickerAndPreviewCard(
                    state = state,
                    onPickVideo = { picker.launch("video/*") },
                    onOpenBrowser = { url ->
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url.replace(Regex("/video(\\.[a-zA-Z0-9]+)?$"), "/play")))
                            )
                        }
                    },
                )
            }

            item(key = "scanner_header") {
                NetworkScannerCard(
                    scanning = state.scanning,
                    deviceCount = state.devices.size,
                    onToggleScan = {
                        if (state.scanning) model.stopDiscovery() else launchDiscovery()
                    },
                )
            }

itemsIndexed(
                    items = state.devices,
                    key = { _, device -> device.id },
                ) { index, device ->
                    val isBusy = state.castingDeviceId == device.id
                    val isActive = state.activeDeviceId == device.id || device.isConnected
                    val subtitleParts = buildList {
                        device.ip?.let { add(it) }
                        if (device.protocols.isNotEmpty()) {
                            add(device.protocols.joinToString(" • "))
                        } else if (!device.modelName.isNullOrBlank()) {
                            add(device.modelName)
                        }
                    }

                    MaterialCard(
                        modifier = Modifier.fillMaxWidth(),
                        accentColor = scheme.primary,
                        shape = getSegmentedShape(index, state.devices.size, cornerRadius = 24.dp, innerRadius = 10.dp),
                        contentPadding = 0.dp,
                        onClick = { model.castTo(device) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isActive) {
                                    scheme.primary.copy(alpha = 0.22f)
                                } else {
                                    scheme.surfaceContainerHigh
                                },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Tv,
                                        contentDescription = null,
                                        tint = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subtitleParts.isNotEmpty()) {
                                    Text(
                                        text = subtitleParts.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            FilledTonalIconButton(
                                onClick = { model.castTo(device) },
                                enabled = !isBusy && !state.importing,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (isActive) {
                                        scheme.primary
                                    } else {
                                        scheme.primary.copy(alpha = 0.16f)
                                    },
                                    contentColor = if (isActive) scheme.onPrimary else scheme.primary,
                                ),
                                modifier = Modifier.size(42.dp),
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = scheme.primary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isActive) Icons.Default.CastConnected else Icons.Default.Cast,
                                        contentDescription = stringResource(R.string.smarttv_cast_title),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun VideoPickerAndPreviewCard(
    state: TvCastState,
    onPickVideo: () -> Unit,
    onOpenBrowser: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    MaterialCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = scheme.primary,
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = scheme.primary.copy(alpha = 0.15f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.VideoFile,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.videoTitle ?: stringResource(R.string.smarttv_cast_pick_video),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.notice != null) {
                        Text(
                            text = state.notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.noticeIsError) scheme.error else scheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.importing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = scheme.primary,
                    )
                }
            }

            MaterialButton(
                text = stringResource(
                    if (state.selectedUri != null) R.string.smarttv_cast_change_video
                    else R.string.smarttv_cast_choose_video
                ),
                onClick = onPickVideo,
                enabled = !state.importing,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.selectedUri != null) {
                MutedVideoPreview(
                    uri = state.selectedUri,
                    importing = state.importing,
                )
            }

            if (state.videoUrl != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.cast_browser_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(
                        onClick = { onOpenBrowser(state.videoUrl) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.smarttv_cast_open_local_site),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MutedVideoPreview(
    uri: Uri,
    importing: Boolean,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var videoAspectRatio by remember(uri) { mutableFloatStateOf(16f / 9f) }

    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            setMediaItem(MediaItem.fromUri(uri))
            addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        val ratio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) /
                            videoSize.height.toFloat()
                        if (ratio.isFinite() && ratio > 0.1f) {
                            videoAspectRatio = ratio
                        }
                    }
                }
            })
            prepare()
        }
    }

    DisposableEffect(player) {
        onDispose {
            player.setVideoTextureView(null)
            player.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0A0C10)),
        contentAlignment = Alignment.Center,
    ) {
        val frameRatio = 16f / 9f
        val videoModifier = if (videoAspectRatio >= frameRatio) {
            Modifier
                .fillMaxWidth()
                .aspectRatio(videoAspectRatio)
        } else {
            Modifier
                .fillMaxHeight()
                .aspectRatio(videoAspectRatio)
        }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    player.setVideoTextureView(tv)
                }
            },
            update = { tv ->
                player.setVideoTextureView(tv)
            },
            modifier = videoModifier,
        )

        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.62f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = stringResource(R.string.smarttv_cast_muted_preview),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (importing) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 3.dp,
                    color = scheme.primary,
                )
            }
        }
    }
}

@Composable
private fun NetworkScannerCard(
    scanning: Boolean,
    deviceCount: Int,
    onToggleScan: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "tv-scanner")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sweep",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1_500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    0f to scheme.primaryContainer,
                    0.6f to scheme.secondaryContainer,
                    1f to scheme.surfaceContainerHigh,
                )
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val r = (size.minDimension / 2f) * if (scanning) pulse else 0.92f
                        drawCircle(
                            color = scheme.onPrimaryContainer.copy(alpha = 0.16f),
                            radius = r,
                            style = Stroke(width = 1.5.dp.toPx()),
                        )
                        if (scanning) {
                            rotate(sweep) {
                                drawArc(
                                    color = scheme.primary,
                                    startAngle = -35f,
                                    sweepAngle = 70f,
                                    useCenter = false,
                                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.Radar,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.smarttv_cast_scanner_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer,
                    )
                    Text(
                        text = if (scanning) {
                            stringResource(R.string.smarttv_cast_scanner_scanning)
                        } else {
                            stringResource(R.string.smarttv_cast_scanner_found, deviceCount)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onPrimaryContainer.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                FilledTonalIconButton(
                    onClick = onToggleScan,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = scheme.surface.copy(alpha = 0.55f),
                        contentColor = scheme.onSurface,
                    ),
                ) {
                    Icon(
                        imageVector = if (scanning) Icons.Default.Stop else Icons.Default.Refresh,
                        contentDescription = stringResource(
                            if (scanning) R.string.smarttv_cast_stop_btn else R.string.smarttv_cast_scan_btn
                        ),
                    )
                }
            }

            if (scanning) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = scheme.primary,
                    trackColor = scheme.onPrimaryContainer.copy(alpha = 0.12f),
                )
            }
        }
    }
}

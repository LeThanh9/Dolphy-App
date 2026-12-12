package com.droid.dolphy.network

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.droid.dolphy.BlurHeaderBox
import com.droid.dolphy.ColorUiCard
import com.droid.dolphy.ColorUiHorizontalDivider
import com.droid.dolphy.ColorUiLinearProgressIndicator
import com.droid.dolphy.GreenSuccess
import com.droid.dolphy.LocalColorUiEnabled
import com.droid.dolphy.R
import com.droid.dolphy.couiColorsFromMaterialScheme
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlin.math.roundToInt

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
fun LanCollapseScreen(navController: NavController) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val model: LanCollapseViewModel = viewModel()
    val state by model.state.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val running = state.phase == LanPhase.DISCOVERING || state.phase == LanPhase.CHECKING
    val logsVisible = running || state.phase == LanPhase.DONE || state.logs.isNotEmpty()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { model.start() }

    fun launchOrStop() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (running) {
            model.stop()
        } else if (Build.VERSION.SDK_INT >= 36 &&
            ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
        } else {
            model.start()
        }
    }

    BackHandler(enabled = running) { model.stop() }

    val themedBody: @Composable () -> Unit = {
        BlurHeaderBox(
            title = stringResource(R.string.smart_check_title),
            onBack = { navController.popBackStack() },
            accentColor = accent,
        ) { headerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = headerPadding + 12.dp, bottom = 20.dp),
            ) {
                LanCollapseSummaryCard(
                    state = state,
                    running = running,
                    accent = accent,
                )

                Spacer(Modifier.height(14.dp))

                MorphingStartButtonWithLogFrame(
                    running = running,
                    phase = state.phase,
                    progress = if (state.total > 0) state.done.toFloat() / state.total else state.progress,
                    logsVisible = logsVisible,
                    logs = state.logs,
                    onClick = { launchOrStop() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                )
            }
        }
    }

    if (LocalColorUiEnabled.current) {
        themedBody()
    } else {
        val scheme = MaterialTheme.colorScheme
        val fallbackCoui = remember(scheme, isDark) { couiColorsFromMaterialScheme(scheme, isDark) }
        COUITheme(colors = fallbackCoui) {
            themedBody()
        }
    }
}

@Composable
private fun LanCollapseSummaryCard(
    state: LanCollapseState,
    running: Boolean,
    accent: Color,
) {
    val scheme = MaterialTheme.colorScheme
    ColorUiCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 18.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Radar,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.smart_check_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = when (state.phase) {
                            LanPhase.DISCOVERING -> stringResource(R.string.smart_check_phase_discover)
                            LanPhase.CHECKING -> stringResource(R.string.smart_check_phase_check)
                            LanPhase.DONE -> stringResource(R.string.smart_check_phase_done)
                            LanPhase.IDLE -> stringResource(R.string.smart_check_subtitle)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = stringResource(R.string.smart_check_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )

            if (running || state.phase == LanPhase.DONE) {
                ColorUiLinearProgressIndicator(
                    progress = if (state.phase == LanPhase.DISCOVERING) null else state.progress.coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MorphingStartButtonWithLogFrame(
    running: Boolean,
    phase: LanPhase,
    progress: Float,
    logsVisible: Boolean,
    logs: List<LanLogEntry>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }





    val expanded = logsVisible

    val containerHeight by animateDpAsState(
        targetValue = if (expanded) 268.dp else 54.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
        label = "morph_container_height",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (expanded) 26.dp else 27.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "morph_corner",
    )
    val containerColor by animateColorAsState(
        targetValue = if (expanded) scheme.surfaceContainerLow else scheme.primary,
        animationSpec = tween(340, easing = FastOutSlowInEasing),
        label = "morph_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (expanded) scheme.outlineVariant.copy(alpha = 0.55f) else Color.Transparent,
        animationSpec = tween(340),
        label = "morph_border",
    )
    val foregroundColor by animateColorAsState(
        targetValue = when {
            !expanded -> scheme.onPrimary
            running -> scheme.error
            else -> scheme.primary
        },
        animationSpec = tween(260),
        label = "morph_fg",
    )
    val logsAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (expanded) 420 else 160,
            delayMillis = if (expanded) 200 else 0,
            easing = FastOutSlowInEasing,
        ),
        label = "morph_logs_alpha",
    )

    val label = when {
        running -> "${stringResource(R.string.smart_check_stop)} · ${(progress.coerceIn(0f, 1f) * 100f).roundToInt()}%"
        phase == LanPhase.DONE -> stringResource(R.string.smart_check_btn_again)
        else -> stringResource(R.string.smart_check_btn_start)
    }
    val icon = when {
        running -> Icons.Default.Stop
        phase == LanPhase.DONE -> Icons.Default.Refresh
        else -> Icons.Default.PlayArrow
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = foregroundColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = foregroundColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = foregroundColor,
                        maxLines = 1,
                    )
                }
            }

            if (expanded) {
                Box(modifier = Modifier.fillMaxSize().alpha(logsAlpha)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        ColorUiHorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        LogFrameHeader(
                            running = running,
                            count = logs.size,
                            accent = scheme.primary,
                        )
                        if (logs.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.smart_check_logs_waiting),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(logs, key = { it.id }) { entry ->
                                    LanLogRow(entry = entry, accent = scheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogFrameHeader(
    running: Boolean,
    count: Int,
    accent: Color,
) {
    val scheme = MaterialTheme.colorScheme
    val pulse = if (running) {
        val transition = rememberInfiniteTransition(label = "log_pulse")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dot_alpha",
        ).value
    } else {
        1f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .alpha(pulse)
                .background(if (running) accent else GreenSuccess),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.smart_check_logs_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LanLogRow(entry: LanLogEntry, accent: Color) {
    val scheme = MaterialTheme.colorScheme
    val tagColor = when (entry.level) {
        LanLogLevel.SUCCESS -> GreenSuccess
        LanLogLevel.ACTION -> accent
        LanLogLevel.WARN -> Color(0xFFFFB300)
        LanLogLevel.ERROR -> scheme.error
        LanLogLevel.INFO -> scheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = entry.time,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(tagColor.copy(alpha = 0.14f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(
                text = entry.tag,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = tagColor,
            )
        }
        Text(
            text = entry.message,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

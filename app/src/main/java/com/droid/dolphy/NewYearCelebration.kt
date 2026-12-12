package com.droid.dolphy

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

object NewYearCelebration {
    const val CHANNEL_ID = "dolphy_new_year_channel"
    const val NOTIFICATION_ID = 20270101
    const val ACTION_NEW_YEAR_TRIGGER = "com.droid.dolphy.action.NEW_YEAR_TRIGGER"

    private const val PREFS_NAME = "dolphy_new_year_prefs"
    private const val KEY_NOTIFIED_YEAR = "notified_year"
    private const val KEY_PLAYED_YEAR = "played_year"

    private val _liveTriggers = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val liveTriggers = _liveTriggers.asSharedFlow()

    fun nextJanFirstMidnightMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val target = Calendar.getInstance().apply {
            clear()
            set(now.get(Calendar.YEAR) + 1, Calendar.JANUARY, 1, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return target.timeInMillis
    }

    fun currentYear(nowMillis: Long = System.currentTimeMillis()): Int {
        return Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
    }

    fun isJanFirstToday(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return cal.get(Calendar.MONTH) == Calendar.JANUARY && cal.get(Calendar.DAY_OF_MONTH) == 1
    }

    fun shouldPlayOnOpen(context: Context, nowMillis: Long = System.currentTimeMillis()): Int? {
        if (!isJanFirstToday(nowMillis)) return null
        val year = currentYear(nowMillis)
        val played = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PLAYED_YEAR, 0)
        return if (played < year) year else null
    }

    fun markFireworksPlayed(context: Context, year: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PLAYED_YEAR, year)
            .apply()
    }

    fun notifyLiveCelebration(year: Int) {
        _liveTriggers.tryEmit(year)
    }

    fun scheduleNextMidnightAlarm(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = nextJanFirstMidnightMillis()
        val intent = Intent(appContext, NewYearAlarmReceiver::class.java).apply {
            action = ACTION_NEW_YEAR_TRIGGER
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(appContext, NOTIFICATION_ID, intent, flags)

        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    fun showNewYearNotificationIfNeeded(context: Context, year: Int = currentYear()) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_NOTIFIED_YEAR, 0) >= year) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Dolphy Holiday",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "New Year greeting and celebration"
                enableLights(true)
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = appContext.getString(R.string.new_year_notification_title)
        val body = appContext.getString(R.string.new_year_notification_body)

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .build()

        runCatching {
            manager.notify(NOTIFICATION_ID, notification)
            prefs.edit().putInt(KEY_NOTIFIED_YEAR, year).apply()
        }
    }
}

class NewYearAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            NewYearCelebration.ACTION_NEW_YEAR_TRIGGER -> {
                val year = NewYearCelebration.currentYear()
                NewYearCelebration.showNewYearNotificationIfNeeded(context, year)
                NewYearCelebration.notifyLiveCelebration(year)
                NewYearCelebration.scheduleNextMidnightAlarm(context)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                NewYearCelebration.scheduleNextMidnightAlarm(context)
            }
        }
    }
}

private data class FireworkSpark(
    val angle: Float,
    val speed: Float,
    val drag: Float,
    val size: Float,
    val color: Color,
    val twinkleFreq: Float,
    val twinklePhase: Float,
)

private data class FireworkBurst(
    val launchDelaySec: Float,
    val startXFraction: Float,
    val targetXFraction: Float,
    val targetYFraction: Float,
    val ascendDurationSec: Float,
    val burstDurationSec: Float,
    val coreColor: Color,
    val sparks: List<FireworkSpark>,
)

@Composable
fun NewYearFireworksOverlay(
    visible: Boolean,
    accentColor: Color,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalDurationSec = 14.5f
    val bursts = remember(accentColor, visible) {
        if (!visible) emptyList() else generateFireworkShow(accentColor)
    }
    var elapsedNs by remember(visible) { mutableLongStateOf(0L) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        val startNs = withFrameNanos { it }
        while (true) {
            val frameNs = withFrameNanos { it }
            elapsedNs = frameNs - startNs
            val sec = elapsedNs / 1_000_000_000f
            if (sec >= totalDurationSec) {
                onFinished()
                break
            }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(250)),
        exit = fadeOut(tween(700)),
        modifier = modifier,
    ) {
        val elapsedSec = elapsedNs / 1_000_000_000f
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            for (burst in bursts) {
                val t = elapsedSec - burst.launchDelaySec
                if (t < 0f) continue

                val targetX = burst.targetXFraction * w
                val targetY = burst.targetYFraction * h

                if (t < burst.ascendDurationSec) {
                    val p = (t / burst.ascendDurationSec).coerceIn(0f, 1f)
                    val eased = 1f - (1f - p) * (1f - p)
                    val curX = (burst.startXFraction * w) + (targetX - burst.startXFraction * w) * p
                    val curY = h * 0.96f + (targetY - h * 0.96f) * eased

                    for (tail in 0..7) {
                        val tp = (p - tail * 0.025f).coerceAtLeast(0f)
                        val tEased = 1f - (1f - tp) * (1f - tp)
                        val tx = (burst.startXFraction * w) + (targetX - burst.startXFraction * w) * tp
                        val ty = h * 0.96f + (targetY - h * 0.96f) * tEased
                        val alpha = (1f - tail / 8f) * 0.72f
                        drawCircle(
                            color = burst.coreColor.copy(alpha = alpha),
                            radius = (4.5f - tail * 0.45f).coerceAtLeast(1f),
                            center = Offset(tx, ty),
                            blendMode = BlendMode.Plus,
                        )
                    }
                    drawCircle(
                        color = Color.White.copy(alpha = 0.95f),
                        radius = 5.5f,
                        center = Offset(curX, curY),
                        blendMode = BlendMode.Plus,
                    )
                } else {
                    val bt = t - burst.ascendDurationSec
                    if (bt > burst.burstDurationSec) continue
                    val life = (bt / burst.burstDurationSec).coerceIn(0f, 1f)
                    val flashAlpha = ((1f - life * 4.5f).coerceIn(0f, 1f)) * 0.45f
                    if (flashAlpha > 0f) {
                        drawCircle(
                            color = burst.coreColor.copy(alpha = flashAlpha),
                            radius = (w * 0.16f) * (0.35f + life * 2.2f),
                            center = Offset(targetX, targetY),
                            blendMode = BlendMode.Plus,
                        )
                    }

                    val gravity = 165f
                    val fadeOut = (1f - life * life).coerceIn(0f, 1f)
                    for (spark in burst.sparks) {
                        val decay = (1f - kotlin.math.exp((-spark.drag * bt).toDouble())).toFloat() / spark.drag
                        val sx = targetX + cos(spark.angle) * spark.speed * decay
                        val sy = targetY + sin(spark.angle) * spark.speed * decay + 0.5f * gravity * bt * bt
                        val twinkle = 0.65f + 0.35f * sin(bt * spark.twinkleFreq + spark.twinklePhase)
                        val a = (fadeOut * twinkle).coerceIn(0f, 1f)
                        if (a <= 0.02f) continue

                        val prevT = (bt - 0.055f).coerceAtLeast(0f)
                        val prevDecay = (1f - kotlin.math.exp((-spark.drag * prevT).toDouble())).toFloat() / spark.drag
                        val px = targetX + cos(spark.angle) * spark.speed * prevDecay
                        val py = targetY + sin(spark.angle) * spark.speed * prevDecay + 0.5f * gravity * prevT * prevT

                        drawLine(
                            color = spark.color.copy(alpha = a * 0.65f),
                            start = Offset(px, py),
                            end = Offset(sx, sy),
                            strokeWidth = spark.size * 0.7f,
                            blendMode = BlendMode.Plus,
                        )
                        drawCircle(
                            color = spark.color.copy(alpha = a),
                            radius = spark.size,
                            center = Offset(sx, sy),
                            blendMode = BlendMode.Plus,
                        )
                    }
                }
            }
        }
    }
}

private fun generateFireworkShow(accentColor: Color): List<FireworkBurst> {
    val palette = listOf(
        accentColor,
        Color(0xFFFFD54F),
        Color(0xFF40C4FF),
        Color(0xFFFF5252),
        Color(0xFF69F0AE),
        Color(0xFFE040FB),
        Color(0xFFFFFFFF),
    )
    val rng = Random(System.currentTimeMillis())
    val count = 16
    return List(count) { idx ->
        val launchDelay = idx * 0.72f + rng.nextFloat() * 0.25f
        val startX = 0.2f + rng.nextFloat() * 0.6f
        val targetX = 0.14f + rng.nextFloat() * 0.72f
        val targetY = 0.14f + rng.nextFloat() * 0.36f
        val baseColor = palette[idx % palette.size]
        val secondaryColor = palette[(idx + 2) % palette.size]
        val sparkCount = 46 + rng.nextInt(26)
        val sparks = List(sparkCount) { s ->
            val angle = (2.0 * PI * s / sparkCount + (rng.nextFloat() - 0.5f) * 0.14).toFloat()
            val ringLayer = if (s % 3 == 0) 0.58f else 1f
            val speed = (220f + rng.nextFloat() * 210f) * ringLayer
            FireworkSpark(
                angle = angle,
                speed = speed,
                drag = 1.6f + rng.nextFloat() * 0.7f,
                size = 2.6f + rng.nextFloat() * 2.8f,
                color = if (s % 4 == 0) Color.White else if (s % 2 == 0) baseColor else secondaryColor,
                twinkleFreq = 12f + rng.nextFloat() * 16f,
                twinklePhase = rng.nextFloat() * 6.28f,
            )
        }
        FireworkBurst(
            launchDelaySec = launchDelay,
            startXFraction = startX,
            targetXFraction = targetX,
            targetYFraction = targetY,
            ascendDurationSec = 0.52f + rng.nextFloat() * 0.18f,
            burstDurationSec = 2.1f + rng.nextFloat() * 0.65f,
            coreColor = baseColor,
            sparks = sparks,
        )
    }
}

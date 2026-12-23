package com.rc.android.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * RyoDesk personalization kept in the existing `rc_settings` prefs file:
 * a custom home wallpaper (copied into app storage so no storage grant is
 * needed on later launches) and the clock's 24-hour preference.
 */
object RyoDeskHome {
    private const val PREFS = "rc_settings"
    private const val KEY_WALLPAPER = "ryodesk_wallpaper"
    private const val KEY_CLOCK_24H = "ryodesk_clock_24h"
    private const val WALLPAPER_FILE = "ryodesk_wallpaper.img"
    private const val MAX_EDGE = 1600
    private const val MAX_SOURCE_BYTES = 40L * 1024 * 1024

    var wallpaper by mutableStateOf<ImageBitmap?>(null)
        private set
    var wallpaperPath by mutableStateOf<String?>(null)
        private set
    var clock24h by mutableStateOf(true)
        private set

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        clock24h = prefs.getBoolean(KEY_CLOCK_24H, true)
        wallpaperPath = prefs.getString(KEY_WALLPAPER, null)?.takeIf { File(it).isFile }
    }

    fun setClock24h(context: Context, value: Boolean) {
        clock24h = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CLOCK_24H, value).apply()
    }

    suspend fun loadWallpaper(context: Context) {
        val path = wallpaperPath
        if (path == null) {
            wallpaper = null
            return
        }
        wallpaper = withContext(Dispatchers.IO) { decodeScaled(path) }
    }

    /**
     * Copies the picked photo into `filesDir` and keeps a downsampled bitmap
     * for drawing. The copy makes the choice survive app restarts and
     * one-shot SAF grants; a corrupt or oversized pick leaves the old one.
     */
    suspend fun pickWallpaper(context: Context, uri: Uri): Boolean {
        val app = context.applicationContext
        val dest = File(app.filesDir, WALLPAPER_FILE)
        val decoded = withContext(Dispatchers.IO) {
            try {
                val input = app.contentResolver.openInputStream(uri) ?: return@withContext null
                input.use { src -> dest.outputStream().use { out -> src.copyTo(out) } }
                if (dest.length() > MAX_SOURCE_BYTES) {
                    dest.delete()
                    return@withContext null
                }
                decodeScaled(dest.absolutePath)?.also {
                    app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putString(KEY_WALLPAPER, dest.absolutePath).apply()
                }
            } catch (e: Exception) {
                dest.delete()
                null
            }
        } ?: return false
        wallpaperPath = dest.absolutePath
        wallpaper = decoded
        return true
    }

    fun clearWallpaper(context: Context) {
        val app = context.applicationContext
        File(app.filesDir, WALLPAPER_FILE).delete()
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_WALLPAPER).apply()
        wallpaperPath = null
        wallpaper = null
    }

    private fun sampleSize(w: Int, h: Int): Int {
        var s = 1
        while (w / s > MAX_EDGE || h / s > MAX_EDGE) s *= 2
        return s
    }

    private fun decodeScaled(path: String): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
        }
        return try {
            BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}

/**
 * Home card above the device list: greeting, Indonesian date, and a live
 * clock that ticks once a second (with tabular digits so the width is steady).
 */
@Composable
fun RyoDeskClockCard(modifier: Modifier = Modifier) {
    val s = RcL10n.current
    val idLocale = remember { Locale("id", "ID") }
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            now = Date()
            delay(1000L - System.currentTimeMillis() % 1000L)
        }
    }
    val hour = remember(now) { Calendar.getInstance().apply { time = now }.get(Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) {
        in 4..10 -> if (s.isEn) IdText.tr("Good morning") else "早上好"
        in 11..14 -> if (s.isEn) IdText.tr("Good afternoon") else "中午好"
        in 15..17 -> if (s.isEn) IdText.tr("Good evening") else "下午好"
        else -> if (s.isEn) IdText.tr("Good night") else "晚上好"
    }
    val use24h = RyoDeskHome.clock24h
    val timeText = remember(now, use24h) {
        SimpleDateFormat(if (use24h) "HH:mm:ss" else "hh:mm:ss a", idLocale).format(now)
    }
    val dateText = remember(now) {
        SimpleDateFormat("EEEE, d MMMM yyyy", idLocale).format(now)
    }
    LiquidGlassGroup(modifier = modifier, cornerRadius = 28.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = greeting,
                    color = RcThemeColors.current.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(RcThemeColors.current.accentTint)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (use24h) {
                            if (s.isEn) IdText.tr("24-hour") else "24 小时"
                        } else {
                            if (s.isEn) IdText.tr("12-hour") else "12 小时"
                        },
                        color = RcThemeColors.current.accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = timeText,
                color = RcThemeColors.current.label,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                fontSize = 36.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.8).sp,
                lineHeight = 40.sp,
                maxLines = 1,
            )
            Text(
                text = dateText,
                color = RcThemeColors.current.label2,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

package com.example.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.app.Person
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.ShareReceiveActivity
import com.example.data.local.NtfyChannelEntity

class ShareShortcutManager(private val context: Context) {

    fun syncShortcuts(enabledChannels: List<NtfyChannelEntity>) {
        val maxShortcuts = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
            .coerceAtLeast(4)

        val shortcuts = enabledChannels
            .take(maxShortcuts)
            .mapIndexed { index, channel ->
                val shortcutId = shortcutIdFor(channel.id)
                val label = channel.displayName.ifBlank { channel.topic }
                val person = Person.Builder()
                    .setName(label)
                    .setKey(channel.topic)
                    .build()

                val intent = Intent(context, ShareReceiveActivity::class.java).apply {
                    action = Intent.ACTION_SEND
                    putExtra(EXTRA_CHANNEL_ID, channel.id)
                }

                ShortcutInfoCompat.Builder(context, shortcutId)
                    .setShortLabel(label.take(25))
                    .setLongLabel("$label • /${channel.topic}")
                    .setIcon(IconCompat.createWithAdaptiveBitmap(createAvatarBitmap(label, channel.colorIndex)))
                    .setPerson(person)
                    .setLongLived(true)
                    .setRank(index)
                    .setCategories(setOf(SHARE_CATEGORY))
                    .setIntent(intent)
                    .build()
            }

        runCatching {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            if (shortcuts.isNotEmpty()) {
                ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            }
        }
    }

    private fun createAvatarBitmap(label: String, colorIndex: Int): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val palette = CHANNEL_PALETTE
        val bgColor = palette[colorIndex.mod(palette.size)]
        canvas.drawColor(bgColor)

        val initials = label.trim()
            .split(Regex("""[\s_\-]+"""))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifEmpty { "N" }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (initials.length == 1) 76f else 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textY = (size / 2f) - ((textPaint.descent() + textPaint.ascent()) / 2f)
        canvas.drawText(initials, size / 2f, textY, textPaint)
        return bitmap
    }

    companion object {
        const val SHARE_CATEGORY = "com.example.category.NTFY_CHANNEL_SHARE"
        const val EXTRA_CHANNEL_ID = "extra_ntfy_channel_id"
        private const val SHORTCUT_PREFIX = "ntfy_channel_"

        val CHANNEL_PALETTE = listOf(
            0xFF145369.toInt(), // Petrol Teal
            0xFF2B6B52.toInt(), // Forest Sage
            0xFF4F5D8A.toInt(), // Slate Indigo
            0xFF8C5A2B.toInt(), // Warm Terracotta
            0xFF7B4363.toInt(), // Deep Plum
            0xFF2C6E7F.toInt(), // Ocean Cyan
            0xFF9E3B49.toInt(), // Crimson Berry
            0xFF5A6D36.toInt(), // Olive Moss
            0xFF2E5B9A.toInt(), // Cobalt Blue
            0xFF45525B.toInt()  // Charcoal Slate
        )

        fun shortcutIdFor(channelId: Long): String = "$SHORTCUT_PREFIX$channelId"

        fun channelIdFromShortcutId(shortcutId: String?): Long? {
            if (shortcutId.isNullOrBlank() || !shortcutId.startsWith(SHORTCUT_PREFIX)) return null
            return shortcutId.removePrefix(SHORTCUT_PREFIX).toLongOrNull()
        }
    }
}

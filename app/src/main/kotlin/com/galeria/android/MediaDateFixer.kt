package com.galeria.android

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Where a photo's real date can be read, for "Corrigir data da foto". */
internal object MediaDateRules {
    // 20261129, 2026-11-29, 2026_11_29 with an optional time right after (103000, 10-30-00, 10.30.00).
    private val nameDate = Regex(
        "(?<!\\d)((?:19|20)\\d{2})[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\\d|3[01])" +
            "(?:[-_ .T]?([01]\\d|2[0-3])[-_.:]?([0-5]\\d)[-_.:]?([0-5]\\d))?(?!\\d)"
    )

    /** The date written in a file name, like IMG-20261129-WA0026 or PXL_20261129_103000, in millis. */
    fun fromName(name: String, zone: TimeZone = TimeZone.getDefault()): NameDate? {
        val match = nameDate.find(name) ?: return null
        val (year, month, day, hour, minute, second) = match.destructured
        val calendar = Calendar.getInstance(zone, Locale.ROOT).apply {
            clear()
            isLenient = false
            set(year.toInt(), month.toInt() - 1, day.toInt(),
                hour.toIntOrNull() ?: 0, minute.toIntOrNull() ?: 0, second.toIntOrNull() ?: 0)
        }
        val millis = runCatching { calendar.timeInMillis }.getOrNull() ?: return null
        return NameDate(millis, hasTime = hour.isNotEmpty())
    }

    data class NameDate(val millis: Long, val hasTime: Boolean)

    /** EXIF "2026:11:29 10:30:00", in millis. */
    fun fromExif(value: String?, zone: TimeZone = TimeZone.getDefault()): Long? {
        val parts = value?.trim()?.split(':', ' ')?.mapNotNull { it.toIntOrNull() } ?: return null
        if (parts.size < 6 || parts[0] < 1900) return null
        return runCatching {
            Calendar.getInstance(zone, Locale.ROOT).apply {
                clear()
                isLenient = false
                set(parts[0], parts[1] - 1, parts[2], parts[3], parts[4], parts[5])
            }.timeInMillis
        }.getOrNull()
    }

    /**
     * The date the gallery should show, in seconds, or null when [currentSeconds] is already right.
     * A name with only the day keeps the time of day the file had, so photos of the same day keep
     * their order.
     */
    fun corrected(exifMillis: Long?, name: NameDate?, currentSeconds: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        val wanted = when {
            exifMillis != null -> exifMillis / 1000L
            name == null -> return null
            name.hasTime -> name.millis / 1000L
            else -> {
                val current = Calendar.getInstance(zone, Locale.ROOT).apply { timeInMillis = currentSeconds * 1000L }
                val day = Calendar.getInstance(zone, Locale.ROOT).apply { timeInMillis = name.millis }
                if (current.get(Calendar.YEAR) == day.get(Calendar.YEAR) &&
                    current.get(Calendar.DAY_OF_YEAR) == day.get(Calendar.DAY_OF_YEAR)) return null
                day.set(Calendar.HOUR_OF_DAY, current.get(Calendar.HOUR_OF_DAY))
                day.set(Calendar.MINUTE, current.get(Calendar.MINUTE))
                day.set(Calendar.SECOND, current.get(Calendar.SECOND))
                day.timeInMillis / 1000L
            }
        }
        // Nothing from the future, and no change smaller than a minute.
        if (wanted <= 0L || wanted > System.currentTimeMillis() / 1000L + 86_400L) return null
        return wanted.takeIf { kotlin.math.abs(it - currentSeconds) >= 60L }
    }
}

/** Dates fixed by the user, shown in place of the date Android recorded when the file arrived. */
internal object MediaDateOverrides {
    private const val PREFS = "media_date_overrides"
    @Volatile private var cache: Map<String, Long>? = null

    fun all(context: Context): Map<String, Long> = cache ?: synchronized(this) {
        cache ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .mapNotNull { (key, value) -> (value as? Long)?.let { key to it } }.toMap().also { cache = it }
    }

    fun dateOf(context: Context, uri: String, recorded: Long): Long {
        val overrides = all(context)
        if (overrides.isEmpty()) return recorded
        return overrides[MediaIdentityRules.canonicalKey(uri)] ?: recorded
    }

    fun set(context: Context, uri: String, seconds: Long) = synchronized(this) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(MediaIdentityRules.canonicalKey(uri), seconds).commit()
        cache = null
    }
}

/** "Corrigir data da foto": the date taken from the photo itself, or from its name. */
internal object MediaDateFixer {
    /** The new date in seconds, or null when the file has no date to read or is already right. */
    fun fix(context: Context, item: MediaItem): Long? {
        val exif = if (item.isImage()) runCatching {
            context.contentResolver.openInputStream(item.uri)?.use { stream ->
                val tags = ExifInterface(stream)
                MediaDateRules.fromExif(tags.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: tags.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
            }
        }.getOrNull() else null
        val current = MediaDateOverrides.dateOf(context, item.uri.toString(), item.dateAdded)
        val seconds = MediaDateRules.corrected(exif, MediaDateRules.fromName(item.name), current) ?: return null
        MediaDateOverrides.set(context, item.uri.toString(), seconds)
        // The file carries the date too, for other apps and backups.
        runCatching {
            context.contentResolver.update(item.uri, ContentValues().apply {
                put(MediaStore.MediaColumns.DATE_TAKEN, seconds * 1000L)
            }, null, null)
        }
        runCatching { MediaActions.fileFromMediaStore(context, item.uri)?.setLastModified(seconds * 1000L) }
        MediaContentRevision.changed(context, item.uri)
        return seconds
    }
}

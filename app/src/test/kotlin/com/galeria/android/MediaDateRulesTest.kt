package com.galeria.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MediaDateRulesTest {
    private val zone = TimeZone.getTimeZone("America/Sao_Paulo")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0): Long =
        Calendar.getInstance(zone).apply { clear(); set(year, month - 1, day, hour, minute, second) }.timeInMillis

    @Test fun readsTheDateWrittenInCommonCameraAndChatNames() {
        val whatsapp = MediaDateRules.fromName("IMG-20261129-WA0026.jpg", zone)!!
        assertEquals(at(2026, 11, 29), whatsapp.millis)
        assertFalse(whatsapp.hasTime)
        val pixel = MediaDateRules.fromName("PXL_20261129_103045123.jpg", zone)
        // Milliseconds glued after the seconds do not count as a time.
        assertEquals(at(2026, 11, 29), pixel!!.millis)
        val camera = MediaDateRules.fromName("20261129_103045.jpg", zone)!!
        assertEquals(at(2026, 11, 29, 10, 30, 45), camera.millis)
        assertTrue(camera.hasTime)
        assertEquals(at(2026, 11, 29, 10, 30, 45), MediaDateRules.fromName("Screenshot_2026-11-29-10-30-45.png", zone)!!.millis)
        assertEquals(at(2026, 1, 5), MediaDateRules.fromName("VID-20260105-WA0001.mp4", zone)!!.millis)
    }

    @Test fun namesWithoutARealDateAreLeftAlone() {
        assertNull(MediaDateRules.fromName("foto.jpg", zone))
        assertNull(MediaDateRules.fromName("IMG-20261399-WA0001.jpg", zone))
        assertNull(MediaDateRules.fromName("IMG-20260231-WA0001.jpg", zone))
        assertNull(MediaDateRules.fromName("123202611290.jpg", zone))
    }

    @Test fun exifDateWinsAndASameDayFileIsAlreadyRight() {
        val arrived = at(2026, 11, 30, 9, 15) / 1000L
        assertEquals(at(2026, 11, 28, 18, 0) / 1000L,
            MediaDateRules.corrected(MediaDateRules.fromExif("2026:11:28 18:00:00", zone), MediaDateRules.fromName("IMG-20261129-WA0026.jpg", zone), arrived, zone))
        // A name with only the day keeps the time of day the file had, so the day's order stays.
        assertEquals(at(2026, 11, 29, 9, 15) / 1000L,
            MediaDateRules.corrected(null, MediaDateRules.fromName("IMG-20261129-WA0026.jpg", zone), arrived, zone))
        assertNull(MediaDateRules.corrected(null, MediaDateRules.fromName("IMG-20261130-WA0001.jpg", zone), arrived, zone))
        assertNull(MediaDateRules.corrected(null, null, arrived, zone))
        assertNull(MediaDateRules.fromExif("0000:00:00 00:00:00", zone))
        assertNull(MediaDateRules.fromExif(null, zone))
    }

    @Test fun neverMovesAFileIntoTheFuture() {
        val future = Calendar.getInstance(zone).apply { add(Calendar.YEAR, 2) }
        val name = "IMG-%04d%02d%02d-WA0001.jpg".format(future.get(Calendar.YEAR), future.get(Calendar.MONTH) + 1, future.get(Calendar.DAY_OF_MONTH))
        assertNull(MediaDateRules.corrected(null, MediaDateRules.fromName(name, zone), at(2026, 11, 30) / 1000L, zone))
    }
}

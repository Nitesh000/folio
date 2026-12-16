package io.github.nitesh000.folio.ui.settings

import io.github.nitesh000.folio.codex.cloud.CloudChain
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class StatusLineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 16, 9, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun at(
        day: Int,
        hour: Int,
        minute: Int,
    ) = ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    private fun line(
        status: CloudChain.Status,
        inUse: Boolean = false,
    ) = statusLine(status, inUse, now, zone)

    @Test
    fun linesForEachState() {
        assertEquals("In use", line(CloudChain.Status(CloudChain.State.OK), inUse = true))
        assertEquals("OK", line(CloudChain.Status(CloudChain.State.OK)))
        assertEquals("Limit reached, retry after 14:30", line(CloudChain.Status(CloudChain.State.LIMITED, at(16, 14, 30))))
        assertEquals("Limit reached, retry after tomorrow 13:31", line(CloudChain.Status(CloudChain.State.LIMITED, at(17, 13, 31))))
        assertEquals("Out of credit", line(CloudChain.Status(CloudChain.State.NO_CREDIT)))
        assertEquals("Error: bad key", line(CloudChain.Status(CloudChain.State.ERROR, message = "bad key")))
    }
}

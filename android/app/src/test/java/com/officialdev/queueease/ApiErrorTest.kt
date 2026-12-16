package com.officialdev.queueease

import com.officialdev.queueease.data.Api
import org.junit.Assert.assertEquals
import org.junit.Test

/** Quick checks that server errors turn into plain words. */
class ApiErrorTest {
    @Test fun serverDetailIsShownAsIs() {
        assertEquals("That ticket is already finished, so it can't be followed.",
            Api.errorMessage("{\"detail\":\"That ticket is already finished, so it can't be followed.\"}", 409))
    }
    @Test fun webPageFromTunnelGetsFriendlyText() {
        assertEquals("Not found on the server. Is the server link right?", Api.errorMessage("<html>nope</html>", 404))
        assertEquals("Please log in again.", Api.errorMessage("", 401))
    }
}

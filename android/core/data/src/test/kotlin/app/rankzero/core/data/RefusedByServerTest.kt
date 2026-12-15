package app.rankzero.core.data

import app.rankzero.core.data.repository.refusedByServer
import java.io.IOException
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class RefusedByServerTest {
    private fun http(code: Int) = HttpException(Response.error<Any>(code, """{"error":{"message":"no"}}""".toResponseBody()))

    @Test
    fun `a refusal means the screen may be out of date`() {
        assertTrue(http(404).refusedByServer())
        assertTrue(http(403).refusedByServer())
        assertTrue(http(409).refusedByServer())
    }

    @Test
    fun `no connection, a server fault or a rate limit is not a refusal`() {
        assertFalse(IOException("offline").refusedByServer())
        assertFalse(http(500).refusedByServer())
        assertFalse(http(429).refusedByServer())
    }
}

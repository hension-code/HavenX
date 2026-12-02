package sh.haven.feature.rdp

import org.junit.Assert.assertTrue
import org.junit.Test
import sh.haven.rdp.RdpException

class RdpViewModelErrorTest {

    @Test
    fun `rdp connection failed formats ipv6 host clearly`() {
        val msg = RdpViewModel.describeError(RdpException.ConnectionFailed(), "2001:db8::1", 3389)
        assertTrue(msg.contains("[2001:db8::1]:3389"))
    }

    @Test
    fun `rdp exception subclasses never produce blank messages`() {
        val exceptions = listOf(
            RdpException.ConnectionFailed(),
            RdpException.AuthenticationFailed(),
            RdpException.TlsException(),
            RdpException.ProtocolException(),
            RdpException.Disconnected(),
            RdpException.IoException(),
        )
        for (ex in exceptions) {
            val msg = RdpViewModel.describeError(ex, "::1", 3389)
            assertTrue("Expected non-blank message for $ex", msg.isNotBlank())
        }
    }

    @Test
    fun `throwable errors without message fall back to class name`() {
        val msg = RdpViewModel.describeError(UnsatisfiedLinkError(), "::1", 3389)
        assertTrue(msg.contains("UnsatisfiedLinkError"))
    }
}

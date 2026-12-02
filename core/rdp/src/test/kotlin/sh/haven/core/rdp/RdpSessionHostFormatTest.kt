package sh.haven.core.rdp

import org.junit.Assert.assertEquals
import org.junit.Test

class RdpSessionHostFormatTest {

    @Test
    fun `bare ipv6 is wrapped in brackets`() {
        assertEquals("[2001:db8::1]", RdpSession.formatConnectHost("2001:db8::1"))
        assertEquals("[::1]", RdpSession.formatConnectHost(" ::1 "))
        assertEquals("[fe80::1%wlan0]", RdpSession.formatConnectHost("fe80::1%wlan0"))
    }

    @Test
    fun `already bracketed ipv6 is preserved`() {
        assertEquals("[2001:db8::1]", RdpSession.formatConnectHost("[2001:db8::1]"))
        assertEquals("[::1]", RdpSession.formatConnectHost(" [::1] "))
    }

    @Test
    fun `ipv4 and hostnames are trimmed without brackets`() {
        assertEquals("192.168.1.10", RdpSession.formatConnectHost(" 192.168.1.10 "))
        assertEquals("rdp.example.com", RdpSession.formatConnectHost("rdp.example.com"))
    }

    @Test
    fun `stripHostBrackets unwraps bracketed ipv6 only`() {
        assertEquals("2001:db8::1", RdpSession.stripHostBrackets("[2001:db8::1]"))
        assertEquals("2001:db8::1", RdpSession.stripHostBrackets(" 2001:db8::1 "))
        assertEquals("rdp.example.com", RdpSession.stripHostBrackets("rdp.example.com"))
    }
}

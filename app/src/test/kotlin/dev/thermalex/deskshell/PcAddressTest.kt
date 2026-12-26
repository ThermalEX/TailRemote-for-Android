package dev.thermalex.deskshell

import org.junit.Assert.*
import org.junit.Test

class PcAddressTest {
    private val pc = "https://my-pc.example.ts.net:7443"

    @Test fun acceptsUsualForms() {
        for (s in listOf("my-pc.example.ts.net", " https://My-PC.example.ts.net ", "$pc/display/1?token=x", "my-pc.example.ts.net:7443", "打开 $pc/ 连接我的电脑"))
            assertEquals(s, PcAddress.Ok(pc), PcAddress.read(s))
    }

    @Test fun rejectsUnsafeOrUnusable() {
        for (s in listOf("", "http://my-pc.example.ts.net:7443", "my-pc", "100.64.0.1", "https://a:b@my-pc.example.ts.net",
            "https://evil.com", "https://my-pc.example.ts.net.evil.com", "javascript://x.ts.net", "http://192.168.1.5:7444/T/ABCDEF"))
            assertTrue(s, PcAddress.read(s) is PcAddress.Bad)
    }

    @Test fun comparesOrigins() {
        assertTrue(PcAddress.sameOrigin("$pc/api/status", pc))
        for (s in listOf(null, "http://my-pc.example.ts.net:7443/", "https://my-pc.example.ts.net/", "https://x.example.ts.net:7443/",
            "https://my-pc.example.ts.net:7443@evil.com/", "about:blank"))
            assertFalse(s.toString(), PcAddress.sameOrigin(s, pc))
    }
}

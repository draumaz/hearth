package xyz.draumaz.hearth.ha

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TokenQrParserTest {

    @Test
    fun parsesRawHomeAssistantJwtToken() {
        val jwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiIxMjM0NTYifQ.signature123"
        val parsed = TokenQrParser.parse("  $jwt \n")
        assertEquals(jwt, parsed?.token)
        assertNull(parsed?.baseUrl)
    }

    @Test
    fun parsesJsonPayloadWithTokenAndUrl() {
        val raw = """{"url":"http://ha.tailnet.ts.net:8123","access_token":"abc.def.ghi"}"""
        val parsed = TokenQrParser.parse(raw)
        assertEquals("abc.def.ghi", parsed?.token)
        assertEquals("http://ha.tailnet.ts.net:8123", parsed?.baseUrl)
    }

    @Test
    fun parsesUriWithTokenQueryParam() {
        val raw = "https://home.example.com:8123/auth?token=my_secret_token"
        val parsed = TokenQrParser.parse(raw)
        assertEquals("my_secret_token", parsed?.token)
        assertEquals("https://home.example.com:8123", parsed?.baseUrl)
    }

    @Test
    fun rejectsBlankInput() {
        assertNull(TokenQrParser.parse("   "))
    }

    @Test fun rejectsUnrelatedCodesAndMissingCredentials() {
        for (value in listOf("https://ha.example", "WIFI:S:test;;", "not a token", "{}", "{broken", """{"token":null}""")) {
            assertNull(TokenQrParser.parse(value))
        }
    }

    @Test fun acceptsExplicitBearerToken() {
        assertEquals("abc", TokenQrParser.parse("Bearer abc")?.token)
    }
}

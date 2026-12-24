package com.josh.translator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthValidationTest {

    @Test
    fun `valid name email password pass`() {
        assertNull(AuthValidation.nameError("Joshua Cordova"))
        assertNull(AuthValidation.emailError("josh@example.com"))
        assertNull(AuthValidation.passwordError("tingdong2026"))
    }

    @Test
    fun `blank and malformed inputs fail with friendly text`() {
        assertNotNull(AuthValidation.nameError(" "))
        assertNotNull(AuthValidation.emailError(""))
        assertNotNull(AuthValidation.emailError("not-an-email"))
        assertNotNull(AuthValidation.emailError("a@b"))
        assertNotNull(AuthValidation.passwordError(""))
        assertNotNull(AuthValidation.passwordError("short1"))
        assertNotNull(AuthValidation.passwordError("onlyletters"))
        assertNotNull(AuthValidation.passwordError("12345678"))
    }

    @Test
    fun `firebase error codes map to friendly messages`() {
        assertTrue(
            AuthValidation.friendlyError("EMAIL_EXISTS")
                .contains("already has an account")
        )
        assertTrue(
            AuthValidation.friendlyError("INVALID_LOGIN_CREDENTIALS")
                .contains("doesn't match")
        )
        assertTrue(
            AuthValidation.friendlyError("WEAK_PASSWORD : Password should be at least 6 characters")
                .contains("too weak")
        )
        assertTrue(
            AuthValidation.friendlyError("TOO_MANY_ATTEMPTS_TRY_LATER")
                .contains("Too many tries")
        )
        assertNotNull(AuthValidation.friendlyError(null))
    }

    @Test
    fun `profile document contains customer fields and no password`() {
        val json = AuthValidation.profileDocumentJson(
            name = "Josh \"JD\" Cordova",
            email = "josh@example.com",
            createdAtIso = "2026-12-24T00:00:00.000Z",
            lastActiveAtIso = "2026-12-24T01:00:00.000Z",
            appVersion = "0.6-prototype"
        )
        assertTrue(json.contains("\"name\""))
        assertTrue(json.contains("Josh \\\"JD\\\" Cordova"))
        assertTrue(json.contains("\"email\""))
        assertTrue(json.contains("\"createdAt\""))
        assertTrue(json.contains("\"lastActiveAt\""))
        assertTrue(json.contains("\"appVersion\""))
        assertTrue(json.contains("\"platform\":{\"stringValue\":\"android\"}"))
        assertTrue(json.contains("\"provider\":{\"stringValue\":\"password\"}"))
        // No password field is stored (provider value may say "password")
        assertTrue(!json.contains("\"password\":"))
    }

    @Test
    fun `profile update omits createdAt so it is never overwritten`() {
        val json = AuthValidation.profileDocumentJson(
            name = "Josh",
            email = "josh@example.com",
            createdAtIso = null,
            lastActiveAtIso = "2026-12-24T01:00:00.000Z",
            appVersion = "0.6-prototype"
        )
        assertTrue(!json.contains("createdAt"))
        assertEquals(
            "a\\\"b\\\\c",
            AuthValidation.jsonEscape("a\"b\\c")
        )
    }

    @Test
    fun `google profile records provider google`() {
        val json = AuthValidation.profileDocumentJson(
            name = "Josh",
            email = "josh@example.com",
            createdAtIso = "2026-12-24T00:00:00.000Z",
            lastActiveAtIso = "2026-12-24T01:00:00.000Z",
            appVersion = "0.7-prototype",
            provider = "google"
        )
        assertTrue(json.contains("\"provider\":{\"stringValue\":\"google\"}"))
    }

    @Test
    fun `idp post body is form encoded for google`() {
        val body = AuthValidation.idpPostBody(
            "google.com", "id_token", "abc.def+ghi/jkl="
        )
        assertEquals(
            "id_token=abc.def%2Bghi%2Fjkl%3D&providerId=google.com",
            body
        )
    }

    @Test
    fun `provider labels and google error mapping`() {
        assertEquals("Google", AuthValidation.providerLabel("google"))
        assertEquals("Google", AuthValidation.providerLabel("google.com"))
        assertEquals(
            "Email and password",
            AuthValidation.providerLabel("password")
        )
        assertTrue(
            AuthValidation.friendlyError(
                "ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL"
            ).contains("different sign-in method")
        )
        assertTrue(
            AuthValidation.friendlyError("OPERATION_NOT_ALLOWED")
                .contains("isn't enabled yet")
        )
    }
}

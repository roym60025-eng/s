package com.example

import com.example.security.InputValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputValidatorTest {

    @Test
    fun `bangladesh trunk zero and international formats produce overlapping index and candidate keys`() {
        val indexFromLocalWithZero = InputValidator.phoneLookupIndexKeys("+880", "01712345678")
        val indexFromE164 = InputValidator.phoneLookupIndexKeys("+880", "+8801712345678")

        assertTrue(indexFromLocalWithZero.contains("8801712345678"))
        assertTrue(indexFromLocalWithZero.contains("1712345678"))
        assertEquals(indexFromE164.first(), indexFromLocalWithZero.first())
        assertEquals("+8801712345678", InputValidator.formatE164("+880", "01712345678"))

        val searchLocalZero = InputValidator.phoneLookupCandidateKeys("+91", "01712345678")
        val searchOmittedPlus = InputValidator.phoneLookupCandidateKeys("+91", "8801712345678")
        val search00Prefix = InputValidator.phoneLookupCandidateKeys("+91", "008801712345678")
        val searchBdLocal = InputValidator.phoneLookupCandidateKeys("+880", "01712345678")

        assertTrue(searchLocalZero.any { it in indexFromE164 })
        assertTrue(searchOmittedPlus.any { it in indexFromE164 })
        assertTrue(search00Prefix.any { it in indexFromE164 })
        assertTrue(searchBdLocal.any { it in indexFromE164 })
    }

    @Test
    fun `india numbers normalize across spaces hyphens leading zero and country prefix`() {
        val indexKeys = InputValidator.phoneLookupIndexKeys("+91", "9876543210")
        assertTrue(indexKeys.contains("919876543210"))
        assertTrue(indexKeys.contains("9876543210"))
        assertEquals("+919876543210", InputValidator.formatE164("+91", "09876543210"))

        val formattedSearch = InputValidator.phoneLookupCandidateKeys("+91", "+91 98765-43210")
        val bareWithZeroSearch = InputValidator.phoneLookupCandidateKeys("+1", "09876543210")

        assertTrue(formattedSearch.any { it in indexKeys })
        assertTrue(bareWithZeroSearch.any { it in indexKeys })
    }

    @Test
    fun `matchCountryForPhone detects longest dial code prefix`() {
        val bd = InputValidator.matchCountryForPhone("+8801712345678")
        assertNotNull(bd)
        assertEquals("+880", bd?.dialCode)

        val inCountry = InputValidator.matchCountryForPhone("00919876543210")
        assertNotNull(inCountry)
        assertEquals("+91", inCountry?.dialCode)
    }

    @Test
    fun `isAllowedMediaMime accepts image and audio mimes and rejects octet stream`() {
        assertTrue(InputValidator.isAllowedMediaMime("image/jpeg"))
        assertTrue(InputValidator.isAllowedMediaMime("image/png"))
        assertTrue(InputValidator.isAllowedMediaMime("image/webp"))
        assertTrue(InputValidator.isAllowedMediaMime("image/gif"))
        assertTrue(InputValidator.isAllowedMediaMime("audio/mp4"))
        assertFalse(InputValidator.isAllowedMediaMime("application/octet-stream"))
    }
}

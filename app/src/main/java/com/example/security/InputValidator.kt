package com.example.security

object InputValidator {
    const val MAX_DISPLAY_NAME = 60
    const val MAX_ABOUT = 160
    const val MAX_MESSAGE_TEXT = 4000
    const val MAX_GROUP_NAME = 80
    const val MAX_GROUP_DESC = 300
    const val MAX_STATUS_CAPTION = 500
    const val MAX_UPLOAD_BYTES = 25L * 1024L * 1024L // 25 MB
    const val MAX_AVATAR_BYTES = 10L * 1024L * 1024L // 10 MB

    private val allowedMimePrefixes = listOf("image/", "video/", "audio/")
    private val allowedDocMimes = setOf(
        "application/pdf",
        "text/plain",
        "application/msword",
        "application/zip"
    )

    fun isAllowedMediaMime(mimeType: String?): Boolean {
        if (mimeType.isNullOrBlank()) return false
        return allowedMimePrefixes.any { mimeType.startsWith(it) } ||
            mimeType.startsWith("application/vnd.") ||
            mimeType in allowedDocMimes
    }

    fun validateDisplayName(name: String): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Display name is required."
            trimmed.length > MAX_DISPLAY_NAME -> "Display name must be $MAX_DISPLAY_NAME characters or less."
            else -> null
        }
    }

    fun validateGroupName(name: String): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> "Group name is required."
            trimmed.length > MAX_GROUP_NAME -> "Group name must be $MAX_GROUP_NAME characters or less."
            else -> null
        }
    }

    fun validatePhoneNumber(dialCode: String, localNumber: String): String? {
        val digits = localNumber.filter { it.isDigit() }
        return when {
            digits.length < 6 -> "Enter a valid phone number."
            digits.length > 15 -> "Phone number is too long."
            !dialCode.startsWith("+") -> "Select a valid country code."
            else -> null
        }
    }

    fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)

    fun nonNullFields(vararg pairs: Pair<String, Any?>): Map<String, Any> = buildMap {
        for ((key, value) in pairs) {
            if (value != null) put(key, value)
        }
    }

    fun phoneLookupKey(dialCode: String, localOrFullNumber: String): String? {
        return phoneLookupIndexKeys(dialCode, localOrFullNumber).firstOrNull()
    }

    fun formatE164(dialCode: String, localOrFullNumber: String): String? {
        val canonical = phoneLookupKey(dialCode, localOrFullNumber) ?: return null
        return "+$canonical"
    }

    fun matchCountryForPhone(rawPhone: String): com.example.utils.CountryCode? {
        val trimmed = rawPhone.trim()
        val internationalDigits = when {
            trimmed.startsWith("+") -> trimmed.drop(1).filter { it.isDigit() }
            trimmed.startsWith("00") -> trimmed.drop(2).filter { it.isDigit() }
            else -> return null
        }
        if (internationalDigits.length < 4) return null
        return com.example.utils.CountryCodes.all
            .sortedByDescending { it.dialCode.length }
            .firstOrNull { country ->
                val code = country.dialCode.filter { it.isDigit() }
                code.isNotEmpty() && internationalDigits.startsWith(code)
            }
    }

    fun phoneLookupIndexKeys(dialCode: String, localOrFullNumber: String): List<String> {
        val trimmed = localOrFullNumber.trim()
        val isInternational = trimmed.startsWith("+") || trimmed.startsWith("00")
        val rawDigits = trimmed.filter { it.isDigit() }
        if (rawDigits.length < 6) return emptyList()

        val result = linkedSetOf<String>()

        if (isInternational) {
            val intlDigits = if (trimmed.startsWith("00") && !trimmed.startsWith("+")) {
                rawDigits.drop(2)
            } else {
                rawDigits
            }
            val matchedCountry = matchCountryForPhone("+$intlDigits")
            if (matchedCountry != null) {
                val codeDigits = matchedCountry.dialCode.filter { it.isDigit() }
                val afterCode = intlDigits.removePrefix(codeDigits)
                val significantLocal = afterCode.trimStart('0').ifEmpty { afterCode }
                val canonical = codeDigits + significantLocal
                if (canonical.length in 6..15) result.add(canonical)
                if (intlDigits.length in 6..15) result.add(intlDigits)
                if (significantLocal.length in 7..12) result.add(significantLocal)
            } else {
                if (intlDigits.length in 6..15) result.add(intlDigits)
            }
        } else {
            val codeDigits = dialCode.filter { it.isDigit() }
            val strippedZero = rawDigits.trimStart('0').ifEmpty { rawDigits }

            if (codeDigits.isNotEmpty()) {
                val afterCodeIfPrefixed = if (rawDigits.startsWith(codeDigits) && rawDigits.length >= codeDigits.length + 6) {
                    rawDigits.removePrefix(codeDigits).trimStart('0')
                } else {
                    null
                }
                if (afterCodeIfPrefixed != null) {
                    val canonical = codeDigits + afterCodeIfPrefixed
                    if (canonical.length in 6..15) result.add(canonical)
                    if (afterCodeIfPrefixed.length in 7..12) result.add(afterCodeIfPrefixed)
                } else {
                    val canonical = codeDigits + strippedZero
                    if (canonical.length in 6..15) result.add(canonical)
                    if (strippedZero.length in 7..12) result.add(strippedZero)
                }
            } else {
                if (strippedZero.length in 6..15) result.add(strippedZero)
            }
        }

        return result.filter { it.length in 6..15 && it.all { ch -> ch.isDigit() } }
    }

    fun phoneLookupCandidateKeys(dialCode: String, localOrFullNumber: String): List<String> {
        val trimmed = localOrFullNumber.trim()
        val rawDigits = trimmed.filter { it.isDigit() }
        if (rawDigits.length < 6) return emptyList()

        val candidates = linkedSetOf<String>()
        candidates.addAll(phoneLookupIndexKeys(dialCode, localOrFullNumber))

        val strippedZero = rawDigits.trimStart('0').ifEmpty { rawDigits }
        val codeDigits = dialCode.filter { it.isDigit() }

        if (codeDigits.isNotEmpty()) {
            val withStripped = codeDigits + strippedZero
            if (withStripped.length in 6..15) candidates.add(withStripped)
            val withRaw = codeDigits + rawDigits
            if (withRaw.length in 6..15) candidates.add(withRaw)

            if (rawDigits.startsWith(codeDigits) && rawDigits.length > codeDigits.length + 5) {
                val localPart = rawDigits.removePrefix(codeDigits).trimStart('0')
                if ((codeDigits + localPart).length in 6..15) candidates.add(codeDigits + localPart)
                if (localPart.length in 6..15) candidates.add(localPart)
            }
        }

        if (trimmed.startsWith("00") && rawDigits.length > 8) {
            candidates.addAll(phoneLookupIndexKeys("", "+${rawDigits.drop(2)}"))
        }

        // Also infer country match even if user omitted leading '+' (e.g., pasted "8801712345678")
        if (!trimmed.startsWith("+") && rawDigits.length >= 11) {
            val inferred = matchCountryForPhone("+$rawDigits")
            if (inferred != null) {
                val inferredCode = inferred.dialCode.filter { it.isDigit() }
                val localAfterInferred = rawDigits.removePrefix(inferredCode).trimStart('0')
                if ((inferredCode + localAfterInferred).length in 6..15) {
                    candidates.add(inferredCode + localAfterInferred)
                }
                if (localAfterInferred.length in 7..12) {
                    candidates.add(localAfterInferred)
                }
            }
        }

        if (strippedZero.length in 6..15) candidates.add(strippedZero)
        if (rawDigits.length in 6..15) candidates.add(rawDigits)
        if (strippedZero.length > 10) candidates.add(strippedZero.takeLast(10))

        return candidates.filter { it.length in 6..15 && it.all { ch -> ch.isDigit() } }
    }

    fun buildContactQrPayload(uid: String): String = "manojsonali://contact?uid=$uid"

    sealed interface ScannedContactTarget {
        data class ByUid(val uid: String) : ScannedContactTarget
        data class ByPhone(val rawPhone: String) : ScannedContactTarget
    }

    fun parseContactQrPayload(raw: String): ScannedContactTarget? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("manojsonali://", ignoreCase = true)) {
            val uidParam = android.net.Uri.parse(trimmed).getQueryParameter("uid")?.trim()
            if (!uidParam.isNullOrBlank() && uidParam.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                return ScannedContactTarget.ByUid(uidParam)
            }
        }
        if (trimmed.startsWith("tel:", ignoreCase = true)) {
            val phone = trimmed.removePrefix("tel:").removePrefix("TEL:").trim()
            if (phone.filter { it.isDigit() }.length in 6..15) {
                return ScannedContactTarget.ByPhone(phone)
            }
        }
        if (trimmed.matches(Regex("^\\+?[0-9\\s\\-()]{6,20}$"))) {
            val digits = trimmed.filter { it.isDigit() }
            if (digits.length in 6..15) {
                return ScannedContactTarget.ByPhone(trimmed)
            }
        }
        if (trimmed.matches(Regex("^[a-zA-Z0-9_\\-]{12,128}$"))) {
            return ScannedContactTarget.ByUid(trimmed)
        }
        return null
    }
}

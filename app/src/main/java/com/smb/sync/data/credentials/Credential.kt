package com.smb.sync.data.credentials

/**
 * Represents a set of credentials for SMB authentication.
 * This data class is serialized to JSON and stored in EncryptedSharedPreferences.
 */
data class Credential(
    /**
     * Unique identifier for this credential set.
     */
    val id: String,

    /**
     * User-friendly label for display in the UI.
     */
    val label: String,

    /**
     * SMB username.
     */
    val username: String,

    /**
     * SMB password (stored encrypted).
     */
    val password: String,

    /**
     * SMB domain (optional, can be empty for most home NAS setups).
     */
    val domain: String = ""
) {
    /**
     * Returns a display string without exposing the password.
     */
    fun toDisplayString(): String {
        val domainPart = if (domain.isNotEmpty()) "$domain\\" else ""
        return "$label ($domainPart$username)"
    }
}

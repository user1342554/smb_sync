package com.smb.sync.data.remote

/**
 * Defines the SMB protocol preference for connecting to remote shares.
 */
enum class ProtocolPreference {
    /**
     * Automatically detect the best protocol.
     * Tries SMB2/3 first, falls back to SMB1 if necessary.
     */
    AUTO,

    /**
     * Force SMB1 protocol (for legacy devices like some FRITZ!NAS setups).
     */
    SMB1,

    /**
     * Force SMB2/3 protocol (for modern Samba servers).
     */
    SMB2_3
}

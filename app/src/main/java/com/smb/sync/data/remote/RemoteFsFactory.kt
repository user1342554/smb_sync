package com.smb.sync.data.remote

import com.smb.sync.data.credentials.Credential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Factory for creating RemoteFs instances based on protocol preference.
 * 
 * Handles automatic protocol detection and fallback for AUTO mode.
 */
@Singleton
class RemoteFsFactory @Inject constructor() {

    /**
     * Cache of successful protocols per host to avoid repeated detection.
     * Key: host:share, Value: protocol that worked
     */
    private val protocolCache = mutableMapOf<String, ProtocolPreference>()

    /**
     * Create a RemoteFs instance for the given parameters.
     * 
     * @param host SMB server hostname or IP
     * @param share Share name
     * @param basePath Base path within the share
     * @param credential Authentication credentials
     * @param preference Protocol preference (AUTO, SMB1, SMB2_3)
     * @return Connected RemoteFs instance
     * @throws RemoteFsException if connection fails
     */
    suspend fun create(
        host: String,
        share: String,
        basePath: String,
        credential: Credential,
        preference: ProtocolPreference
    ): RemoteFs = withContext(Dispatchers.IO) {
        when (preference) {
            ProtocolPreference.SMB1 -> createSMB1(host, share, basePath, credential)
            ProtocolPreference.SMB2_3 -> createSMB2(host, share, basePath, credential)
            ProtocolPreference.AUTO -> createAuto(host, share, basePath, credential)
        }
    }

    /**
     * Clear the protocol cache for a specific host/share.
     */
    fun clearCache(host: String, share: String) {
        protocolCache.remove("$host:$share")
    }

    /**
     * Clear the entire protocol cache.
     */
    fun clearAllCache() {
        protocolCache.clear()
    }

    private suspend fun createSMB1(
        host: String,
        share: String,
        basePath: String,
        credential: Credential
    ): RemoteFs {
        val fs = RemoteFsSmbLegacy(host, share, basePath, credential, forceSMB1 = true)
        fs.connect()
        return fs
    }

    private suspend fun createSMB2(
        host: String,
        share: String,
        basePath: String,
        credential: Credential
    ): RemoteFs {
        val fs = RemoteFsSmbModern(host, share, basePath, credential)
        fs.connect()
        return fs
    }

    private suspend fun createAuto(
        host: String,
        share: String,
        basePath: String,
        credential: Credential
    ): RemoteFs {
        val cacheKey = "$host:$share"
        
        // Check cache first
        protocolCache[cacheKey]?.let { cachedProtocol ->
            return when (cachedProtocol) {
                ProtocolPreference.SMB2_3 -> createSMB2(host, share, basePath, credential)
                ProtocolPreference.SMB1 -> createSMB1(host, share, basePath, credential)
                else -> throw IllegalStateException("Invalid cached protocol")
            }
        }

        // Try SMB2/3 first (modern, better performance)
        try {
            val fs = createSMB2(host, share, basePath, credential)
            protocolCache[cacheKey] = ProtocolPreference.SMB2_3
            return fs
        } catch (e: RemoteFsException) {
            // If it's an auth error, don't try fallback
            if (e.isAuthError) {
                throw e
            }
            // Otherwise, try SMB1 fallback
        }

        // Fallback to SMB1/2 via jcifs-ng (better compatibility)
        try {
            val fs = RemoteFsSmbLegacy(host, share, basePath, credential, forceSMB1 = false)
            fs.connect()
            protocolCache[cacheKey] = ProtocolPreference.SMB1
            return fs
        } catch (e: RemoteFsException) {
            throw RemoteFsException(
                "Failed to connect using both SMB2/3 and SMB1: ${e.message}",
                e,
                isConnectionError = e.isConnectionError,
                isAuthError = e.isAuthError
            )
        }
    }
}

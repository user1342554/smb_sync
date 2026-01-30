package com.smb.sync.data.credentials

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Secure storage for SMB credentials using EncryptedSharedPreferences.
 * 
 * Credentials are stored as encrypted JSON, never in plain text or Room.
 */
@Singleton
class CredentialStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val gson = Gson()
    private val prefs: SharedPreferences by lazy { createEncryptedPrefs() }
    
    private val _credentialsFlow = MutableStateFlow<List<Credential>>(emptyList())
    val credentialsFlow: StateFlow<List<Credential>> = _credentialsFlow.asStateFlow()

    init {
        // Load initial credentials
        _credentialsFlow.value = loadAllCredentials()
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        return EncryptedSharedPreferences.create(
            context,
            PREFS_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /**
     * Get all stored credentials.
     */
    fun getAllCredentials(): List<Credential> {
        return _credentialsFlow.value
    }

    /**
     * Get a credential by ID.
     */
    fun getCredential(id: String): Credential? {
        return _credentialsFlow.value.find { it.id == id }
    }

    /**
     * Save a new credential or update an existing one.
     * Returns the credential ID.
     */
    fun saveCredential(credential: Credential): String {
        val id = credential.id.ifEmpty { UUID.randomUUID().toString() }
        val credentialWithId = credential.copy(id = id)
        
        android.util.Log.d("CredentialStore", "Saving credential: id=$id, label=${credentialWithId.label}, username=${credentialWithId.username}")
        
        val credentials = loadAllCredentials().toMutableList()
        val existingIndex = credentials.indexOfFirst { it.id == id }
        
        if (existingIndex >= 0) {
            credentials[existingIndex] = credentialWithId
            android.util.Log.d("CredentialStore", "Updated existing credential at index $existingIndex")
        } else {
            credentials.add(credentialWithId)
            android.util.Log.d("CredentialStore", "Added new credential, total count: ${credentials.size}")
        }
        
        saveAllCredentials(credentials)
        _credentialsFlow.value = credentials
        
        return id
    }

    /**
     * Delete a credential by ID.
     * Returns true if the credential was found and deleted.
     */
    fun deleteCredential(id: String): Boolean {
        val credentials = loadAllCredentials().toMutableList()
        val removed = credentials.removeAll { it.id == id }
        
        if (removed) {
            saveAllCredentials(credentials)
            _credentialsFlow.value = credentials
        }
        
        return removed
    }

    /**
     * Check if a credential with the given ID exists.
     */
    fun hasCredential(id: String): Boolean {
        return _credentialsFlow.value.any { it.id == id }
    }

    private fun loadAllCredentials(): List<Credential> {
        val json = prefs.getString(KEY_CREDENTIALS, null) ?: run {
            android.util.Log.d("CredentialStore", "No credentials stored")
            return emptyList()
        }
        
        return try {
            val type = object : TypeToken<List<Credential>>() {}.type
            val loaded: List<Credential> = gson.fromJson(json, type) ?: emptyList()
            android.util.Log.d("CredentialStore", "Loaded ${loaded.size} credentials")
            loaded.forEach { cred ->
                android.util.Log.d("CredentialStore", "  - id=${cred.id}, label=${cred.label}, username=${cred.username}")
            }
            loaded
        } catch (e: Exception) {
            android.util.Log.e("CredentialStore", "Failed to load credentials", e)
            emptyList()
        }
    }

    private fun saveAllCredentials(credentials: List<Credential>) {
        val json = gson.toJson(credentials)
        prefs.edit().putString(KEY_CREDENTIALS, json).apply()
    }

    companion object {
        private const val PREFS_FILE_NAME = "smb_sync_credentials"
        private const val KEY_CREDENTIALS = "credentials"
    }
}

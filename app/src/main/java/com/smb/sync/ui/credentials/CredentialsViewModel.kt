package com.smb.sync.ui.credentials

import androidx.lifecycle.ViewModel
import com.smb.sync.data.credentials.Credential
import com.smb.sync.data.credentials.CredentialStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class CredentialsViewModel @Inject constructor(
    private val credentialStore: CredentialStore
) : ViewModel() {

    val credentials: StateFlow<List<Credential>> = credentialStore.credentialsFlow

    fun saveCredential(credential: Credential): String {
        return credentialStore.saveCredential(credential)
    }

    fun deleteCredential(id: String) {
        credentialStore.deleteCredential(id)
    }
}

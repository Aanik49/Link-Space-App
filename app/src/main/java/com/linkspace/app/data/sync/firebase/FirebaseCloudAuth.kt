package com.linkspace.app.data.sync.firebase

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.linkspace.app.data.sync.CloudAuth
import com.linkspace.app.data.sync.DeleteAccountResult
import com.linkspace.app.data.sync.SignInResult
import com.linkspace.app.domain.sync.AccountState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await

/** Google sign-in through Credential Manager, exchanged for a Firebase session. Used only when Firebase is configured. */
class FirebaseCloudAuth(private val context: Context) : CloudAuth {
    private val auth get() = FirebaseAuth.getInstance()
    private val _state = MutableStateFlow(stateOf(FirebaseAuth.getInstance().currentUser))
    override val state: StateFlow<AccountState> = _state

    init {
        FirebaseAuth.getInstance().addAuthStateListener { _state.value = stateOf(it.currentUser) }
    }

    private fun stateOf(user: FirebaseUser?): AccountState =
        if (user == null) AccountState.Guest else AccountState.SignedIn(user.uid, user.displayName, user.email, user.photoUrl?.toString())

    override suspend fun signIn(activity: Activity): SignInResult {
        // default_web_client_id is generated from google-services.json; without it Google sign-in cannot work.
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (id == 0) return SignInResult.Failed("Google sign-in is not configured: add the Web client ID in Firebase (see FIREBASE_SETUP.md)")
        return try {
            val option = GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false).setServerClientId(context.getString(id)).build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return SignInResult.Failed("Unexpected sign-in response")
            }
            val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
            auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
            SignInResult.Success
        } catch (_: GetCredentialCancellationException) {
            SignInResult.Cancelled
        } catch (_: NoCredentialException) {
            SignInResult.Failed("No Google account found on this device")
        } catch (e: GetCredentialException) {
            SignInResult.Failed(e.message ?: "Sign-in failed")
        } catch (e: Exception) {
            SignInResult.Failed(e.message ?: "Sign-in failed")
        }
    }

    override suspend fun signOut() {
        auth.signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(androidx.credentials.ClearCredentialStateRequest()) }
    }

    override suspend fun deleteAccount(): DeleteAccountResult {
        val user = auth.currentUser ?: return DeleteAccountResult.Failed("Not signed in")
        return try {
            user.delete().await()
            DeleteAccountResult.Done
        } catch (_: FirebaseAuthRecentLoginRequiredException) {
            DeleteAccountResult.NeedsRecentLogin
        } catch (e: Exception) {
            DeleteAccountResult.Failed(e.message ?: "Could not delete the account")
        }
    }
}

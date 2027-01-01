package com.sam.assistant

import android.app.Activity
import android.os.CancellationSignal
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider

/** Google sign-in through Firebase. Nothing in Bixby depends on it yet. */
object GoogleLogin {
    /** What to show on the Account card. */
    fun status(): String {
        val user = FirebaseAuth.getInstance().currentUser ?: return "Aap abhi sign in nahi hain."
        return "Signed in: ${user.displayName.orEmpty()}\n${user.email.orEmpty()}".trim()
    }

    fun signIn(activity: Activity, done: (String) -> Unit) {
        val request = GetCredentialRequest.Builder().addCredentialOption(
            GetSignInWithGoogleOption.Builder(activity.getString(R.string.default_web_client_id)).build()).build()
        CredentialManager.create(activity).getCredentialAsync(activity, request, CancellationSignal(), activity.mainExecutor,
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    val credential = result.credential
                    if (credential !is CustomCredential ||
                        credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                        done("Sign in nahi ho paya."); return
                    }
                    runCatching {
                        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                        FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                            .addOnCompleteListener { task ->
                                done(if (task.isSuccessful) status()
                                    else "Sign in nahi ho paya. " + task.exception?.message.orEmpty())
                            }
                    }.onFailure { done("Sign in nahi ho paya. " + it.message.orEmpty()) }
                }

                override fun onError(e: GetCredentialException) {
                    done(if (e is GetCredentialCancellationException) status() else "Sign in nahi ho paya. " + e.message.orEmpty())
                }
            })
    }

    fun signOut(activity: Activity, done: (String) -> Unit) {
        FirebaseAuth.getInstance().signOut()
        // Also forget the chosen account, so the next sign in asks again.
        CredentialManager.create(activity).clearCredentialStateAsync(ClearCredentialStateRequest(), CancellationSignal(),
            activity.mainExecutor, object : CredentialManagerCallback<Void?, ClearCredentialException> {
                override fun onResult(result: Void?) = done(status())
                override fun onError(e: ClearCredentialException) = done(status())
            })
    }
}

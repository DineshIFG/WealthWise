package app.wealthwise.gmail

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

/**
 * Gets a short-lived Gmail read-only access token using Google Identity Services.
 *
 * Needs an OAuth client of type "Android" in Google Cloud for package app.wealthwise and the
 * signing key's SHA-1, with the Gmail API enabled (see README). No client secret is stored in the app.
 */
object GmailAuth {
    const val GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"

    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(GMAIL_READONLY)))
        .build()

    sealed interface Outcome {
        data class Token(val accessToken: String) : Outcome
        /** The user must pick an account / grant consent: launch this with StartIntentSenderForResult. */
        data class NeedsConsent(val pendingIntent: android.app.PendingIntent) : Outcome
    }

    suspend fun authorize(activity: Activity): Outcome {
        val result = Identity.getAuthorizationClient(activity).authorize(request).await()
        return toOutcome(result)
    }

    /** For auto / background sync: never shows UI. Returns NeedsConsent if the user must sign in again. */
    suspend fun authorizeSilently(context: Context): Outcome {
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        return toOutcome(result)
    }

    fun fromConsentResult(context: Context, data: Intent?): Outcome {
        val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        return toOutcome(result)
    }

    private fun toOutcome(result: AuthorizationResult): Outcome {
        if (result.hasResolution()) return Outcome.NeedsConsent(result.pendingIntent!!)
        val token = result.accessToken ?: error("Google did not return an access token")
        return Outcome.Token(token)
    }
}

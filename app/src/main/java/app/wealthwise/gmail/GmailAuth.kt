package app.wealthwise.gmail

import android.accounts.Account
import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.tasks.await

/**
 * Gets a short-lived Gmail read-only access token using Google Identity Services, for one
 * Google account at a time, so several inboxes can be connected.
 *
 * Needs an OAuth client of type "Android" in Google Cloud for package app.wealthwise and the
 * signing key's SHA-1, with the Gmail API enabled (see README). No client secret is stored in the app.
 */
object GmailAuth {
    const val GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"
    private const val GOOGLE_ACCOUNT_TYPE = "com.google"

    /** [email] null = Google's default account for this app (only used to move the old single-account setup). */
    private fun request(email: String?): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(GMAIL_READONLY)))
            .apply { if (email != null) setAccount(Account(email, GOOGLE_ACCOUNT_TYPE)) }
            .build()

    sealed interface Outcome {
        data class Token(val accessToken: String) : Outcome
        /** The user must pick an account / grant consent: launch this with StartIntentSenderForResult. */
        data class NeedsConsent(val pendingIntent: android.app.PendingIntent) : Outcome
    }

    /**
     * The system "Choose an account" screen, listing the Google accounts on the phone and
     * "Add account". Needs no permission. The chosen address is in [AccountManager.KEY_ACCOUNT_NAME].
     */
    fun accountPickerIntent(): Intent =
        AccountManager.newChooseAccountIntent(null, null, arrayOf(GOOGLE_ACCOUNT_TYPE), null, null, null, null)

    fun pickedEmail(data: Intent?): String? = data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.lowercase()

    suspend fun authorize(activity: Activity, email: String): Outcome =
        toOutcome(Identity.getAuthorizationClient(activity).authorize(request(email)).await())

    /** For auto / background sync: never shows UI. Returns NeedsConsent if the user must sign in again. */
    suspend fun authorizeSilently(context: Context, email: String?): Outcome =
        toOutcome(Identity.getAuthorizationClient(context).authorize(request(email)).await())

    fun fromConsentResult(context: Context, data: Intent?): Outcome =
        toOutcome(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))

    private fun toOutcome(result: AuthorizationResult): Outcome {
        if (result.hasResolution()) return Outcome.NeedsConsent(result.pendingIntent!!)
        val token = result.accessToken ?: error("Google did not return an access token")
        return Outcome.Token(token)
    }
}

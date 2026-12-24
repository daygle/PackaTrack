package com.packatrack.sync

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.gmail.Gmail
import com.google.api.services.gmail.GmailScopes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Collections

/**
 * Single home for Google account/credential handling used by Gmail Smart Import.
 * The Settings UI (account picking) and the background import worker
 * (authenticated Gmail service) both go through here, so the Google API client
 * dependency stays confined to :data.
 */
object GmailAuth {

    /**
     * Intent that shows Google's account picker. On RESULT_OK the selected
     * account name is available under [android.accounts.AccountManager.KEY_ACCOUNT_NAME].
     */
    fun newChooseAccountIntent(context: Context): Intent =
        readonlyCredential(context).newChooseAccountIntent()

    /** An authenticated Gmail service for a previously picked account. */
    fun gmailService(context: Context, accountName: String): Gmail =
        Gmail.Builder(
            NetHttpTransport(),
            GsonFactory.getDefaultInstance(),
            readonlyCredential(context).setSelectedAccountName(accountName),
        ).setApplicationName("PackaTrack").build()

    /**
     * Whether PackaTrack can read this account's mail right now. Google can ask for consent at any
     * time (the first use, or after access was revoked), and only a screen can show that request.
     */
    suspend fun checkAccess(context: Context, accountName: String): GmailAccess = withContext(Dispatchers.IO) {
        val credential = readonlyCredential(context).setSelectedAccountName(accountName)
        // The credential drops a name that no longer belongs to an account on this device.
        if (credential.selectedAccountName == null) return@withContext GmailAccess.AccountMissing
        try {
            credential.token
            GmailAccess.Granted
        } catch (e: UserRecoverableAuthException) {
            GmailAccess.NeedsConsent(e.intent)
        } catch (e: IOException) {
            Log.w(TAG, "Could not reach Google to check mail access", e)
            GmailAccess.Unavailable
        } catch (e: GoogleAuthException) {
            Log.w(TAG, "Google refused the mail access check", e)
            GmailAccess.Unavailable
        }
    }

    private const val TAG = "GmailAuth"

    private fun readonlyCredential(context: Context): GoogleAccountCredential =
        GoogleAccountCredential.usingOAuth2(context, Collections.singleton(GmailScopes.GMAIL_READONLY))
}

/** Outcome of [GmailAuth.checkAccess]. */
sealed interface GmailAccess {
    data object Granted : GmailAccess

    /** Google wants the user's approval; [intent] shows its request, when it supplied one. */
    data class NeedsConsent(val intent: Intent?) : GmailAccess

    /** The account was removed from the device, or is no longer visible to the app. */
    data object AccountMissing : GmailAccess

    /** No answer (offline, or Google's services failed); worth trying again later. */
    data object Unavailable : GmailAccess
}

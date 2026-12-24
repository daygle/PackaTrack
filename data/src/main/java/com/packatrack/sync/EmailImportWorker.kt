package com.packatrack.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.packatrack.data.di.DataEntryPoint
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.services.gmail.Gmail
import com.packatrack.data.PrefsStore
import com.packatrack.notify.Notifier
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class EmailImportWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, DataEntryPoint::class.java)
        val repo = entryPoint.repository()
        val prefs = entryPoint.prefs()
        // Read once: the account can be changed from Settings while this worker runs.
        val account = prefs.smartImportAccount
        if (!prefs.smartImportEnabled || account.isNullOrBlank()) {
            return Result.success()
        }

        when (GmailAuth.checkAccess(applicationContext, account)) {
            GmailAccess.Granted -> Unit
            is GmailAccess.NeedsConsent, GmailAccess.AccountMissing -> return pauseForAccess(prefs)
            GmailAccess.Unavailable -> return Result.retry()
        }

        val startedAt = System.currentTimeMillis()
        return try {
            val service = GmailAuth.gmailService(applicationContext, account)

            // Only scan mail that arrived since the last successful run (capped to the last
            // 7 days), so a parcel the user deleted is not re-imported from the same email.
            val since = maxOf(prefs.smartImportLastRunAt, startedAt - LOOKBACK_MS) / 1000
            val query = "after:$since (shipped OR tracking OR consignment)"
            // The Gmail client blocks its thread for the whole mailbox scan.
            val candidates = withContext(Dispatchers.IO) {
                val found = linkedSetOf<String>()
                for (id in messageIds(service, query)) {
                    ensureActive()
                    // The snippet and headers are all we read, so skip downloading the full body.
                    val message = service.users().messages().get("me", id).setFormat("metadata").execute()
                    val headers = message.payload?.headers.orEmpty()
                        .filter { it.name.equals("From", ignoreCase = true) || it.name.equals("Subject", ignoreCase = true) }
                        .mapNotNull { it.value }
                    found += trackingNumbersInEmail(message.snippet.orEmpty(), headers)
                }
                found
            }
            for (candidate in candidates) {
                // Same automatic multi-carrier setup as a manual add; existing numbers are a no-op.
                // One bad number must not abort the rest of the scan, but cancellation must escape.
                try {
                    repo.addShipment(candidate, null, null, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not import a detected tracking number", e)
                }
            }

            prefs.smartImportLastRunAt = startedAt
            prefs.smartImportNeedsAccess = false
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: UserRecoverableAuthIOException) {
            // A token that looked valid above can still turn out to be revoked on first use.
            Log.w(TAG, "Gmail access was withdrawn", e)
            pauseForAccess(prefs)
        } catch (e: Exception) {
            Log.e(TAG, "Email import failed", e)
            Result.retry()
        }
    }

    /**
     * Only the user can restore access, so retrying is pointless: flag it for the Smart Import
     * settings page and say so once. The scanned-up-to time stays put, so no mail is missed.
     */
    private fun pauseForAccess(prefs: PrefsStore): Result {
        if (!prefs.smartImportNeedsAccess) {
            prefs.smartImportNeedsAccess = true
            Notifier.postSmartImportPaused(applicationContext)
        }
        return Result.success()
    }

    /**
     * Ids of every message matching [query]. Gmail answers in pages, newest first, and the next run
     * only looks at newer mail, so stopping after the first page would lose the rest for good.
     */
    private fun messageIds(service: Gmail, query: String): List<String> {
        val ids = mutableListOf<String>()
        var pageToken: String? = null
        repeat(MAX_PAGES) {
            val page = service.users().messages().list("me").setQ(query).setPageToken(pageToken).execute()
            page.messages.orEmpty().mapTo(ids) { it.id }
            pageToken = page.nextPageToken ?: return ids
        }
        Log.w(TAG, "More than $MAX_PAGES pages of matching mail; the oldest were skipped")
        return ids
    }

    companion object {
        private const val TAG = "EmailImportWorker"
        private const val LOOKBACK_MS = 7L * 24 * 60 * 60 * 1000

        /** Upper bound on one run (100 messages a page), so it stays within WorkManager's time limit. */
        private const val MAX_PAGES = 5

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<EmailImportWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "packatrack-email-import",
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}

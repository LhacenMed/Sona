package com.lhacenmed.sona.feature.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.IntentCompat

/**
 * Opens Android's request to install an update waiting on the user - what the update notification's tap does. Some
 * phones open nothing for that request sent straight from a notification, yet open it for Sona on screen, so the tap
 * comes here first: invisible, it asks, and is gone. A request no longer there opens Sona instead.
 */
class UpdateConfirmActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val confirm = IntentCompat.getParcelableExtra(intent, EXTRA_CONFIRM, Intent::class.java)
        val isOpened = confirm != null && runCatching { startActivity(confirm) }.isSuccess
        if (!isOpened) packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity)
        finish()
    }

    internal companion object {
        private const val EXTRA_CONFIRM = "com.lhacenmed.sona.extra.CONFIRM"

        fun intent(context: Context, confirm: Intent): Intent =
            Intent(context, UpdateConfirmActivity::class.java).putExtra(EXTRA_CONFIRM, confirm)
    }
}

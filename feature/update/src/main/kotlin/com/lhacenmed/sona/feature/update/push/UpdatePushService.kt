package com.lhacenmed.sona.feature.update.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.lhacenmed.sona.feature.update.UpdateWork

/** Hears a new version published - see [UpdatePush] - and checks for it now, as the scheduled check would. */
class UpdatePushService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) = UpdateWork.checkNow(applicationContext)

    // Topics need no token of the app's own: nothing is sent anywhere.
    override fun onNewToken(token: String) = Unit
}

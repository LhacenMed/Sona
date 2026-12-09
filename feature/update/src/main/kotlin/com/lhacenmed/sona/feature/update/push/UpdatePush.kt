package com.lhacenmed.sona.feature.update.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.lhacenmed.sona.core.datastore.UpdateChannel
import com.lhacenmed.sona.feature.update.BuildConfig

/**
 * New versions told of the moment they are published: the release pipeline pushes to each channel's topic - see
 * `scripts/push-update.sh` - and [UpdatePushService] then checks at once, as the scheduled check does. A push carries
 * nothing to trust: what is offered is still what GitHub answers. Without Google Play services, or in a build without
 * Firebase's config, nothing is pushed and the scheduled check alone finds updates.
 */
internal object UpdatePush {

    /** Each channel's topic, named as `scripts/push-update.sh` sends to it. */
    internal fun topicOf(channel: UpdateChannel): String = "updates-" + channel.name.lowercase()

    /** The topics a device on [channel] hears, while [isWanted]: an artifact's follower hears releases too. */
    internal fun topicsFor(channel: UpdateChannel, isWanted: Boolean): Set<String> = when {
        !isWanted -> emptySet()
        channel == UpdateChannel.ARTIFACT -> setOf(topicOf(UpdateChannel.STABLE), topicOf(UpdateChannel.ARTIFACT))
        else -> setOf(topicOf(UpdateChannel.STABLE))
    }

    /** Hears the topics of [channel] while [isWanted] - updates installed by themselves, or announced - and no other. */
    fun follow(context: Context, channel: UpdateChannel, isWanted: Boolean) {
        val messaging = messaging(context) ?: return
        val heard = topicsFor(channel, isWanted)
        for (topic in UpdateChannel.entries.map(::topicOf)) {
            if (topic in heard) messaging.subscribeToTopic(topic) else messaging.unsubscribeFromTopic(topic)
        }
    }

    private fun messaging(context: Context): FirebaseMessaging? {
        if (BuildConfig.FIREBASE_APP_ID.isEmpty()) return null
        if (FirebaseApp.getApps(context).isEmpty()) {
            val options = FirebaseOptions.Builder()
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                .build()
            FirebaseApp.initializeApp(context, options)
        }
        return FirebaseMessaging.getInstance()
    }
}

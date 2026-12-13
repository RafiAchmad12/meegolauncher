package com.meego.launcher.engine

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Shared Android 14–16 Background Activity Launch (BAL) safe PendingIntent & Intent dispatcher.
 */
object IntentLauncher {
    fun sendNotificationIntent(
        context: Context,
        intent: PendingIntent?,
        fillInIntent: Intent? = null,
    ): Boolean {
        if (intent == null) return false
        return runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA -> {
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS,
                        )
                        .toBundle()
                    intent.send(context, 0, fillInIntent, null, null, null, opts)
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    @Suppress("DEPRECATION")
                    val opts = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                        )
                        .toBundle()
                    intent.send(context, 0, fillInIntent, null, null, null, opts)
                }

                else -> intent.send(context, 0, fillInIntent)
            }
            true
        }.getOrDefault(false)
    }

    fun startActivitySafely(context: Context, intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}

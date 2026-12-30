package com.seenly.app.live

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowApplication

/** On a phone, WorkManager has started before the app does. The simulator leaves that out. */
@Implements(Application::class)
class AndroidStart : ShadowApplication() {
    @RealObject private lateinit var app: Application

    @Implementation
    fun onCreate() {
        if (app.javaClass != Application::class.java) WorkManager.initialize(app, Configuration.Builder().build())
    }
}

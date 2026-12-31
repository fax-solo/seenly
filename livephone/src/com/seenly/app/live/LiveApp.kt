package com.seenly.app.live

import com.seenly.app.AppContainer
import com.seenly.app.PretendVideoPlayer
import com.seenly.app.SeenlyApp
import com.seenly.app.core.network.defaultOkHttpClient
import java.net.UnknownHostException

/** The real app, with its accounts on this computer (server/local.mjs) instead of online. */
class LiveApp : SeenlyApp() {
    /** Airplane mode: every request fails as it does without a connection. */
    @Volatile
    var offline = false

    override fun createContainer() = AppContainer(
        this,
        httpClient = {
            defaultOkHttpClient().newBuilder().addInterceptor { chain ->
                if (offline) throw UnknownHostException("airplane mode") else chain.proceed(chain.request())
            }.build()
        },
        cloudUrl = System.getProperty("live.accounts").orEmpty(),
        canTrack = System.getProperty("live.tracking") == "true",
        newPlayer = { PretendVideoPlayer() },
    )
}

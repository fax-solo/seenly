package com.seenly.app.domain.repository

import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.BrowserWatch
import com.seenly.app.domain.model.IgnoredTitle
import com.seenly.app.domain.model.TitleChoice
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.domain.tracking.PlaybackReport
import com.seenly.app.domain.tracking.SharedPage
import kotlinx.coroutines.flow.Flow

/** Recognises what plays, in Seenly or in other apps, and marks it as seen once it was. */
interface TrackingRepository {
    /** Newest first: what was noticed, including what still needs an answer. */
    fun observeVideos(): Flow<List<TrackedVideo>>
    fun observeIgnored(): Flow<List<IgnoredTitle>>

    /** Stores a report. Returns false when it is not, or not yet, something to track. */
    suspend fun report(report: PlaybackReport): Boolean

    /** Stores what was finished in linked browsers. Names not known yet wait for [retryPending]. */
    suspend fun takeIn(watched: List<BrowserWatch>)

    /** Tries again what could not be looked up without a connection, at most [names] different ones. */
    suspend fun retryPending(names: Int = 10)

    /** The user's answer. It is remembered for every video with that name. */
    suspend fun answer(id: Long, choice: TitleChoice, season: Int?, episode: Int?): Outcome<Unit>

    /** Marks what a shared page is about as seen: the user says which title it is. */
    suspend fun markSeen(page: SharedPage, choice: TitleChoice, season: Int?, episode: Int?): Outcome<Unit>

    /** "Not a series or film": takes back what it added and stops noticing that name. */
    suspend fun ignore(id: Long)
    suspend fun stopIgnoring(name: String)
    suspend fun removeOld()
}

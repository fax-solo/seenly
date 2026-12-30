package com.seenly.app.domain.model

data class PcSyncState(
    val paired: Boolean = false,
    val pcName: String? = null,
    val lastSyncAt: Long? = null,
)

/** One finished episode or film reported by the paired PC, using this library's ids. */
data class SyncedWatch(
    val mediaId: Long,
    val episodeId: Long?,
    val rewatch: Boolean,
    /** Really played on the PC, rather than ticked there by hand. */
    val played: Boolean,
    val at: Long,
    val localDate: String,
)

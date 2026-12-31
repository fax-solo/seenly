package com.seenly.app.ui.components

private const val SMALL_POSTER = "://images.metahub.space/poster/small/"

/**
 * The addresses to try for a picture, best first. Cinemeta names its smallest poster (300x450),
 * while the same address also has 500x750 (medium) and 780x1170 (large). The given one stays
 * last: it may be the only one that exists, or the only one kept on the phone for offline use.
 */
internal fun posterAddresses(url: String, large: Boolean): List<String> {
    if (SMALL_POSTER !in url) return listOf(url)
    fun size(name: String) = url.replace("/poster/small/", "/poster/$name/")
    return if (large) listOf(size("large"), size("medium"), url) else listOf(size("medium"), url)
}

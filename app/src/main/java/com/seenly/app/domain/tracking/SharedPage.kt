package com.seenly.app.domain.tracking

import java.net.URI

/** What a page shared from a browser or streaming app says was watched. */
data class SharedPage(
    /** The package name of the app that shared it, or empty. */
    val app: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
) {
    companion object {
        private val address = Regex("""https?://\S+""")
        private val quotes = Regex("""^[\s"“”„'«»:\-–]+|[\s"“”„'«»:\-–]+$""")

        /** Browsers put the address in [text] and the page's title in [heading]; other apps mix them. */
        fun read(text: String, heading: String?, app: String): SharedPage {
            val link = address.find(text)?.value
            val said = text.replace(address, " ").lineSequence().map { it.replace(quotes, "") }.firstOrNull { it.isNotEmpty() }
            val uri = link?.let { runCatching { URI(it.substringBefore('?').substringBefore('#')) }.getOrNull() }
            val title = heading?.takeIf { it.isNotBlank() && !address.containsMatchIn(it) } ?: said.orEmpty()
            val found = TitleParser.detect(title.take(300), host = uri?.host?.removePrefix("www."), path = uri?.rawPath)
            return SharedPage(app, found.title.take(200), found.season, found.episode)
        }
    }
}

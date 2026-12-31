package com.seenly.app.live

/**
 * Real artwork (from TMDB) for the made-up library, so the pages look as they will on a phone.
 * Offline, and for names that are not here, the drawn pictures in `samples/` take over.
 */
internal object SampleArt {
    private val posters = mapOf(
        "oni" to "vnasRNhwT5M3OvTAMzYn4i5fQcT", "blue" to "mVAWCCNBxPX3EUf9XhcFff4wW5V", "tokyo" to "arB3L9pZZBSzUPSC8BEv8c3X0bF",
        "dune" to "6izwz7rsy95ARzTR3poZ8H6c5pp", "lantern" to "jUo8cNmU400WtZiJss45HNXlQ2e", "field" to "vfJFJPepRKapMd5G2ro7klIRysq",
        "arrival" to "pEzNVQfdzYDzVK0XqxERIw2x2se", "paprika" to "nHJljo2Pi7XimYEgV9hvRchQWmg", "heat" to "umSVjVdbVwtx5ryCA2QXL44Durm",
        "akira" to "neZ0ykEsPqxamsX6o5QNUFILQrz", "severance" to "pPHpeI2X1qEd1CS1SeyrdhZ4qnT",
    )
    private val wide = mapOf(
        "oni" to "k7h9p81H6X6TGV70TgOp4TmjXco", "blue" to "8p39Ud6ZKMixBQ7R4frg2o3idzc", "tokyo" to "zYIFOocMfsKAEysBjhZ8akfXFdB",
        "severance" to "ixgFmf1X59PUZam2qbAfskx2gQr",
    )
    private val stills = mapOf(
        "blue" to listOf(
            "iP1wh8pjHPOP7S7DewTa4KDDgVO", "654vPnrKqjJufJj53Zg5uCV7jpE", "1PYnJ1W53ZPRyEYpp25EZbvrlJw", "tpNkGMMFxVaaHSUr0xi8WtxWtEs",
            "9DT2lF6SHysuBkd5vgCXK460WEk", "pyIWyOKZMnWBk6jAIrbnDOc0bP1", "sxrKwe2e9gWOVURsyHrciPXCh1k", "hzvtE1H7wPCom0pHwrrlKwgrOn2",
            "sMA1jXiKf31WxEmtY2OTs7vGpUw", "cUOPnuBTWz7i7jomwRR8XzMkbCd", "rz3xzgykJRv90rk03gzq0PnKPRO", "5fBnYivRNHmPUMvVRfWgdPfWKVT",
        ),
        "tokyo" to listOf(
            "6FcmZTXklg6ONMC11H0sqiMBpZ7", "f0ZhZ7fc7kWafyugqHbX7CoWhfO", "3egxb6LOeuuxOmtFJijFr9Va5h", "bJAhezqKrwaL14vnxZxISHR5ptk",
            "mR9h9yI9jr5n10QRpGw4deQStnD",
        ),
    )

    /** For names like "blue" (poster), "blue/wide" and "blue/9" (episode 9). */
    fun address(name: String): String? {
        val art = name.substringBefore('/')
        return when (val part = name.substringAfter('/', "")) {
            "" -> posters[art]?.let { "w500/$it" }
            "wide" -> wide[art]?.let { "w780/$it" }
            else -> stills[art]?.getOrNull(part.toInt() - 1)?.let { "w300/$it" }
        }?.let { "https://image.tmdb.org/t/p/$it.jpg" }
    }

    fun drawing(name: String): String = when (val art = name.substringBefore('/')) {
        "arrival" -> "field"
        "paprika" -> "lantern"
        "heat" -> "dune"
        "akira" -> "tokyo"
        "severance" -> "blue"
        else -> art
    }

    fun hasWide(art: String) = art in wide

    fun hasStill(art: String, episode: Int) = episode <= stills[art].orEmpty().size
}

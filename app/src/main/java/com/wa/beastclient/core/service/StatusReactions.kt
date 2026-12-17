package com.wa.beastclient.core.service

/** How WhatsApp reacts to a status, so Wupp sends exactly the same thing. */
object StatusReactions {
    /**
     * WhatsApp's status like: a green heart sent as a reaction on the status. Only the author
     * sees it, next to your name in their viewers list. Any other emoji isn't a like there.
     */
    const val LIKE = "\uD83D\uDC9A"

    /**
     * WhatsApp's eight quick reactions for a status. They aren't reactions on the wire: each one
     * goes to the author as a reply to the status, so it shows in your chat with them.
     */
    val QUICK = listOf(
        "\uD83D\uDE0D", // 😍
        "\uD83D\uDE02", // 😂
        "\uD83D\uDE2E", // 😮
        "\uD83D\uDE25", // 😥
        "\uD83D\uDE4F", // 🙏
        "\uD83D\uDC4F", // 👏
        "\uD83C\uDF89", // 🎉
        "\uD83D\uDCAF" // 💯
    )
}

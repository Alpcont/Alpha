package com.alp.alpha.domain

/** First-run classification by package name. The user can change any app with one tap. */
object Classifier {

    /** Package prefix of apps built from Alp's template (WalkBreak, Summit, Compound…). */
    const val OWN_PREFIX = "com.alp."
    const val SELF = "com.alp.alpha"

    val SPENDING = setOf(
        "com.instagram.android", // Instagram
        "com.instagram.lite",
        "com.instagram.barcelona", // Threads
        "com.zhiliaoapp.musically", // TikTok
        "com.zhiliaoapp.musically.go", // TikTok Lite
        "com.ss.android.ugc.trill", // TikTok (some regions)
        "com.twitter.android", // X / Twitter
        "com.google.android.youtube", // YouTube
        "com.reddit.frontpage", // Reddit
        "com.snapchat.android", // Snapchat
        "com.facebook.katana", // Facebook
        "com.facebook.lite",
        "com.pinterest", // Pinterest
        "tv.twitch.android.app", // Twitch
        "com.ninegag.android.app", // 9GAG
    )

    val INVESTING = setOf(
        "com.samsung.android.app.notes", // Samsung Notes
        "com.google.android.apps.docs", // Google Drive
        "com.google.android.apps.docs.editors.docs", // Google Docs
        "com.amazon.kindle", // Kindle
        "com.google.android.apps.books", // Play Books
        "com.duolingo", // Duolingo
        "com.anthropic.claude", // Claude
        "org.coursera.android", // Coursera
    )

    fun classify(packageName: String, isGame: Boolean): AppClass = when {
        packageName == SELF -> AppClass.NEUTRAL
        packageName in SPENDING -> AppClass.SPENDING
        packageName in INVESTING -> AppClass.INVESTING
        packageName.startsWith(OWN_PREFIX) -> AppClass.INVESTING
        isGame -> AppClass.SPENDING
        else -> AppClass.NEUTRAL
    }
}

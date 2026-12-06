package com.bettertube.app.data

import androidx.annotation.StringRes
import com.bettertube.app.R

enum class PlatformId {
    YouTube,
    Instagram,
    TikTok,
    Facebook,
    Pinterest,
    TwitterX,
    Kwai,
    Threads,
    SnapChat,
    DailyMotion,
    SoundCloud,
    BlueSky,
    OkRu,
    Reddit,
    Vimeo,
    Twitch,
}

data class PlatformInfo(
    val id: PlatformId,
    @StringRes val nameRes: Int,
    val packageName: String,
    val fallbackUrl: String,
)

object PlatformCatalog {
    val platforms: List<PlatformInfo> =
        listOf(
            PlatformInfo(PlatformId.YouTube, R.string.platform_youtube, "com.google.android.youtube", "https://m.youtube.com"),
            PlatformInfo(PlatformId.Instagram, R.string.platform_instagram, "com.instagram.android", "https://www.instagram.com"),
            PlatformInfo(PlatformId.TikTok, R.string.platform_tiktok, "com.zhiliaoapp.musically", "https://www.tiktok.com"),
            PlatformInfo(PlatformId.Facebook, R.string.platform_facebook, "com.facebook.katana", "https://m.facebook.com"),
            PlatformInfo(PlatformId.Pinterest, R.string.platform_pinterest, "com.pinterest", "https://www.pinterest.com"),
            PlatformInfo(PlatformId.TwitterX, R.string.platform_twitter_x, "com.twitter.android", "https://x.com"),
            PlatformInfo(PlatformId.Kwai, R.string.platform_kwai, "com.kwai.video", "https://www.kwai.com"),
            PlatformInfo(PlatformId.Threads, R.string.platform_threads, "com.instagram.barcelona", "https://www.threads.net"),
            PlatformInfo(PlatformId.SnapChat, R.string.platform_snapchat, "com.snapchat.android", "https://www.snapchat.com"),
            PlatformInfo(PlatformId.DailyMotion, R.string.platform_dailymotion, "com.dailymotion.dailymotion", "https://www.dailymotion.com"),
            PlatformInfo(PlatformId.SoundCloud, R.string.platform_soundcloud, "com.soundcloud.android", "https://soundcloud.com"),
            PlatformInfo(PlatformId.BlueSky, R.string.platform_bluesky, "xyz.blueskyweb.app", "https://bsky.app"),
            PlatformInfo(PlatformId.OkRu, R.string.platform_okru, "ru.ok.android", "https://ok.ru"),
            PlatformInfo(PlatformId.Reddit, R.string.platform_reddit, "com.reddit.frontpage", "https://www.reddit.com"),
            PlatformInfo(PlatformId.Vimeo, R.string.platform_vimeo, "com.vimeo.android.videoapp", "https://vimeo.com"),
            PlatformInfo(PlatformId.Twitch, R.string.platform_twitch, "tv.twitch.android.app", "https://www.twitch.tv"),
        )
}

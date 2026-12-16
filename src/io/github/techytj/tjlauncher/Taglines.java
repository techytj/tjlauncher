package io.github.techytj.tjlauncher;

import java.util.HashMap;
import java.util.Map;

/**
 * Short one-line descriptions of well-known TV apps, shown under the focused app's name.
 * Apps very rarely ship a description of their own, so TJLauncher carries these. Unknown apps
 * simply have no tagline.
 */
final class Taglines {
    private Taglines() {}

    private static final Map<String, String> MAP = new HashMap<>();

    private static void put(String text, String... pkgs) {
        for (String p : pkgs) MAP.put(p, text);
    }

    static {
        // Streaming
        put("Movies, series and originals", "com.netflix.ninja");
        put("Disney, Pixar, Marvel, Star Wars and more", "com.disney.disneyplus");
        put("Movies, series and live sport from Amazon",
                "com.amazon.amazonvideo.livingroom", "com.amazon.amazonvideo.livingroom.nvidia");
        put("HBO, movies and series", "ca.bellmedia.cravetv");
        put("Apple TV+ originals and the Apple TV store", "com.apple.atve.androidtv.appletv");
        put("Free live channels and movies on demand", "tv.pluto.android");
        put("Live TV, recordings and on-demand from Bell", "com.quickplay.android.bellmediaplayer");
        put("Classic TV shows and movies", "com.nostalgiatv");
        put("HBO, Warner Bros. and Discovery", "com.wbd.stream", "com.hbo.hbonow");
        put("Paramount+ series, movies and live TV", "com.cbs.ott");
        put("Peacock series, movies and live sport", "com.peacocktv.peacockandroid");
        put("Hulu series, movies and originals", "com.hulu.livingroomplus");
        put("Free movies and TV", "com.tubitv", "com.tubitv.ott");
        put("Live and on-demand sport", "com.dazn");
        put("Live TV from YouTube", "com.google.android.youtube.tvunplugged");
        put("CBC shows, news and live TV", "ca.cbc.android.cbctv");
        put("Live and on-demand Canadian TV", "com.bell.ctv.android", "ca.ctv.ctvgo");
        put("Global TV shows, news and live TV", "com.shawmedia.smglobal");

        // Video
        put("Videos, music and live streams", "com.google.android.youtube.tv");
        put("YouTube without ads, with SponsorBlock", "org.smarttube.stable", "com.liskovsoft.smarttubetv.beta");
        put("YouTube for kids", "com.google.android.youtube.tvkids");
        put("Movies and shows you've bought on Google", "com.google.android.videos");
        put("Live streams and gaming", "tv.twitch.android.app", "tv.twitch.android.viewer");

        // Your own media
        put("Your personal media server", "org.jellyfin.androidtv", "dev.jdtech.jellyfin");
        put("Your personal media server", "com.plexapp.android");
        put("Your Emby media server", "tv.emby.embyatv");
        put("Media centre for your own library", "org.xbmc.kodi");
        put("Plays almost any video or music file", "org.videolan.vlc");
        put("Music from your own servers", "app.symfonik.music.player");
        put("Music, podcasts and playlists", "com.spotify.tv.android");
        put("Music videos and songs", "com.google.android.youtube.tvmusic");
        put("Plays videos and photos cast from your devices", "com.futo.fcast.receiver.playstore");

        // Games
        put("Stream PC games from your gaming PC", "com.limelight");
        put("NVIDIA GeForce NOW cloud gaming and SHIELD games", "com.nvidia.tegrazone3");
        put("Games from Google Play", "com.google.android.play.games");
        put("Cloud gaming from NVIDIA", "com.nvidia.geforcenow");
        put("Play Xbox games in the cloud", "com.microsoft.xcloud", "com.gamepass");
        put("Retro games emulator", "com.retroarch", "com.retroarch.aarch64");

        // Tools
        put("Get apps and games", "com.android.vending");
        put("Device settings", "com.android.tv.settings");
        put("Browse and manage files", "com.android.documentsui", "com.lonelycatgames.Xplore");
        put("Photos and videos on this device", "com.android.gallery3d");
        put("Download files and install apps from the web", "com.esaba.downloader");
        put("Check your internet speed", "com.rma.speedtesttv", "com.ookla.speedtest.tv");
        put("Send files between nearby devices", "org.localsend.localsend_app");
        put("Private, secure connection", "com.vpn.iprovpn", "com.nordvpn.android", "com.expressvpn.vpn");
        put("Watch, browse and get recommendations", "com.google.android.tv");
        put("Check what your remote and controller send", "com.nvidia.inputviewer");
        put("Make your SHIELD remote beep to find it", "com.nvidia.remotelocator");
        put("Join SHIELD software previews", "com.nvidia.shieldbeta");
        put("Check for SHIELD software updates", "com.nvidia.ota");
        put("Browse the web", "com.android.chrome", "org.mozilla.tv.firefox", "com.opera.browser.tv");
        put("A sleek, remote-first launcher", "io.github.techytj.tjlauncher");
    }

    /** The tagline for {@code pkg}, or null if TJLauncher doesn't know it. */
    static String of(String pkg) {
        return MAP.get(pkg);
    }
}

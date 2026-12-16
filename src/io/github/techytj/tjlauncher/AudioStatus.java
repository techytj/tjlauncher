package io.github.techytj.tjlauncher;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * What the TV box is sending over HDMI right now (e.g. "Dolby Atmos", "PCM 5.1"). Android has
 * no public API for this, so TJLauncher reads the audio server's status the way `dumpsys` does. That
 * needs the DUMP permission, which only a computer can grant (once):
 *   adb shell pm grant io.github.techytj.tjlauncher android.permission.DUMP
 */
final class AudioStatus {
    static final String GRANT = "adb shell pm grant io.github.techytj.tjlauncher android.permission.DUMP";

    private AudioStatus() {}

    /** Icon for a format from {@link #current()}: Atmos dome, surround, or a single speaker. */
    static int icon(String f) {
        if (f == null) return R.drawable.ic_speaker;
        if (f.contains("Atmos")) return R.drawable.ic_atmos;
        if (f.contains("5.1") || f.contains("7.1") || f.contains("TrueHD") || f.contains("DTS")
                || f.startsWith("Dolby") || f.equals("Bitstream")) return R.drawable.ic_surround;
        return R.drawable.ic_speaker;
    }

    /** Few-character label to sit next to the icon: "Atmos", "5.1", "DTS", "Stereo"… */
    static String shortLabel(String f) {
        if (f == null) return "";
        if (f.contains("Atmos")) return "Atmos";
        if (f.contains("TrueHD")) return "TrueHD";
        if (f.startsWith("DTS")) return f.contains("5.1") ? "DTS 5.1" : f;
        if (f.contains("7.1")) return "7.1";
        if (f.contains("5.1")) return "5.1";
        if (f.startsWith("Dolby Digital Plus")) return "DD+";
        if (f.startsWith("Dolby Digital")) return "DD";
        return f;
    }

    static boolean available(Context c) {
        return c.checkSelfPermission(android.Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED;
    }

    /** The current HDMI output format, or null when nothing is playing (or it can't be read). Slow-ish: call off the UI thread. */
    static String current() {
        Process p = null;
        try {
            p = new ProcessBuilder("dumpsys", "media.audio_flinger").redirectErrorStream(true).start();
            String best = null;
            int bestRank = -1;
            String fmt = null, mask = null, type = null;
            boolean active = false, hdmi = false;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String l = line.trim();
                    if (l.startsWith("Output thread")) {
                        int rank = rank(active, hdmi, type);
                        if (rank > bestRank && fmt != null) { bestRank = rank; best = describe(fmt, mask); }
                        fmt = mask = null;
                        active = hdmi = false;
                        type = l.contains("(DIRECT)") ? "direct" : l.contains("(OFFLOAD)") ? "direct" : "mixer";
                    } else if (l.startsWith("Standby:")) {
                        active = l.contains("no");
                    } else if (l.startsWith("HAL format:")) {
                        fmt = between(l, "(", ")");
                    } else if (l.startsWith("Channel mask:")) {
                        mask = l;
                    } else if (l.startsWith("Output devices:") || l.startsWith("Output device:")) {
                        hdmi = l.contains("AUX_DIGITAL") || l.contains("HDMI");
                    }
                }
            }
            int rank = rank(active, hdmi, type);
            if (rank > bestRank && fmt != null) best = describe(fmt, mask);
            p.waitFor(2, TimeUnit.SECONDS);
            return best;
        } catch (Exception e) {
            return null;
        } finally {
            if (p != null) p.destroy();
        }
    }

    /** An active HDMI thread; a passthrough ("direct") stream beats the mixer. */
    private static int rank(boolean active, boolean hdmi, String type) {
        if (!active || !hdmi) return -1;
        return "direct".equals(type) ? 2 : 1;
    }

    private static String between(String s, String a, String b) {
        int i = s.indexOf(a), j = s.indexOf(b, i + 1);
        return i >= 0 && j > i ? s.substring(i + 1, j) : s;
    }

    private static String describe(String fmt, String maskLine) {
        String ch = channels(maskLine);
        switch (fmt) {
            case "AUDIO_FORMAT_E_AC3_JOC": return "Dolby Atmos";
            case "AUDIO_FORMAT_MAT": return "Dolby Atmos (TrueHD)";
            case "AUDIO_FORMAT_DOLBY_TRUEHD": return "Dolby TrueHD";
            case "AUDIO_FORMAT_E_AC3": return "Dolby Digital Plus" + (ch == null ? "" : " " + ch);
            case "AUDIO_FORMAT_AC3": return "Dolby Digital" + (ch == null ? "" : " " + ch);
            case "AUDIO_FORMAT_DTS": return "DTS" + (ch == null ? "" : " " + ch);
            case "AUDIO_FORMAT_DTS_HD": return "DTS-HD";
            case "AUDIO_FORMAT_IEC61937": return "Bitstream";
            default:
                if (fmt.startsWith("AUDIO_FORMAT_PCM")) return ch == null || ch.equals("2.0") ? "Stereo" : "PCM " + ch;
                return fmt.replace("AUDIO_FORMAT_", "").replace('_', ' ');
        }
    }

    /** "5.1" / "7.1" / "2.0" from a line like "Channel mask: 0x0000003f (front-left, ...)". */
    private static String channels(String maskLine) {
        if (maskLine == null) return null;
        int open = maskLine.indexOf('('), close = maskLine.lastIndexOf(')');
        if (open < 0 || close < open) return null;
        String inside = maskLine.substring(open + 1, close);
        int n = inside.isEmpty() ? 0 : inside.split(",").length;
        boolean lfe = inside.contains("low freq");
        if (n == 6 && lfe) return "5.1";
        if (n == 8 && lfe) return "7.1";
        if (n == 2) return "2.0";
        if (n == 1) return "Mono";
        return n > 0 ? n + "ch" : null;
    }
}

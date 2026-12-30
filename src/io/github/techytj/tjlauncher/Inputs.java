package io.github.techytj.tjlauncher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The TV's own inputs (HDMI, AV, …) on TVs with Android TV / Google TV built in. Opening an
 * input's passthrough channel makes the TV's Live TV app switch to it, the same as picking it
 * from the TV's input menu.
 */
final class Inputs {
    static final class Input {
        final String id;
        final String label;
        final boolean connected;

        Input(String id, String label, boolean connected) {
            this.id = id;
            this.label = label;
            this.connected = connected;
        }
    }

    private Inputs() {}

    /** True on a TV with physical inputs; false on boxes and dongles (SHIELD, Chromecast). */
    static boolean supported(Context c) {
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LIVE_TV) && !list(c).isEmpty();
    }

    /** Passthrough inputs the user hasn't hidden, in the TV's order (HDMI 1, HDMI 2, …). */
    static List<Input> list(Context c) {
        List<Input> out = new ArrayList<>();
        TvInputManager tim = (TvInputManager) c.getSystemService(Context.TV_INPUT_SERVICE);
        if (tim == null) return out;
        List<TvInputInfo> infos;
        try {
            infos = tim.getTvInputList();
        } catch (RuntimeException e) {
            return out;
        }
        for (TvInputInfo i : infos) {
            if (!i.isPassthroughInput() || i.getParentId() != null) continue;
            try {
                if (i.isHidden(c)) continue;
            } catch (RuntimeException ignored) {
                // Some TVs throw reading the hidden-inputs setting; show the input anyway.
            }
            out.add(new Input(i.getId(), label(c, i), stateOf(tim, i.getId()) != TvInputManager.INPUT_STATE_DISCONNECTED));
        }
        Collections.sort(out, (a, b) -> naturalCompare(a.label, b.label));
        return out;
    }

    /** Switches the TV to the input. */
    static boolean open(Activity a, Input in) {
        Intent i = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(in.id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return Nav.start(a, i);
    }

    private static String label(Context c, TvInputInfo i) {
        CharSequence custom = null;
        try {
            custom = i.loadCustomLabel(c);
        } catch (RuntimeException ignored) {
        }
        if (custom != null && custom.length() > 0) return custom.toString();
        CharSequence l = i.loadLabel(c);
        if (l != null && l.length() > 0) return l.toString();
        return i.getType() == TvInputInfo.TYPE_HDMI ? "HDMI" : "Input";
    }

    private static int stateOf(TvInputManager tim, String id) {
        try {
            return tim.getInputState(id);
        } catch (RuntimeException e) {
            return TvInputManager.INPUT_STATE_CONNECTED;
        }
    }

    /** "HDMI 2" before "HDMI 10". */
    private static int naturalCompare(String a, String b) {
        String na = a.replaceAll("\\D+", ""), nb = b.replaceAll("\\D+", "");
        String pa = a.replaceAll("\\d+", ""), pb = b.replaceAll("\\d+", "");
        int c = pa.compareToIgnoreCase(pb);
        if (c != 0 || na.isEmpty() || nb.isEmpty() || na.length() > 9 || nb.length() > 9) {
            return c != 0 ? c : a.compareToIgnoreCase(b);
        }
        return Integer.compare(Integer.parseInt(na), Integer.parseInt(nb));
    }
}

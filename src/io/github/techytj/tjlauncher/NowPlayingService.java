package io.github.techytj.tjlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;

/**
 * Exists only so the user can give TJLauncher "notification access", which is what Android requires
 * before an app may see and control other apps' media sessions (for the Now Playing card).
 * It does nothing with notifications themselves.
 */
public class NowPlayingService extends NotificationListenerService {
    static ComponentName component(Context c) {
        return new ComponentName(c, NowPlayingService.class);
    }

    static boolean enabled(Context c) {
        String list = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return list != null && list.contains(component(c).flattenToString());
    }
}

package de.blinkt.openvpn.core;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;

/**
 * OpenVPNService (libs/openvpn-ics.aar) is patched by libs/PatchOpenVpnNotification.java to post its status
 * notification through this class, so that the app's own notification is the only one.
 */
public final class SyncVpnNotificationHook {

    public interface Provider {
        int getId();
        Notification build();
    }

    public static volatile Provider sProvider;

    private SyncVpnNotificationHook() {}

    public static void startForeground(Service service, int id, Notification notification) {
        Provider provider = sProvider;
        if (provider != null) {
            service.startForeground(provider.getId(), provider.build());
        } else {
            service.startForeground(id, notification);
        }
    }

    /** The app keeps its own notification up to date, so the library's updates are dropped. */
    public static void notify(NotificationManager manager, int id, Notification notification) {
        if (sProvider == null) manager.notify(id, notification);
    }
}

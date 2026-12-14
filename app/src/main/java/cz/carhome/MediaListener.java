package cz.carhome;

import android.service.notification.NotificationListenerService;

/**
 * Holds no logic. Android lets only apps with notification access read other apps'
 * media sessions (title, artist, play/pause), so the user enables this service once.
 */
public final class MediaListener extends NotificationListenerService { }

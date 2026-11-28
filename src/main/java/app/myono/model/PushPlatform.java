package app.myono.model;

/**
 * Da dove passa una notifica dei messaggi del coach (27/11): Apple per l'iPhone, Google (Firebase) per Android. Scritta così
 * in {@code push_devices.platform} ({@code chk_push_devices_platform}, V258).
 */
public enum PushPlatform {
    APNS, FCM
}

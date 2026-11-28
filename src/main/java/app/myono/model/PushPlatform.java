package app.myono.model;

/**
 * Da dove passa una notifica dei messaggi del coach (27/11): Apple per l'iPhone, Google (Firebase) per Android. Scritta così
 * in {@code push_devices.platform} ({@code chk_push_devices_platform}, V258).
 */
public enum PushPlatform {
    APNS, FCM;

    /**
     * Il codice più lungo che si accetta, per le due piattaforme: quello di Apple sono 64 cifre esadecimali, quello di
     * Firebase sta sotto i 200 caratteri. Lo stesso numero è nel CHECK di V258, e sta sotto ai circa 2700 byte di una voce
     * dell'indice unico: con 4096 un codice fra i due passava la forma e l'INSERT rispondeva 500 (revisione del 28/11).
     */
    public static final int TOKEN_MOST = 1024;
}

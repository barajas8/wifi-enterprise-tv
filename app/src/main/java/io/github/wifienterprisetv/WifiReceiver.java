/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class WifiReceiver extends BroadcastReceiver {
    private final MainActivity activity;

    public WifiReceiver(MainActivity activity) {
        this.activity = activity;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        activity.onWifiIntent(intent);
    }
}

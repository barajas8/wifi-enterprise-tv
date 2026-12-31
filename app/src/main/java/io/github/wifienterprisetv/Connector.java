/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.NetworkInfo;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Crea la red, lanza la conexión y sigue su estado hasta que conecta, falla o se agota el tiempo. */
final class Connector {
    enum State { IDLE, WORKING, CONNECTED, FAILED }

    interface Listener {
        void onLog(String line);
        void onState(State state, String title, String detail);
    }

    private static final long ENABLE_TIMEOUT_MS = 15000;
    private static final long CONNECT_TIMEOUT_MS = 45000;

    private final Context context;
    private final WifiManager wifi;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private State state = State.IDLE;
    /** Red pendiente de crear mientras se enciende el WiFi. */
    private EnterpriseNetwork pending;
    private String ssid;
    private int networkId = -1;
    private String lastLogged = "";

    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            if (pending != null) {
                fail(R.string.err_wifi_off, R.string.err_wifi_off_detail);
            } else {
                fail(R.string.err_timeout, R.string.err_timeout_detail);
            }
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            handle(intent);
        }
    };

    Connector(Context context, WifiManager wifi, Listener listener) {
        this.context = context;
        this.wifi = wifi;
        this.listener = listener;
    }

    void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        context.registerReceiver(receiver, f);
    }

    void stop() {
        context.unregisterReceiver(receiver);
        handler.removeCallbacks(timeout);
    }

    void connect(EnterpriseNetwork network) {
        handler.removeCallbacks(timeout);
        networkId = -1;
        ssid = network.ssid;
        pending = network;
        setState(State.WORKING, context.getString(R.string.status_connecting, ssid), "");
        if (wifi.isWifiEnabled()) {
            apply();
            return;
        }
        log(context.getString(R.string.log_enabling_wifi));
        handler.postDelayed(timeout, ENABLE_TIMEOUT_MS);
        if (!wifi.setWifiEnabled(true)) fail(R.string.err_wifi_off, R.string.err_wifi_off_detail);
    }

    private void apply() {
        EnterpriseNetwork network = pending;
        pending = null;
        handler.removeCallbacks(timeout);
        try {
            WifiConfiguration conf = network.toConfiguration();
            // Primero se añade y solo después se limpian duplicados: si Android rechaza la nueva
            // configuración, la que ya funcionaba sigue intacta.
            int id = wifi.addNetwork(conf);
            if (id == -1) {
                boolean strict = Build.VERSION.SDK_INT >= 30 && (network.ca == null || network.domain.isEmpty());
                fail(R.string.err_rejected, strict ? R.string.err_rejected_strict : R.string.err_rejected_detail);
                return;
            }
            networkId = id;
            for (WifiConfiguration c : configured()) {
                if (c.networkId != id && conf.SSID.equals(c.SSID)
                        && c.allowedKeyManagement.get(WifiConfiguration.KeyMgmt.WPA_EAP)
                        && wifi.removeNetwork(c.networkId)) {
                    log(context.getString(R.string.log_removed_old, c.networkId));
                }
            }
            log(context.getString(R.string.log_created, id));
            wifi.saveConfiguration();
            wifi.disconnect();
            if (!wifi.enableNetwork(id, true)) {
                fail(R.string.err_rejected, R.string.err_rejected_detail);
                return;
            }
            wifi.reconnect();
            handler.postDelayed(timeout, CONNECT_TIMEOUT_MS);
        } catch (RuntimeException e) {
            // Los fabricantes modifican esta API: cualquier fallo debe verse en pantalla, no cerrar la app.
            log(e.toString());
            fail(R.string.err_rejected, R.string.err_rejected_detail);
        }
    }

    private void handle(Intent intent) {
        String action = intent.getAction();
        if (WifiManager.WIFI_STATE_CHANGED_ACTION.equals(action)) {
            if (pending != null && wifi.isWifiEnabled()) apply();
        } else if (WifiManager.SUPPLICANT_STATE_CHANGED_ACTION.equals(action)) {
            SupplicantState st = intent.getParcelableExtra(WifiManager.EXTRA_NEW_STATE);
            if (st != null) logOnce("Supplicant: " + st);
            boolean authError = intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1)
                    == WifiManager.ERROR_AUTHENTICATING;
            if (authError && state == State.WORKING && networkId != -1) {
                fail(R.string.err_auth, R.string.err_auth_detail);
            }
        } else if (WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(action)) {
            NetworkInfo ni = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO);
            if (ni == null) return;
            logOnce(context.getString(R.string.log_network, ni.getDetailedState()));
            if (ni.isConnected()) onConnected();
            else if (state == State.CONNECTED || state == State.IDLE) {
                setState(State.IDLE, context.getString(R.string.status_disconnected), "");
            }
        }
    }

    private void onConnected() {
        WifiInfo info = wifi.getConnectionInfo();
        if (info == null) return;
        String name = readableSsid(info);
        boolean isTarget = networkId != -1 && (info.getNetworkId() == networkId
                || (info.getNetworkId() == -1 && ("\"" + ssid + "\"").equals(info.getSSID())));
        if (isTarget) {
            handler.removeCallbacks(timeout);
            enableOthers();
            setState(State.CONNECTED, context.getString(R.string.status_connected, ssid), details(info));
        } else if (state == State.WORKING || state == State.FAILED) {
            // Android ha vuelto a otra red: no es la que se pidió, así que no cuenta como éxito.
            log(context.getString(R.string.log_other_network,
                    name != null ? name : context.getString(R.string.unknown_network)));
        } else {
            setState(State.IDLE, name != null ? context.getString(R.string.status_current, name)
                    : context.getString(R.string.status_current_unknown), details(info));
        }
    }

    /** Nombre de la red, o null si Android lo oculta por falta del permiso de ubicación. */
    private String readableSsid(WifiInfo info) {
        String s = info.getSSID();
        if (s == null || s.contains("unknown ssid")) return null;
        return s.replaceAll("^\"|\"$", "");
    }

    private String details(WifiInfo info) {
        int ip = info.getIpAddress();
        String address = String.format(Locale.US, "%d.%d.%d.%d",
                ip & 255, ip >> 8 & 255, ip >> 16 & 255, ip >> 24 & 255);
        return context.getString(R.string.connection_details, address, info.getRssi(), info.getLinkSpeed());
    }

    private void fail(int title, int detail) {
        handler.removeCallbacks(timeout);
        pending = null;
        enableOthers();
        log(context.getString(title));
        setState(State.FAILED, context.getString(title), context.getString(detail));
    }

    /** Hasta Android 7, enableNetwork(id, true) deja desactivadas las demás redes guardadas. */
    private void enableOthers() {
        if (Build.VERSION.SDK_INT >= 26 || networkId == -1) return;
        for (WifiConfiguration c : configured()) {
            if (c.networkId != networkId) wifi.enableNetwork(c.networkId, false);
        }
        wifi.saveConfiguration();
    }

    private List<WifiConfiguration> configured() {
        List<WifiConfiguration> list = null;
        try {
            list = wifi.getConfiguredNetworks();
        } catch (SecurityException e) {
            log(e.toString());
        }
        return list != null ? list : Collections.<WifiConfiguration>emptyList();
    }

    private void setState(State s, String title, String detail) {
        state = s;
        listener.onState(s, title, detail);
    }

    private void logOnce(String line) {
        if (!line.equals(lastLogged)) log(line);
    }

    private void log(String line) {
        lastLogged = line;
        listener.onLog(line);
    }
}

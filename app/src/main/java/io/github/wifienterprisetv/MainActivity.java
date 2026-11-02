/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.NetworkInfo;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiEnterpriseConfig;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements View.OnClickListener {

    // Preferencias locales: se recuerdan red, usuario y métodos, NUNCA la contraseña.
    private static final String PREFS = "settings";

    private static final String[] EAP_LABELS = {"PEAP", "TTLS"};
    private static final int[] EAP_VALUES = {
            WifiEnterpriseConfig.Eap.PEAP, WifiEnterpriseConfig.Eap.TTLS};
    private static final String[] PHASE2_LABELS = {"MSCHAPV2", "PAP", "GTC", "Ninguna"};
    private static final int[] PHASE2_VALUES = {
            WifiEnterpriseConfig.Phase2.MSCHAPV2, WifiEnterpriseConfig.Phase2.PAP,
            WifiEnterpriseConfig.Phase2.GTC, WifiEnterpriseConfig.Phase2.NONE};

    private WifiManager wifi;
    private EditText ssidField, userField, passField, anonField;
    private Spinner eapSpinner, phase2Spinner;
    private TextView statusView, logView;
    private boolean receiverRegistered = false;

    private final WifiReceiver receiver = new WifiReceiver(this);
    private Button connectButton, settingsButton;

    void onWifiIntent(Intent intent) {
        String action = intent.getAction();
        if (WifiManager.SUPPLICANT_STATE_CHANGED_ACTION.equals(action)) {
            SupplicantState st = intent.getParcelableExtra(WifiManager.EXTRA_NEW_STATE);
            int err = intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, -1);
            if (err == WifiManager.ERROR_AUTHENTICATING) {
                log("ERROR de autenticación: el RADIUS rechazó las credenciales o el método EAP.");
                setStatus("Fallo de autenticación", Color.rgb(230, 80, 80));
            } else if (st != null) {
                log("Supplicant: " + st);
            }
        } else if (WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(action)) {
            NetworkInfo ni = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO);
            if (ni != null) {
                log("Red: " + ni.getDetailedState());
                if (ni.isConnected()) {
                    WifiInfo wi = wifi.getConnectionInfo();
                    String ssid = wi != null ? wi.getSSID() : "?";
                    setStatus("CONECTADO " + ssid, Color.rgb(80, 200, 120));
                }
            }
        }
    }

    @Override
    public void onClick(View v) {
        if (v == connectButton) {
            connect();
        } else if (v == settingsButton) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
            } catch (Exception e) {
                log("No se pudieron abrir los ajustes: " + e);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        setContentView(buildUi());

        if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            // Solo sirve para poder leer el nombre de la red conectada; no es imprescindible.
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
        }
        log("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.MODEL);
        log("Pulsa CONECTAR para crear la red Enterprise.");
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION);
        f.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
        registerReceiver(receiver, f);
        receiverRegistered = true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiverRegistered) {
            unregisterReceiver(receiver);
            receiverRegistered = false;
        }
    }

    private View buildUi() {
        int pad = dp(24);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(24, 28, 36));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        // Columna izquierda: formulario
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        root.addView(form, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("WiFi Enterprise (802.1X)");
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        form.addView(title);

        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        ssidField = addField(form, "Red (SSID)", p.getString("ssid", ""), false);
        userField = addField(form, "Usuario (identidad)", p.getString("user", ""), false);
        passField = addField(form, "Contraseña", "", true);
        anonField = addField(form, "Identidad anónima (opcional)", p.getString("anon", ""), false);

        eapSpinner = addSpinner(form, "Método EAP", EAP_LABELS);
        phase2Spinner = addSpinner(form, "Autenticación fase 2", PHASE2_LABELS);
        eapSpinner.setSelection(clamp(p.getInt("eap", 0), EAP_LABELS.length));
        phase2Spinner.setSelection(clamp(p.getInt("phase2", 0), PHASE2_LABELS.length));

        Button connect = new Button(this);
        connect.setText("CONECTAR");
        connect.setTextSize(20);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(16);
        form.addView(connect, blp);
        connectButton = connect;
        connect.setOnClickListener(this);

        Button wifiSettings = new Button(this);
        wifiSettings.setText("Abrir ajustes WiFi del sistema");
        form.addView(wifiSettings, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        settingsButton = wifiSettings;
        wifiSettings.setOnClickListener(this);

        // Columna derecha: estado y registro
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(dp(32), 0, 0, 0);
        root.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        statusView = new TextView(this);
        statusView.setTextSize(22);
        statusView.setTypeface(Typeface.DEFAULT_BOLD);
        statusView.setTextColor(Color.LTGRAY);
        statusView.setText("Sin configurar");
        right.addView(statusView);

        logView = new TextView(this);
        logView.setTextSize(14);
        logView.setTextColor(Color.rgb(190, 200, 210));
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(0, dp(12), 0, 0);
        right.addView(logView);

        if (ssidField.getText().length() == 0) ssidField.requestFocus();
        else if (userField.getText().length() == 0) userField.requestFocus();
        else passField.requestFocus();
        return scroll;
    }

    private EditText addField(LinearLayout parent, String label, String value, boolean password) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(Color.rgb(160, 170, 185));
        l.setPadding(0, dp(12), 0, 0);
        parent.addView(l);

        EditText e = new EditText(this);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setInputType(password
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        parent.addView(e, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    private Spinner addSpinner(LinearLayout parent, String label, String[] items) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(Color.rgb(160, 170, 185));
        l.setPadding(0, dp(12), 0, 0);
        parent.addView(l);

        Spinner s = new Spinner(this, Spinner.MODE_DIALOG);
        ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        s.setGravity(Gravity.START);
        parent.addView(s, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    private void connect() {
        String ssid = ssidField.getText().toString().trim();
        String user = userField.getText().toString().trim();
        String pass = passField.getText().toString();
        String anon = anonField.getText().toString().trim();
        if (ssid.isEmpty() || user.isEmpty()) {
            log("Falta la red o el usuario.");
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("ssid", ssid)
                .putString("user", user)
                .putString("anon", anon)
                .putInt("eap", eapSpinner.getSelectedItemPosition())
                .putInt("phase2", phase2Spinner.getSelectedItemPosition())
                .apply();

        try {
            if (!wifi.isWifiEnabled()) {
                log("Activando WiFi...");
                wifi.setWifiEnabled(true);
            }

            String quoted = "\"" + ssid + "\"";

            // Quitar configuraciones anteriores de esta red (solo se pueden borrar las creadas por esta app)
            List<WifiConfiguration> existing = wifi.getConfiguredNetworks();
            if (existing != null) {
                for (WifiConfiguration c : existing) {
                    if (quoted.equals(c.SSID)) {
                        boolean ok = wifi.removeNetwork(c.networkId);
                        log("Configuración previa id " + c.networkId + (ok ? " borrada" : " no se pudo borrar (creada por el sistema)"));
                    }
                }
            }

            WifiConfiguration conf = new WifiConfiguration();
            conf.SSID = quoted;
            conf.hiddenSSID = false;
            conf.allowedKeyManagement.clear();
            conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_EAP);
            conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.IEEE8021X);

            WifiEnterpriseConfig ent = new WifiEnterpriseConfig();
            ent.setEapMethod(EAP_VALUES[eapSpinner.getSelectedItemPosition()]);
            ent.setPhase2Method(PHASE2_VALUES[phase2Spinner.getSelectedItemPosition()]);
            ent.setIdentity(user);
            ent.setPassword(pass);
            if (!anon.isEmpty()) ent.setAnonymousIdentity(anon);
            // Sin certificado CA = "No validar". Android 9 lo permite; versiones más nuevas pueden rechazarlo.
            conf.enterpriseConfig = ent;

            int id = wifi.addNetwork(conf);
            if (id == -1) {
                log("addNetwork devolvió -1: el sistema rechazó la configuracion.");
                log("Si ya existe una red con ese nombre creada desde Ajustes, olvídala allí y reintenta.");
                setStatus("No se pudo crear la red", Color.rgb(230, 80, 80));
                return;
            }
            log("Red creada con id " + id + " (" + EAP_LABELS[eapSpinner.getSelectedItemPosition()]
                    + " / " + PHASE2_LABELS[phase2Spinner.getSelectedItemPosition()] + ")");
            wifi.saveConfiguration();
            wifi.disconnect();
            boolean en = wifi.enableNetwork(id, true);
            wifi.reconnect();
            log("Conectando... (enableNetwork=" + en + ")");
            setStatus("Conectando a " + ssid + "...", Color.rgb(240, 190, 80));
        } catch (Exception e) {
            log("Excepción: " + e);
            setStatus("Error", Color.rgb(230, 80, 80));
        }
    }

    private void setStatus(String s, int color) {
        statusView.setText(s);
        statusView.setTextColor(color);
    }

    private void log(String s) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String cur = logView.getText().toString();
        String next = t + "  " + s + "\n" + cur;
        if (next.length() > 4000) next = next.substring(0, 4000);
        logView.setText(next);
    }

    private static int clamp(int v, int size) {
        return v >= 0 && v < size ? v : 0;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}

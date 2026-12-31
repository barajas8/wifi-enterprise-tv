/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.KeyEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity implements View.OnClickListener, Connector.Listener {

    // Preferencias locales: se recuerdan red, usuario y métodos, NUNCA la contraseña.
    private static final String PREFS = "settings";
    /** Copia del certificado de CA (es público), para que siga disponible sin el pendrive. */
    private static final String CA_FILE = "ca.crt";

    private static final int REQUEST_SCAN = 1;
    private static final int REQUEST_CA = 2;
    private static final int REQUEST_CLIENT = 3;
    private static final long SCAN_TIMEOUT_MS = 10000;

    private static final String[] CA_EXTENSIONS = {".pem", ".crt", ".cer", ".der"};
    private static final String[] CLIENT_EXTENSIONS = {".p12", ".pfx"};

    private WifiManager wifi;
    private Connector connector;
    private final Handler handler = new Handler();

    private EditText ssidField, identityField, passwordField, anonymousField, domainField;
    private CheckBox hiddenBox;
    private Spinner eapSpinner, phase2Spinner;
    private TextView statusView, statusDetailView, logView;
    private Button caButton, clientButton;

    /** Opciones de fase 2 visibles ahora mismo y la elegida. */
    private int[] phase2Options = {};
    private int phase2;
    private X509Certificate[] ca;
    private Certs.Client client;

    /**
     * Los campos de texto se quedan con las flechas del mando para mover el cursor y atrapan el foco:
     * arriba y abajo cambian siempre de campo; izquierda y derecha, al llegar al borde del texto.
     */
    private static final View.OnKeyListener LEAVE_FIELD = new View.OnKeyListener() {
        @Override
        public boolean onKey(View v, int keyCode, KeyEvent event) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            EditText field = (EditText) v;
            int direction;
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) direction = View.FOCUS_UP;
            else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) direction = View.FOCUS_DOWN;
            else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && field.getSelectionEnd() == 0) {
                direction = View.FOCUS_LEFT;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && field.getSelectionEnd() == field.length()) {
                direction = View.FOCUS_RIGHT;
            } else {
                return false;
            }
            View next = v.focusSearch(direction);
            return next != null && next != v && next.requestFocus(direction);
        }
    };

    private AlertDialog scanDialog;
    private BroadcastReceiver scanReceiver;
    private final Runnable scanTimeout = new Runnable() {
        @Override
        public void run() {
            showScanResults();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        setContentView(R.layout.activity_main);
        bindViews();
        loadSettings();

        log("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), " + Build.MODEL);
        connector = new Connector(this, wifi, this);
        connector.start();
    }

    @Override
    protected void onDestroy() {
        endScan();
        connector.stop();
        super.onDestroy();
    }

    private void bindViews() {
        ssidField = findViewById(R.id.ssid);
        hiddenBox = findViewById(R.id.hidden);
        eapSpinner = findViewById(R.id.eap);
        phase2Spinner = findViewById(R.id.phase2);
        identityField = findViewById(R.id.identity);
        passwordField = findViewById(R.id.password);
        anonymousField = findViewById(R.id.anonymous);
        domainField = findViewById(R.id.domain);
        caButton = findViewById(R.id.pick_ca);
        clientButton = findViewById(R.id.pick_client);
        statusView = findViewById(R.id.status);
        statusDetailView = findViewById(R.id.status_detail);
        logView = findViewById(R.id.log);
        for (int id : new int[]{R.id.scan, R.id.connect, R.id.settings, R.id.pick_ca, R.id.pick_client}) {
            findViewById(id).setOnClickListener(this);
        }
        for (EditText e : new EditText[]{ssidField, identityField, passwordField, anonymousField, domainField}) {
            e.setOnKeyListener(LEAVE_FIELD);
        }
        ((CheckBox) findViewById(R.id.show_password)).setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean show) {
                        passwordField.setTransformationMethod(
                                show ? null : PasswordTransformationMethod.getInstance());
                        passwordField.setSelection(passwordField.length());
                    }
                });
        setItems(eapSpinner, EnterpriseNetwork.EAP_LABELS);
        eapSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateForm();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        phase2Spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                phase2 = phase2Options[position];
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void loadSettings() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        ssidField.setText(p.getString("ssid", ""));
        hiddenBox.setChecked(p.getBoolean("hidden", false));
        identityField.setText(p.getString("user", ""));
        anonymousField.setText(p.getString("anon", ""));
        domainField.setText(p.getString("domain", ""));
        phase2 = p.getInt("phase2", EnterpriseNetwork.P2_MSCHAPV2);
        int eap = p.getInt("eap", EnterpriseNetwork.PEAP);
        eapSpinner.setSelection(eap >= 0 && eap < EnterpriseNetwork.EAP_LABELS.length ? eap : 0);
        File caFile = getFileStreamPath(CA_FILE);
        if (caFile.exists()) {
            try {
                ca = Certs.parseCa(FileBrowser.read(caFile));
            } catch (IOException | GeneralSecurityException e) {
                log(getString(R.string.err_ca));
            }
        }
        updateForm();

        if (ssidField.length() == 0) findViewById(R.id.scan).requestFocus();
        else if (identityField.length() == 0) identityField.requestFocus();
        else if (eapSpinner.getSelectedItemPosition() == EnterpriseNetwork.TLS) clientButton.requestFocus();
        else passwordField.requestFocus();
    }

    /** Muestra solo los campos que usa el método EAP elegido. */
    private void updateForm() {
        int eap = eapSpinner.getSelectedItemPosition();
        boolean tls = eap == EnterpriseNetwork.TLS;
        show(R.id.phase2_group, !tls);
        show(R.id.password_group, !tls);
        show(R.id.client_group, tls);
        show(R.id.domain_group, ca != null);
        caButton.setText(ca == null ? getString(R.string.pick_ca) : Certs.displayName(ca[0]));
        clientButton.setText(client == null
                ? getString(R.string.pick_client) : Certs.displayName(client.chain[0]));
        if (tls) return;

        phase2Options = EnterpriseNetwork.phase2For(eap);
        String[] labels = new String[phase2Options.length];
        int selected = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = phase2Label(phase2Options[i]);
            if (phase2Options[i] == phase2) selected = i;
        }
        phase2 = phase2Options[selected];
        setItems(phase2Spinner, labels);
        phase2Spinner.setSelection(selected);
    }

    private String phase2Label(int value) {
        switch (value) {
            case EnterpriseNetwork.P2_MSCHAPV2: return "MSCHAPv2";
            case EnterpriseNetwork.P2_PAP: return "PAP";
            case EnterpriseNetwork.P2_GTC: return "GTC";
            case EnterpriseNetwork.P2_MSCHAP: return "MSCHAP";
            default: return getString(R.string.phase2_none);
        }
    }

    private void setItems(Spinner spinner, String[] items) {
        ArrayAdapter<String> a = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(a);
    }

    private void show(int id, boolean visible) {
        findViewById(id).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.connect) {
            connect();
        } else if (id == R.id.scan) {
            if (granted(Manifest.permission.ACCESS_FINE_LOCATION, REQUEST_SCAN)) scan();
        } else if (id == R.id.pick_ca) {
            if (ca != null) showCaOptions();
            else if (granted(Manifest.permission.READ_EXTERNAL_STORAGE, REQUEST_CA)) pickCa();
        } else if (id == R.id.pick_client) {
            if (granted(Manifest.permission.READ_EXTERNAL_STORAGE, REQUEST_CLIENT)) pickClient();
        } else if (id == R.id.settings) {
            try {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            } catch (RuntimeException e) {
                message(getString(R.string.err_no_settings));
            }
        }
    }

    // --- Permisos: se piden solo al usar la función que los necesita ---

    private boolean granted(String permission, int request) {
        if (Build.VERSION.SDK_INT < 23
                || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{permission}, request);
        return false;
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (results.length == 0) return;
        boolean ok = results[0] == PackageManager.PERMISSION_GRANTED;
        if (request == REQUEST_SCAN) {
            if (ok) scan();
            else message(getString(R.string.permission_location));
        } else if (!ok) {
            message(getString(R.string.permission_storage));
        } else if (request == REQUEST_CA) {
            pickCa();
        } else if (request == REQUEST_CLIENT) {
            pickClient();
        }
    }

    // --- Búsqueda de redes ---

    private void scan() {
        if (!wifi.isWifiEnabled()) {
            message(getString(R.string.scan_wifi_off));
            return;
        }
        endScan();
        scanReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // El primer aviso puede ser el de un escaneo anterior.
                if (!isInitialStickyBroadcast()) showScanResults();
            }
        };
        registerReceiver(scanReceiver, new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));
        scanDialog = new AlertDialog.Builder(this)
                .setMessage(R.string.scan_running)
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface d) {
                        if (d == scanDialog) endScan();
                    }
                })
                .show();
        // Android limita los escaneos seguidos: si rechaza este, valen los últimos resultados.
        if (wifi.startScan()) handler.postDelayed(scanTimeout, SCAN_TIMEOUT_MS);
        else showScanResults();
    }

    private void endScan() {
        handler.removeCallbacks(scanTimeout);
        if (scanReceiver != null) {
            unregisterReceiver(scanReceiver);
            scanReceiver = null;
        }
        AlertDialog d = scanDialog;
        scanDialog = null;
        if (d != null) d.dismiss();
    }

    private void showScanResults() {
        endScan();
        List<ScanResult> results;
        try {
            results = new ArrayList<ScanResult>(wifi.getScanResults());
        } catch (SecurityException e) {
            results = new ArrayList<ScanResult>();
        }
        if (results.isEmpty() && !locationEnabled()) {
            message(getString(R.string.scan_location_off));
            return;
        }
        Collections.sort(results, new Comparator<ScanResult>() {
            @Override
            public int compare(ScanResult a, ScanResult b) {
                return Integer.compare(b.level, a.level);
            }
        });
        Map<String, Integer> networks = new LinkedHashMap<String, Integer>();
        int others = 0;
        for (ScanResult r : results) {
            if (r.SSID == null || r.SSID.isEmpty()) continue;
            if (!r.capabilities.contains("EAP")) others++;
            else if (!networks.containsKey(r.SSID)) networks.put(r.SSID, r.level);
        }
        if (networks.isEmpty()) {
            message(getString(R.string.scan_none, others));
            return;
        }
        final List<String> names = new ArrayList<String>(networks.keySet());
        String[] labels = new String[names.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = names.get(i) + "  (" + networks.get(names.get(i)) + " dBm)";
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.scan_title)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        ssidField.setText(names.get(which));
                        hiddenBox.setChecked(false);
                        identityField.requestFocus();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean locationEnabled() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return false;
        if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
        return Settings.Secure.getInt(getContentResolver(), Settings.Secure.LOCATION_MODE, 0) != 0;
    }

    // --- Certificados ---

    private void showCaOptions() {
        new AlertDialog.Builder(this)
                .setTitle(Certs.displayName(ca[0]))
                .setItems(new String[]{getString(R.string.ca_choose), getString(R.string.ca_remove)},
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                if (which == 1) {
                                    ca = null;
                                    domainField.setText("");
                                    deleteFile(CA_FILE);
                                    updateForm();
                                } else if (granted(Manifest.permission.READ_EXTERNAL_STORAGE, REQUEST_CA)) {
                                    pickCa();
                                }
                            }
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void pickCa() {
        new FileBrowser(this, R.string.label_ca, CA_EXTENSIONS, new FileBrowser.Callback() {
            @Override
            public void onFile(File file) {
                try {
                    byte[] data = FileBrowser.read(file);
                    ca = Certs.parseCa(data);
                    FileOutputStream out = openFileOutput(CA_FILE, MODE_PRIVATE);
                    try {
                        out.write(data);
                    } finally {
                        out.close();
                    }
                } catch (IOException | GeneralSecurityException e) {
                    log(e.toString());
                    message(getString(R.string.err_ca));
                }
                updateForm();
            }
        }).show();
    }

    private void pickClient() {
        new FileBrowser(this, R.string.label_client_cert, CLIENT_EXTENSIONS, new FileBrowser.Callback() {
            @Override
            public void onFile(File file) {
                askClientPassword(file);
            }
        }).show();
    }

    private void askClientPassword(final File file) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle(R.string.p12_password)
                .setView(input)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        try {
                            client = Certs.parsePkcs12(FileBrowser.read(file),
                                    input.getText().toString().toCharArray());
                            updateForm();
                        } catch (IOException | GeneralSecurityException e) {
                            log(e.toString());
                            message(getString(R.string.err_p12));
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // --- Conexión ---

    private void connect() {
        EnterpriseNetwork n = new EnterpriseNetwork();
        n.ssid = text(ssidField);
        n.hidden = hiddenBox.isChecked();
        n.eap = eapSpinner.getSelectedItemPosition();
        n.phase2 = phase2;
        n.identity = text(identityField);
        n.anonymous = text(anonymousField);
        n.password = passwordField.getText().toString();
        n.ca = ca;
        n.domain = text(domainField);
        n.client = client;

        int error = n.validate();
        if (error != 0) {
            message(getString(error));
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString("ssid", n.ssid)
                .putBoolean("hidden", n.hidden)
                .putString("user", n.identity)
                .putString("anon", n.anonymous)
                .putString("domain", n.domain)
                .putInt("eap", n.eap)
                .putInt("phase2", n.phase2)
                .apply();
        if (n.ca == null) log(getString(R.string.log_no_validation));
        else if (n.domain.isEmpty()) log(getString(R.string.log_no_domain));
        else if (Build.VERSION.SDK_INT < 23) log(getString(R.string.log_domain_unsupported));
        connector.connect(n);
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }

    // --- Estado y registro ---

    @Override
    public void onState(Connector.State state, String title, String detail) {
        int color = R.color.text;
        if (state == Connector.State.WORKING) color = R.color.busy;
        else if (state == Connector.State.CONNECTED) color = R.color.ok;
        else if (state == Connector.State.FAILED) color = R.color.error;
        statusView.setText(title);
        statusView.setTextColor(getResources().getColor(color));
        statusDetailView.setText(detail);
        statusDetailView.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onLog(String line) {
        log(line);
    }

    private void message(String text) {
        new AlertDialog.Builder(this).setMessage(text).setPositiveButton(android.R.string.ok, null).show();
    }

    private void log(String s) {
        String t = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String next = t + "  " + s + "\n" + logView.getText();
        logView.setText(next.length() > 4000 ? next.substring(0, 4000) : next);
    }
}

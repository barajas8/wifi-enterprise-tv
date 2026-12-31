/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiEnterpriseConfig;
import android.os.Build;

import java.security.cert.X509Certificate;

/** Datos del formulario, su validación y su traducción a la configuración de Android. */
final class EnterpriseNetwork {
    static final int PEAP = 0;
    static final int TTLS = 1;
    static final int TLS = 2;
    static final String[] EAP_LABELS = {"PEAP", "TTLS", "TLS"};
    private static final int[] EAP_VALUES = {
            WifiEnterpriseConfig.Eap.PEAP, WifiEnterpriseConfig.Eap.TTLS, WifiEnterpriseConfig.Eap.TLS};

    // El orden de los cuatro primeros es el de la versión 1.0.0: las preferencias guardan este índice.
    static final int P2_MSCHAPV2 = 0;
    static final int P2_PAP = 1;
    static final int P2_GTC = 2;
    static final int P2_NONE = 3;
    static final int P2_MSCHAP = 4;
    private static final int[] PHASE2_VALUES = {
            WifiEnterpriseConfig.Phase2.MSCHAPV2, WifiEnterpriseConfig.Phase2.PAP,
            WifiEnterpriseConfig.Phase2.GTC, WifiEnterpriseConfig.Phase2.NONE,
            WifiEnterpriseConfig.Phase2.MSCHAP};

    String ssid = "";
    boolean hidden;
    int eap = PEAP;
    int phase2 = P2_MSCHAPV2;
    String identity = "";
    String anonymous = "";
    String password = "";
    X509Certificate[] ca;
    String domain = "";
    Certs.Client client;

    /** Opciones de fase 2 válidas para cada método EAP. */
    static int[] phase2For(int eap) {
        switch (eap) {
            case PEAP: return new int[]{P2_MSCHAPV2, P2_GTC, P2_NONE};
            case TTLS: return new int[]{P2_MSCHAPV2, P2_PAP, P2_MSCHAP, P2_GTC, P2_NONE};
            default: return new int[]{P2_NONE};
        }
    }

    /** Devuelve 0 si todo es correcto o el identificador del mensaje de error. */
    int validate() {
        if (ssid.isEmpty()) return R.string.err_no_ssid;
        if (identity.isEmpty()) return R.string.err_no_identity;
        if (eap == TLS) {
            if (client == null) return R.string.err_no_client_cert;
        } else if (password.isEmpty()) {
            return R.string.err_no_password;
        }
        if (!domain.isEmpty() && ca == null) return R.string.err_domain_without_ca;
        return 0;
    }

    String quotedSsid() {
        return "\"" + ssid + "\"";
    }

    WifiConfiguration toConfiguration() {
        WifiConfiguration conf = new WifiConfiguration();
        conf.SSID = quotedSsid();
        conf.hiddenSSID = hidden;
        conf.allowedKeyManagement.clear();
        conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_EAP);
        conf.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.IEEE8021X);

        WifiEnterpriseConfig ent = new WifiEnterpriseConfig();
        ent.setEapMethod(EAP_VALUES[eap]);
        ent.setIdentity(identity);
        if (eap == TLS) {
            if (Build.VERSION.SDK_INT >= 26) {
                ent.setClientKeyEntryWithCertificateChain(client.key, client.chain);
            } else {
                ent.setClientKeyEntry(client.key, client.chain[0]);
            }
        } else {
            ent.setPhase2Method(PHASE2_VALUES[phase2]);
            ent.setPassword(password);
            if (!anonymous.isEmpty()) ent.setAnonymousIdentity(anonymous);
        }
        if (ca != null) {
            if (Build.VERSION.SDK_INT >= 24) ent.setCaCertificates(ca);
            else ent.setCaCertificate(ca[0]);
            if (!domain.isEmpty() && Build.VERSION.SDK_INT >= 23) ent.setDomainSuffixMatch(domain);
        }
        conf.enterpriseConfig = ent;
        return conf;
    }
}

/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/** Lectura de certificados. Sin dependencias de Android para poder probarla en la JVM. */
final class Certs {
    private static final String BEGIN = "-----BEGIN CERTIFICATE-----";
    private static final String END = "-----END CERTIFICATE-----";
    private static final Charset ASCII = Charset.forName("US-ASCII");

    private Certs() {}

    /** Clave privada y cadena de certificados de un usuario (EAP-TLS). */
    static final class Client {
        final PrivateKey key;
        final X509Certificate[] chain;

        Client(PrivateKey key, X509Certificate[] chain) {
            this.key = key;
            this.chain = chain;
        }
    }

    /** Devuelve los certificados de CA de un archivo PEM (uno o varios) o DER. */
    static X509Certificate[] parseCa(byte[] data) throws CertificateException {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        List<X509Certificate> found = new ArrayList<X509Certificate>();
        String text = new String(data, ASCII);
        int start = text.indexOf(BEGIN);
        if (start < 0) {
            found.add(read(factory, data));
        }
        while (start >= 0) {
            int end = text.indexOf(END, start);
            if (end < 0) throw new CertificateException("PEM truncated");
            end += END.length();
            // Se extrae cada bloque: el texto suelto de algunos PEM confunde a CertificateFactory.
            found.add(read(factory, (text.substring(start, end) + "\n").getBytes(ASCII)));
            start = text.indexOf(BEGIN, end);
        }
        List<X509Certificate> cas = new ArrayList<X509Certificate>();
        for (X509Certificate c : found) {
            if (c.getBasicConstraints() >= 0) cas.add(c);
        }
        if (cas.isEmpty()) throw new CertificateException("not a CA certificate");
        return cas.toArray(new X509Certificate[0]);
    }

    private static X509Certificate read(CertificateFactory f, byte[] data) throws CertificateException {
        Certificate c = f.generateCertificate(new ByteArrayInputStream(data));
        if (!(c instanceof X509Certificate)) throw new CertificateException("no certificate found");
        return (X509Certificate) c;
    }

    /** Lee la primera clave privada de un archivo PKCS#12 (.p12 / .pfx). */
    static Client parsePkcs12(byte[] data, char[] password) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(new ByteArrayInputStream(data), password);
        for (Enumeration<String> e = ks.aliases(); e.hasMoreElements(); ) {
            String alias = e.nextElement();
            if (!ks.isKeyEntry(alias)) continue;
            Certificate[] raw = ks.getCertificateChain(alias);
            if (raw == null || raw.length == 0) continue;
            X509Certificate[] chain = new X509Certificate[raw.length];
            for (int i = 0; i < raw.length; i++) chain[i] = (X509Certificate) raw[i];
            return new Client((PrivateKey) ks.getKey(alias, password), chain);
        }
        throw new GeneralSecurityException("no private key in file");
    }

    /** Nombre corto (CN) para mostrar en pantalla. */
    static String displayName(X509Certificate c) {
        String dn = c.getSubjectX500Principal().getName();
        for (String part : dn.split("(?<!\\\\),")) {
            if (part.startsWith("CN=")) return part.substring(3);
        }
        return dn;
    }
}

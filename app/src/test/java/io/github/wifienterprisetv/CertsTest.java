package io.github.wifienterprisetv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.CertificateException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Los certificados se generan con keytool en cada ejecución: no hay claves en el repositorio. */
public class CertsTest {
    @ClassRule
    public static final TemporaryFolder DIR = new TemporaryFolder();
    private static byte[] caPem, caDer, leafPem, p12;

    @BeforeClass
    public static void generate() throws Exception {
        create("ca.p12", "CN=Test CA,O=Casa", "-ext", "bc:c");
        create("user.p12", "CN=alumno");
        caPem = export("ca.p12", "ca.pem", "-rfc");
        caDer = export("ca.p12", "ca.der");
        leafPem = export("user.p12", "user.pem", "-rfc");
        p12 = Files.readAllBytes(file("user.p12").toPath());
    }

    private static File file(String name) {
        return new File(DIR.getRoot(), name);
    }

    private static void create(String store, String dn, String... extra) throws Exception {
        List<String> args = new ArrayList<>(Arrays.asList("-genkeypair", "-keyalg", "RSA", "-keysize", "2048",
                "-alias", "k", "-storetype", "PKCS12", "-storepass", "secreto", "-dname", dn,
                "-keystore", file(store).getPath()));
        args.addAll(Arrays.asList(extra));
        keytool(args);
    }

    private static byte[] export(String store, String out, String... extra) throws Exception {
        List<String> args = new ArrayList<>(Arrays.asList("-exportcert", "-alias", "k", "-storepass", "secreto",
                "-keystore", file(store).getPath(), "-file", file(out).getPath()));
        args.addAll(Arrays.asList(extra));
        keytool(args);
        return Files.readAllBytes(file(out).toPath());
    }

    private static void keytool(List<String> args) throws Exception {
        args.add(0, new File(System.getProperty("java.home"), "bin/keytool").getPath());
        assertEquals(0, new ProcessBuilder(args).inheritIO().start().waitFor());
    }

    @Test
    public void readsPemAndDer() throws Exception {
        assertEquals("Test CA", Certs.displayName(Certs.parseCa(caPem)[0]));
        assertEquals("Test CA", Certs.displayName(Certs.parseCa(caDer)[0]));
    }

    @Test
    public void readsBundleWithTextAndSkipsLeaf() throws Exception {
        String ca = new String(caPem, StandardCharsets.US_ASCII);
        String bundle = "Bag Attributes\n  x: y\n" + ca + "texto\n"
                + new String(leafPem, StandardCharsets.US_ASCII) + ca;
        assertEquals(2, Certs.parseCa(bundle.getBytes(StandardCharsets.US_ASCII)).length);
    }

    @Test
    public void rejectsLeafGarbageAndTruncated() {
        for (byte[] bad : new byte[][]{leafPem, {1, 2, 3}, {}, Arrays.copyOf(caPem, 200)}) {
            assertThrows(CertificateException.class, () -> Certs.parseCa(bad));
        }
    }

    @Test
    public void readsPkcs12() throws Exception {
        Certs.Client c = Certs.parsePkcs12(p12, "secreto".toCharArray());
        assertNotNull(c.key);
        assertEquals("alumno", Certs.displayName(c.chain[0]));
    }

    @Test
    public void rejectsWrongPkcs12Password() {
        assertThrows(java.io.IOException.class, () -> Certs.parsePkcs12(p12, "otra".toCharArray()));
    }
}

package io.github.wifienterprisetv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.security.cert.X509Certificate;

public class EnterpriseNetworkTest {
    private static EnterpriseNetwork valid() {
        EnterpriseNetwork n = new EnterpriseNetwork();
        n.ssid = "Casa";
        n.identity = "tv";
        n.password = "x";
        return n;
    }

    @Test
    public void acceptsCompleteForm() {
        assertEquals(0, valid().validate());
    }

    @Test
    public void rejectsEmptyPassword() {
        EnterpriseNetwork n = valid();
        n.password = "";
        assertEquals(R.string.err_no_password, n.validate());
    }

    @Test
    public void tlsNeedsCertificateInsteadOfPassword() {
        EnterpriseNetwork n = valid();
        n.password = "";
        n.eap = EnterpriseNetwork.TLS;
        assertEquals(R.string.err_no_client_cert, n.validate());
        n.client = new Certs.Client(null, new X509Certificate[0]);
        assertEquals(0, n.validate());
    }

    @Test
    public void domainNeedsCa() {
        EnterpriseNetwork n = valid();
        n.domain = "radius.example.org";
        assertEquals(R.string.err_domain_without_ca, n.validate());
    }

    @Test
    public void peapDoesNotOfferPap() {
        for (int p : EnterpriseNetwork.phase2For(EnterpriseNetwork.PEAP)) {
            if (p == EnterpriseNetwork.P2_PAP) throw new AssertionError();
        }
    }
}

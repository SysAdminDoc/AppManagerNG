// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.crypto.ks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.pkcs.RSAPrivateKey;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.interfaces.DSAParams;
import java.security.interfaces.DSAPrivateKey;
import java.security.interfaces.DSAPublicKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.util.Base64;

public class KeyStoreUtilsTest {
    @Test
    public void getSupportedKeyFactoryAlgorithmAcceptsRsaAndEcAliases() throws Exception {
        assertEquals("RSA", KeyStoreUtils.getSupportedKeyFactoryAlgorithm("RSA"));
        assertEquals("EC", KeyStoreUtils.getSupportedKeyFactoryAlgorithm("EC"));
        assertEquals("EC", KeyStoreUtils.getSupportedKeyFactoryAlgorithm("ECDH"));
        assertEquals("EC", KeyStoreUtils.getSupportedKeyFactoryAlgorithm("ECDSA"));
    }

    @Test
    public void getSupportedKeyFactoryAlgorithmRejectsUnsupportedAlgorithm() {
        assertThrows(NoSuchAlgorithmException.class,
                () -> KeyStoreUtils.getSupportedKeyFactoryAlgorithm("DSA"));
    }

    @Test
    public void anOpenSslDsaKeyReadsBackAsTheSameKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("DSA");
        generator.initialize(1024);
        java.security.KeyPair pair = generator.generateKeyPair();
        DSAPrivateKey original = (DSAPrivateKey) pair.getPrivate();
        DSAParams params = original.getParams();
        // OpenSSL's traditional layout: SEQUENCE { version, p, q, g, y, x }
        byte[] der = new DERSequence(new ASN1Encodable[]{
                new ASN1Integer(0),
                new ASN1Integer(params.getP()),
                new ASN1Integer(params.getQ()),
                new ASN1Integer(params.getG()),
                new ASN1Integer(((DSAPublicKey) pair.getPublic()).getY()),
                new ASN1Integer(original.getX()),
        }).getEncoded();

        PrivateKey read = KeyStoreUtils.generatePrivateKey(pem("DSA PRIVATE KEY", der));

        DSAPrivateKey dsa = (DSAPrivateKey) read;
        assertEquals(original.getX(), dsa.getX());
        assertEquals(params.getP(), dsa.getParams().getP());
        assertEquals(params.getQ(), dsa.getParams().getQ());
        assertEquals(params.getG(), dsa.getParams().getG());
    }

    @Test
    public void anOpenSslRsaKeyReadsBackAsTheSameKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        RSAPrivateCrtKey original = (RSAPrivateCrtKey) generator.generateKeyPair().getPrivate();
        byte[] der = new RSAPrivateKey(original.getModulus(), original.getPublicExponent(),
                original.getPrivateExponent(), original.getPrimeP(), original.getPrimeQ(),
                original.getPrimeExponentP(), original.getPrimeExponentQ(),
                original.getCrtCoefficient()).getEncoded();

        RSAPrivateCrtKey read = (RSAPrivateCrtKey) KeyStoreUtils.generatePrivateKey(pem("RSA PRIVATE KEY", der));

        assertEquals(original.getModulus(), read.getModulus());
        assertEquals(original.getPrivateExponent(), read.getPrivateExponent());
        assertEquals(original.getCrtCoefficient(), read.getCrtCoefficient());
    }

    private static ByteArrayInputStream pem(String type, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        String text = "-----BEGIN " + type + "-----\n" + body + "\n-----END " + type + "-----\n";
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII));
    }
}

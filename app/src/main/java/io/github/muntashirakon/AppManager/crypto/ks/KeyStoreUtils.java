// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.crypto.ks;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.sun.misc.BASE64Decoder;
import android.sun.misc.BASE64Encoder;
import android.sun.security.provider.JavaKeyStoreProvider;
import android.sun.security.provider.X509Factory;
import android.sun.security.x509.AlgorithmId;
import android.sun.security.x509.CertificateAlgorithmId;
import android.sun.security.x509.CertificateExtensions;
import android.sun.security.x509.CertificateIssuerName;
import android.sun.security.x509.CertificateSerialNumber;
import android.sun.security.x509.CertificateSubjectName;
import android.sun.security.x509.CertificateValidity;
import android.sun.security.x509.CertificateVersion;
import android.sun.security.x509.CertificateX509Key;
import android.sun.security.x509.KeyIdentifier;
import android.sun.security.x509.PrivateKeyUsageExtension;
import android.sun.security.x509.SubjectKeyIdentifierExtension;
import android.sun.security.x509.X500Name;
import android.sun.security.x509.X509CertImpl;
import android.sun.security.x509.X509CertInfo;
import android.text.TextUtils;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.ASN1Integer;
import org.bouncycastle.asn1.ASN1Primitive;
import org.bouncycastle.asn1.ASN1Sequence;
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.crypto.ec.CustomNamedCurves;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jce.spec.ECParameterSpec;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.CharArrayWriter;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.security.InvalidKeyException;
import java.security.Key;
import java.security.KeyException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.DSAPrivateKeySpec;
import java.security.spec.KeySpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.List;

import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.io.IoUtils;

public class KeyStoreUtils {
    public static final String TAG = KeyStoreUtils.class.getSimpleName();

    /**
     * Must be kept in sync with {@link #TYPES}.
     */
    @IntDef({KeyType.JKS, KeyType.PKCS12, KeyType.BKS, KeyType.PK8})
    public @interface KeyType {
        int JKS = 0;
        int PKCS12 = 1;
        int BKS = 2;
        int PK8 = 3;
    }

    public static final String KEY_STORE_TYPE_JKS = "JKS";
    public static final String KEY_STORE_TYPE_PKCS12 = "PKCS12";
    public static final String KEY_STORE_TYPE_BKS = "BKS";

    private static final String[] TYPES = {KEY_STORE_TYPE_JKS, KEY_STORE_TYPE_PKCS12, KEY_STORE_TYPE_BKS};

    @NonNull
    public static ArrayList<String> listAliases(@NonNull Context context,
                                                @NonNull Uri ksUri,
                                                @KeyType int ksType,
                                                @Nullable char[] ksPass)
            throws IOException, GeneralSecurityException {
        return Collections.list(loadUntrustedKeyStore(context, ksUri, ksType, ksPass).aliases());
    }

    @NonNull
    public static KeyPair getKeyPair(@NonNull Context context, @NonNull Uri ksUri, @KeyType int ksType,
                                     @Nullable String ksAlias, @Nullable char[] ksPass,
                                     @Nullable char[] aliasPass)
            throws GeneralSecurityException, IOException {
        final KeyStore ks = loadUntrustedKeyStore(context, ksUri, ksType, ksPass);
        if (TextUtils.isEmpty(ksAlias)) {
            ksAlias = ks.aliases().nextElement();
        }
        Key key = ks.getKey(ksAlias, aliasPass);
        if (key instanceof PrivateKey) {
            X509Certificate cert = (X509Certificate) ks.getCertificate(ksAlias);
            return new KeyPair((PrivateKey) key, cert);
        }
        throw new KeyStoreException("The provided alias " + ksAlias + " does not exist.");
    }

    @NonNull
    private static KeyStore loadUntrustedKeyStore(@NonNull Context context, @NonNull Uri ksUri,
                                                  @KeyType int ksType, @Nullable char[] ksPass)
            throws IOException, GeneralSecurityException {
        String keyType = TYPES[ksType];
        Log.d(TAG, "Loading keystore %s", keyType);
        try (InputStream is = context.getContentResolver().openInputStream(ksUri)) {
            if (is == null) throw new FileNotFoundException(ksUri + " does not exist.");
            return KeyStoreImportPolicy.load(is, keyType, getKeyStoreProvider(keyType), ksPass);
        }
    }

    @WorkerThread
    @NonNull
    public static KeyPair getKeyPair(@NonNull Context context, @NonNull Uri keyPath, @NonNull Uri certPath)
            throws GeneralSecurityException, IOException {
        ContentResolver cr = context.getContentResolver();
        PKCS8EncodedKeySpec spec;
        PrivateKey privateKey;
        X509Certificate cert;
        try (InputStream pk = cr.openInputStream(keyPath)) {
            if (pk == null) throw new FileNotFoundException(keyPath + " does not exist.");
            byte[] data = KeyStoreImportPolicy.readBounded(pk, KeyStoreImportPolicy.MAX_PKCS8_KEY_BYTES,
                    "PKCS #8 private key");
            spec = new PKCS8EncodedKeySpec(data);
        }
        try (InputStream cer = cr.openInputStream(certPath)) {
            if (cer == null) throw new FileNotFoundException(certPath + " does not exist.");
            byte[] certBytes = KeyStoreImportPolicy.readBounded(cer, KeyStoreImportPolicy.MAX_CERT_BYTES,
                    "Certificate");
            cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(certBytes));
            if (cert == null) {
                throw new CertificateException("Could not parse X.509 certificate.");
            }
            privateKey = KeyFactory.getInstance(getSupportedKeyFactoryAlgorithm(
                    cert.getPublicKey().getAlgorithm())).generatePrivate(spec);
        }
        return new KeyPair(privateKey, cert);
    }

    @NonNull
    @VisibleForTesting
    static String getSupportedKeyFactoryAlgorithm(@NonNull String certificateKeyAlgorithm)
            throws NoSuchAlgorithmException {
        switch (certificateKeyAlgorithm.toUpperCase(Locale.ROOT)) {
            case "RSA":
                return "RSA";
            case "EC":
            case "ECDH":
            case "ECDSA":
                return "EC";
            default:
                throw new NoSuchAlgorithmException("Unsupported key algorithm: " + certificateKeyAlgorithm);
        }
    }

    @NonNull
    public static KeyPair generateRSAKeyPair(@NonNull String formattedSubject, int keySize, long expiryDate)
            throws GeneralSecurityException, IOException {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(keySize, new SecureRandom());
        java.security.KeyPair generateKeyPair = keyPairGenerator.generateKeyPair();
        PublicKey publicKey = generateKeyPair.getPublic();
        PrivateKey privateKey = generateKeyPair.getPrivate();
        return new KeyPair(privateKey, generateRSACert(privateKey, publicKey, formattedSubject, expiryDate));
    }

    @NonNull
    private static Provider getKeyStoreProvider(String keyStoreType) {
        switch (keyStoreType) {
            default:
            case KEY_STORE_TYPE_JKS:
                return new JavaKeyStoreProvider();
            case KEY_STORE_TYPE_PKCS12:
            case KEY_STORE_TYPE_BKS:
                return new BouncyCastleProvider();
        }
    }

    @NonNull
    public static KeyPair generateECCKeyPair(@NonNull String formattedSubject, long expiryDate)
            throws GeneralSecurityException, OperatorCreationException {
        X9ECParameters curve25519 = CustomNamedCurves.getByName("curve25519");
        ECParameterSpec parameterSpec = new ECParameterSpec(curve25519.getCurve(), curve25519.getG(), curve25519.getN(), curve25519.getH());
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("ECDH", new BouncyCastleProvider());
        keyPairGenerator.initialize(parameterSpec, new SecureRandom());
        java.security.KeyPair generateKeyPair = keyPairGenerator.generateKeyPair();
        PublicKey publicKey = generateKeyPair.getPublic();
        PrivateKey privateKey = generateKeyPair.getPrivate();
        return new KeyPair(privateKey, generateECDSACert(privateKey, publicKey, formattedSubject, expiryDate));
    }

    /**
     * Read a PKCS #8, Base64-encrypted file as a Key instance. This is similar to
     * {@link CertificateFactory#generateCertificate(InputStream)} except that it generates a private key.
     */
    public static PrivateKey generatePrivateKey(InputStream inputStream) throws IOException, GeneralSecurityException {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(inputStream))) {
            String line;
            boolean readingKey = false;
            boolean pkcs8Format = false;
            boolean rsaFormat = false;
            boolean dsaFormat = false;
            CharArrayWriter base64EncodedKey = new CharArrayWriter();
            while ((line = in.readLine()) != null) {
                line = line.trim();
                if (readingKey) {
                    switch (line) {
                        case RSA_END_HEADER:
                        case DSA_END_HEADER:
                        case PKCS8_END_HEADER:
                            readingKey = false;
                            break;
                        default:
                            base64EncodedKey.write(line);
                            break;
                    }
                } else {
                    switch (line) {
                        case RSA_BEGIN_HEADER:
                            readingKey = true;
                            rsaFormat = true;
                            break;
                        case DSA_BEGIN_HEADER:
                            readingKey = true;
                            dsaFormat = true;
                            break;
                        case PKCS8_BEGIN_HEADER:
                            readingKey = true;
                            pkcs8Format = true;
                            break;
                    }
                }
            }
            if (base64EncodedKey.size() == 0) {
                throw new IOException("Stream does not contain an unencrypted private key.");
            }

            // Convert char[] → byte[] via ASCII without creating a String, so we can zero it.
            char[] chars = base64EncodedKey.toCharArray();
            ByteBuffer bb = StandardCharsets.US_ASCII.encode(CharBuffer.wrap(chars));
            byte[] base64Bytes = new byte[bb.limit()];
            bb.get(base64Bytes);
            Arrays.fill(chars, '\0');

            BASE64Decoder decoder = new BASE64Decoder();
            byte[] bytes = decoder.decodeBuffer(new ByteArrayInputStream(base64Bytes));
            Arrays.fill(base64Bytes, (byte) 0);

            KeyFactory kf;
            KeySpec spec;
            if (pkcs8Format) {
                kf = KeyFactory.getInstance("RSA");
                spec = new PKCS8EncodedKeySpec(bytes);
            } else if (rsaFormat) {
                // PKCS#1 format
                kf = KeyFactory.getInstance("RSA");
                List<BigInteger> rsaIntegers = new ArrayList<>();
                ASN1Parse(bytes, rsaIntegers);
                if (rsaIntegers.size() < 9) {
                    throw new InvalidKeyException("Stream does not appear to be a properly formatted RSA key.");
                }
                BigInteger publicExponent = rsaIntegers.get(2);
                BigInteger privateExponent = rsaIntegers.get(3);
                BigInteger modulus = rsaIntegers.get(1);
                BigInteger primeP = rsaIntegers.get(4);
                BigInteger primeQ = rsaIntegers.get(5);
                BigInteger primeExponentP = rsaIntegers.get(6);
                BigInteger primeExponentQ = rsaIntegers.get(7);
                BigInteger crtCoefficient = rsaIntegers.get(8);
                //spec = new RSAPrivateKeySpec(modulus, privateExponent);
                spec = new RSAPrivateCrtKeySpec(modulus, publicExponent, privateExponent,
                        primeP, primeQ, primeExponentP, primeExponentQ, crtCoefficient);
            } else if (dsaFormat) {
                kf = KeyFactory.getInstance("DSA");
                List<BigInteger> dsaIntegers = new ArrayList<>();
                ASN1Parse(bytes, dsaIntegers);
                if (dsaIntegers.size() < 6) {
                    throw new InvalidKeyException("Stream does not appear to be a properly formatted DSA key");
                }
                // OpenSSL's DSAPrivateKey: SEQUENCE { version, p, q, g, y (public), x (private) }
                BigInteger P = dsaIntegers.get(1);
                BigInteger Q = dsaIntegers.get(2);
                BigInteger G = dsaIntegers.get(3);
                BigInteger privateKeyX = dsaIntegers.get(5);
                spec = new DSAPrivateKeySpec(privateKeyX, P, Q, G);
            } else {
                throw new NoSuchAlgorithmException("Couldn't find any suitable algorithm");
            }
            PrivateKey privateKey = kf.generatePrivate(spec);
            Arrays.fill(bytes, (byte) 0);
            return privateKey;
        }
    }

    public static byte[] getPemCertificate(@NonNull Certificate certificate)
            throws CertificateEncodingException, IOException {
        BASE64Encoder encoder = new BASE64Encoder();
        try (ByteArrayOutputStream os = new ByteArrayOutputStream(X509Factory.BEGIN_CERT.length() +
                X509Factory.BEGIN_CERT.length() + certificate.getEncoded().length + 2)) {
            os.write(X509Factory.BEGIN_CERT.getBytes(StandardCharsets.UTF_8));
            os.write('\n');
            encoder.encode(certificate.getEncoded(), os);
            os.write('\n');
            os.write(X509Factory.END_CERT.getBytes(StandardCharsets.UTF_8));
            return os.toByteArray();
        }
    }

    private static final String RSA_BEGIN_HEADER = "-----BEGIN RSA PRIVATE KEY-----";
    private static final String RSA_END_HEADER = "-----END RSA PRIVATE KEY-----";
    private static final String PKCS8_BEGIN_HEADER = "-----BEGIN PRIVATE KEY-----";
    private static final String PKCS8_END_HEADER = "-----END PRIVATE KEY-----";
    private static final String DSA_BEGIN_HEADER = "-----BEGIN DSA PRIVATE KEY-----";
    private static final String DSA_END_HEADER = "-----END DSA PRIVATE KEY-----";

    /**
     * Bare-bones ASN.1 parser that can only deal with a structure that contains integers
     * (as I expect for the RSA private key format given in PKCS #1 and RFC 3447).
     *
     * @param b        the bytes to be parsed as ASN.1 DER
     * @param integers an output array to which all integers encountered during the parse
     *                 will be appended in the order they're encountered.  It's up to the caller to determine
     *                 which is which.
     */
    private static final int MAX_ASN1_DEPTH = 4;

    private static void ASN1Parse(@NonNull byte[] b, List<BigInteger> integers) throws KeyException {
        try (ASN1InputStream asn1In = new ASN1InputStream(b)) {
            ASN1Primitive obj;
            while ((obj = asn1In.readObject()) != null) {
                collectAsn1Integers(obj, integers, 0);
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new InvalidKeyException("Malformed ASN.1 private key structure", e);
        }
    }

    private static void collectAsn1Integers(@NonNull ASN1Primitive obj, @NonNull List<BigInteger> integers, int depth)
            throws KeyException {
        if (depth > MAX_ASN1_DEPTH) {
            throw new InvalidKeyException("ASN.1 nesting depth exceeded");
        }
        if (obj instanceof ASN1Sequence) {
            ASN1Sequence seq = (ASN1Sequence) obj;
            for (ASN1Encodable element : seq) {
                collectAsn1Integers(element.toASN1Primitive(), integers, depth + 1);
            }
        } else if (obj instanceof ASN1Integer) {
            integers.add(((ASN1Integer) obj).getValue());
        } else {
            throw new KeyException("Unsupported ASN.1 type " + obj.getClass().getSimpleName()
                    + " encountered. Is this a valid key?");
        }
    }

    private static X509Certificate generateECDSACert(@NonNull PrivateKey privateKey, @NonNull PublicKey publicKey,
                                                     @NonNull String formattedSubject, long expiryDate)
            throws OperatorCreationException, CertificateException {
        Date notBefore = new Date();
        Date notAfter = new Date(expiryDate);
        org.bouncycastle.asn1.x500.X500Name x500Name = new org.bouncycastle.asn1.x500.X500Name(formattedSubject);
        JcaContentSignerBuilder signerBuilder = new JcaContentSignerBuilder("SHA512withECDSA");
        signerBuilder.setProvider(new BouncyCastleProvider());
        SubjectPublicKeyInfo spki = SubjectPublicKeyInfo.getInstance(publicKey.getEncoded());
        X509v3CertificateBuilder v3CertGen = new X509v3CertificateBuilder(x500Name,
                BigInteger.valueOf(new SecureRandom().nextInt() & Integer.MAX_VALUE), notBefore, notAfter, x500Name, spki);
        return new JcaX509CertificateConverter().getCertificate(v3CertGen.build(signerBuilder.build(privateKey)));
    }

    @NonNull
    private static X509Certificate generateRSACert(@NonNull PrivateKey privateKey, @NonNull PublicKey publicKey,
                                                   @NonNull String formattedSubject, long expiryDate)
            throws GeneralSecurityException, IOException {
        String algorithmName = "SHA512withRSA";
        CertificateExtensions certificateExtensions = new CertificateExtensions();
        certificateExtensions.set(SubjectKeyIdentifierExtension.NAME, new SubjectKeyIdentifierExtension(
                new KeyIdentifier(publicKey).getIdentifier()));
        X500Name x500Name = new X500Name(formattedSubject);
        Date notBefore = new Date();
        Date notAfter = new Date(expiryDate);
        certificateExtensions.set(PrivateKeyUsageExtension.NAME, new PrivateKeyUsageExtension(notBefore, notAfter));
        CertificateValidity certificateValidity = new CertificateValidity(notBefore, notAfter);
        X509CertInfo x509CertInfo = new X509CertInfo();
        x509CertInfo.set(X509CertInfo.VERSION, new CertificateVersion(CertificateVersion.V3));
        x509CertInfo.set(X509CertInfo.SERIAL_NUMBER, new CertificateSerialNumber(new SecureRandom().nextInt() & Integer.MAX_VALUE));
        x509CertInfo.set(X509CertInfo.ALGORITHM_ID, new CertificateAlgorithmId(AlgorithmId.get(algorithmName)));
        x509CertInfo.set(X509CertInfo.SUBJECT, new CertificateSubjectName(x500Name));
        x509CertInfo.set(X509CertInfo.KEY, new CertificateX509Key(publicKey));
        x509CertInfo.set(X509CertInfo.VALIDITY, certificateValidity);
        x509CertInfo.set(X509CertInfo.ISSUER, new CertificateIssuerName(x500Name));
        x509CertInfo.set(X509CertInfo.EXTENSIONS, certificateExtensions);
        X509CertImpl x509CertImpl = new X509CertImpl(x509CertInfo);
        x509CertImpl.sign(privateKey, algorithmName);
        return x509CertImpl;
    }
}

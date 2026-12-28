import com.android.apksig.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;

/** Signs the APK with the key that stays on this Mac, then checks the result as a phone would. Arguments: keystore, password file, in, out. */
public final class Sign {
    public static void main(String[] a) throws Exception {
        char[] pass = Files.readString(Path.of(a[1])).trim().toCharArray();
        KeyStore k = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(a[0])) { k.load(in, pass); }
        X509Certificate cert = (X509Certificate) k.getCertificate("watch");
        var signer = new ApkSigner.SignerConfig.Builder("watch", (PrivateKey) k.getKey("watch", pass), List.of(cert)).build();
        new ApkSigner.Builder(List.of(signer)).setInputApk(new File(a[2])).setOutputApk(new File(a[3])).setMinSdkVersion(28).build().sign();
        var r = new ApkVerifier.Builder(new File(a[3])).setMinCheckedPlatformVersion(28).build().verify();
        if (!r.isVerified()) { System.err.println("signature check failed: " + r.getAllErrors()); System.exit(1); }
        System.out.println("signature checked, certificate " + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded())));
    }
}

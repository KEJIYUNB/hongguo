package xyz.kejiyu.hongguo.standalone;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;

public final class SignatureForge {
    private static final String OFFICIAL =
        "MIIDQzCCAiugAwIBAgIEBw0StTANBgkqhkiG9w0BAQsFADBRMQswCQYDVQQGEwI4NjELMAkGA1UECBMCZ2QxCzAJBgNVBAcTAnN6MQswCQYDVQ" +
        "QKEwJmcTELMAkGA1UECxMCZnExDjAMBgNVBAMTBW5vdmVsMCAXDTIyMDYxNTA1Mjc0OVoYDzIxNDcwNTE2MDUyNzQ5WjBRMQswCQYDVQQGEwI4" +
        "NjELMAkGA1UECBMCZ2QxCzAJBgNVBAcTAnN6MQswCQYDVQQKEwJmcTELMAkGA1UECxMCZnExDjAMBgNVBAMTBW5vdmVsMIIBIjANBgkqhkiG9w" +
        "0BAQEFAAOCAQ8AMIIBCgKCAQEAuB1/uxDh/YLg6a0ebBuelHUpv29c0hOxTx26uEqpx3zVdp4qb3i0V4UPOQhrZEwxW/HYv+03fJik7al019Y9" +
        "jbtjefpHPdichIYfGz/AUUINkzYgP/3zok0wLpLxantgslv/skYhq/QPH86ZoGKagIlzWU3wtyiTyFaZOdU/9Xt9AEgeglR5YXp1ofsQnMoQxn" +
        "ar2ri/++VXJQACjxobryWKz2zYmQnqgR4klQXc0tlz7KkkOmX18GAMhIXVHzySB31o4nm+QGo3sZv7np52ACcEZg6zjT0hx9cfBxwHm+YNB9np" +
        "zPcnE+w/YwRDFefRwOWFGE8RIB+9lth9fB58nQIDAQABoyEwHzAdBgNVHQ4EFgQUUz9p4bQzfOciFlgs6PYFMu1UU3swDQYJKoZIhvcNAQELBQ" +
        "ADggEBAIwwnLAY2vZI8udQ98Si4YrDUAYV6QoarYU/BynSEm1Mg/0zlyHDlsDz6Esdojn28RmMlruNSxAfFd0GyMQ78LicIl8l9wN+iNxmOAK9" +
        "YodJRYQHLc6KXntrCFJsfzLdbUg27JXKEui+rC69tuwXuyJmXDVwq3zD0yY0kdbZVV9X4R9IiIgD/kAp7I6hnqDEPWRxlI/WgiIA2vhvJbRNrE" +
        "S4vmrh9cXnSfM1WTRB1gwOdS3HQqInYZrdQMuHMj+55Yhfkggjvik6QbqYMOKE/gqtt/DFzZYdLNHYcIDLYhItGU/qfoCx7vKHUsI64/FNx/dB" +
        "gyeWKMu2ln4NgsOis0k=";

    private static volatile Signature[] cached;
    private static volatile Signature[] own;

    private SignatureForge() {
    }

    static void prepare(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 64);
            own = info == null ? null : info.signatures;
        } catch (Throwable ignored) {
        }
    }

    public static Signature[] official() {
        Signature[] value = cached;
        if (value == null) {
            synchronized (SignatureForge.class) {
                value = cached;
                if (value == null) {
                    try {
                        value = new Signature[]{new Signature(android.util.Base64.decode(OFFICIAL, android.util.Base64.DEFAULT))};
                    } catch (Throwable failure) {
                        return null;
                    }
                    cached = value;
                }
            }
        }
        return value;
    }

    private static boolean sameSignature(Signature left, Signature right) {
        return left == right || (left != null && right != null && java.util.Arrays.equals(left.toByteArray(), right.toByteArray()));
    }

    private static boolean ownSignature(Signature[] value) {
        Signature[] mine = own;
        if (mine == null || mine.length == 0 || value == null || value.length != mine.length) return false;
        for (int index = 0; index < mine.length; index++) {
            if (!sameSignature(mine[index], value[index])) return false;
        }
        return true;
    }

    private static boolean targeted(String packageName) {
        return "com.phoenix.read".equals(packageName) || "com.phoenix.read.oversea.gp".equals(packageName);
    }

    public static Signature[] signatures(PackageInfo info) {
        if (info == null) return null;
        if (targeted(info.packageName)) return official();
        return info.signatures;
    }

    public static Signature[] signers(SigningInfo info) {
        if (info == null) return null;
        Signature[] original = info.getApkContentsSigners();
        return ownSignature(original) ? official() : original;
    }

    public static Signature[] history(SigningInfo info) {
        if (info == null) return null;
        Signature[] original = info.getSigningCertificateHistory();
        return ownSignature(original) ? official() : original;
    }

    public static boolean multiple(SigningInfo info) {
        if (info == null) return false;
        return ownSignature(info.getApkContentsSigners()) ? false : info.hasMultipleSigners();
    }
}

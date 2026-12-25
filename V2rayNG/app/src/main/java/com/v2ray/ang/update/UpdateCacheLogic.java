package com.v2ray.ang.update;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/** Pure cache-package checks for self-update (desktop-testable). */
public final class UpdateCacheLogic {
    private UpdateCacheLogic() {}

    public static String fileNameFromUrl(String url) {
        if (url == null) return "update.apk";
        String clean = url;
        int q = clean.indexOf('?');
        if (q >= 0) clean = clean.substring(0, q);
        int slash = clean.lastIndexOf('/');
        String name = slash >= 0 ? clean.substring(slash + 1) : clean;
        if (!name.endsWith(".apk") || name.length() <= 4) return "update.apk";
        return name;
    }

    public static String sha256(File file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new FileInputStream(file);
        try {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : md.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    /** True only when the cached APK exists and exactly matches the manifest. */
    public static boolean isValidCachedApk(File file, String expectedSha256) {
        if (file == null || expectedSha256 == null) return false;
        String expected = expectedSha256.trim().toLowerCase();
        if (expected.length() != 64 || !file.isFile() || file.length() <= 0) {
            return false;
        }
        try {
            return expected.equals(sha256(file));
        } catch (Throwable e) {
            return false;
        }
    }
}

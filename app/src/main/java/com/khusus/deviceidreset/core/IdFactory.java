package com.khusus.deviceidreset.core;

import java.security.MessageDigest;
import java.util.Locale;
import java.util.Random;

/**
 * Deterministic-but-random identifier factory.
 *
 * Generates structurally valid replacements for the common Android device
 * identifiers. Values look plausible to apps and services while being fully
 * independent of the originals, and every call returns a fresh value.
 */
public final class IdFactory {

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final Random RNG = new Random();

    private IdFactory() {
    }

    /** 16-char lowercase hex, the native format of Settings.Secure.ANDROID_ID. */
    public static String androidId() {
        return hex(16);
    }

    /** A random, locally administered, unicast MAC address. */
    public static String macAddress() {
        int b0 = (RNG.nextInt(64) << 2) | 0x02; // locally administered, unicast
        int b1 = RNG.nextInt(256);
        StringBuilder sb = new StringBuilder(17);
        sb.append(hex2(b0)).append(':').append(hex2(b1));
        for (int i = 0; i < 4; i++) {
            sb.append(':').append(hex2(RNG.nextInt(256)));
        }
        return sb.toString();
    }

    /**
     * MAC-style but dash separated, used by some builds for Wi-Fi/Bluetooth.
     */
    public static String macAddressDashed() {
        return macAddress().replace(':', '-');
    }

    /**
     * 15-digit IMEI with a valid Luhn check digit so the value passes basic
     * format validation.
     */
    public static String imei() {
        int[] digits = new int[15];
        digits[0] = 3; // typical mobile equipment TAC prefix
        digits[1] = 5;
        digits[2] = 3;
        digits[3] = 1;
        for (int i = 4; i < 14; i++) {
            digits[i] = RNG.nextInt(10);
        }
        digits[14] = luhnCheckDigit(digits, 14);
        StringBuilder sb = new StringBuilder(15);
        for (int d : digits) {
            sb.append(d);
        }
        return sb.toString();
    }

    /** 16-char hex GSF / Google Services Framework id (full 64-bit space). */
    public static String gsfId() {
        return hex(16);
    }

    /**
     * Full 16-hex-digit Android advertising id, unnamed UUID style used by
     * Settings.Secure "advertising_id".
     */
    public static String advertisingId() {
        return uuid();
    }

    public static String uuid() {
        byte[] bytes = new byte[16];
        RNG.nextBytes(bytes);
        String hex = toHex(bytes);
        return hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-"
                + hex.substring(12, 16) + "-" + hex.substring(16, 20) + "-"
                + hex.substring(20, 32);
    }

    /** Random alphanumeric serial number (Build.SERIAL style). */
    public static String serial() {
        final String alphabet = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ";
        int len = 12;
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(alphabet.charAt(RNG.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    /** Random boot id in the "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" form. */
    public static String bootId() {
        return uuid();
    }

    /** Lowercase hex string of {@code n} characters. */
    public static String hex(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(HEX[RNG.nextInt(HEX.length)]);
        }
        return sb.toString();
    }

    public static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes("UTF-8"));
            return toHex(digest);
        } catch (Throwable t) {
            return hex(64);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
        }
        return sb.toString();
    }

    private static String hex2(int value) {
        return String.format(Locale.US, "%02x", value & 0xFF);
    }

    private static int luhnCheckDigit(int[] digits, int length) {
        int sum = 0;
        boolean alternate = true;
        for (int i = length - 1; i >= 0; i--) {
            int n = digits[i];
            if (alternate) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            alternate = !alternate;
        }
        return (10 - (sum % 10)) % 10;
    }
}

package com.kargo.storage;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

final class PasswordHash {
    static final int ITERATIONS = 600_000;
    private PasswordHash() {}
    static byte[] salt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return salt;
    }
    static byte[] derive(char[] password, byte[] salt, int iterations) {
        PBEKeySpec key = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(key).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new StorageException("Parola işleme hatası.", ex);
        } finally { key.clearPassword(); }
    }
    static boolean check(char[] password, byte[] salt, int iterations, byte[] expected) {
        byte[] actual = derive(password, salt, iterations);
        try { return MessageDigest.isEqual(actual, expected); }
        finally { Arrays.fill(actual, (byte) 0); }
    }
}

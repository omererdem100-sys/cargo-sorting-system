package com.kargo.storage;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

class PasswordHashTest {
    @Test void saltAndHashAndVerification() {
        byte[] salt=PasswordHash.salt(),other=PasswordHash.salt();
        assertEquals(16,salt.length);assertFalse(Arrays.equals(salt,other));
        char[] password="TestPassword-123".toCharArray();
        byte[] hash=PasswordHash.derive(password,salt,PasswordHash.ITERATIONS);
        try {
            assertEquals(32,hash.length);
            assertTrue(PasswordHash.check(password,salt,PasswordHash.ITERATIONS,hash));
            assertFalse(PasswordHash.check("WrongPassword-321".toCharArray(),salt,PasswordHash.ITERATIONS,hash));
        }finally{Arrays.fill(password,'\0');Arrays.fill(hash,(byte)0);}
    }
}

package com.jasyptview.core;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class JasyptCipherTest {
    private static final String PASSWORD = "jasyptview-test-password";

    @Test
    public void decryptsSampleValuesWithDefaultAlgorithm() {
        JasyptCipher cipher = new JasyptCipher(JasyptSettings.defaults(), PASSWORD);

        assertEquals("postgres", cipher.decrypt(
                "qsJcsdsrMbeyKWqhqQekIJc92BvzDERzXbejC6TKKhECUqWUia3vfGqRd9mCBaMm").plainText());
        assertEquals("change-me-please", cipher.decrypt(
                "4SZTL7AC/EplaEy+xY5ub3vmF82sao8fJuS+7eOa0/QhNSsvbPceiZiPwWEzEIfr7EatWIXRkQKftK/L/nUgDA==").plainText());
        assertEquals("redis-secret", cipher.decrypt(
                "JzmOQV8K/F6k+rk8Vd6EA2rLP3piO4LW1pJAN6jl2RYe0aXRz8zKC9CRFnFjNzax").plainText());
    }

    @Test
    public void roundTripsWithConfiguredAlgorithm() {
        JasyptCipher cipher = new JasyptCipher(JasyptSettings.defaults(), PASSWORD);
        String plain = "JasyptView round-trip 中文";
        String encrypted = cipher.encrypt(plain);

        DecryptResult result = cipher.decrypt(encrypted);
        assertTrue(result.success());
        assertEquals(plain, result.plainText());
        assertEquals(JasyptSettings.DEFAULT_ALGORITHM, result.algorithm());
    }

    @Test
    public void wrongPasswordFailsWithoutThrowing() {
        JasyptCipher cipher = new JasyptCipher(JasyptSettings.defaults(), "wrong-password");
        DecryptResult result = cipher.decrypt(
                "JzmOQV8K/F6k+rk8Vd6EA2rLP3piO4LW1pJAN6jl2RYe0aXRz8zKC9CRFnFjNzax");

        assertFalse(result.success());
        assertTrue(result.error() != null && !result.error().isBlank());
    }

    @Test
    public void fallsBackToCommonAlgorithm() {
        JasyptSettings legacy = JasyptSettings.of(
                "PBEWithMD5AndDES",
                1000,
                JasyptSettings.DEFAULT_SALT_GENERATOR,
                JasyptSettings.DEFAULT_IV_GENERATOR,
                "base64",
                "ENC(",
                ")",
                true
        );
        String encrypted = new JasyptCipher(legacy, PASSWORD).encrypt("legacy-value");

        DecryptResult result = new JasyptCipher(JasyptSettings.defaults(), PASSWORD).decrypt(encrypted);
        assertTrue(result.success());
        assertEquals("legacy-value", result.plainText());
        assertEquals("PBEWithMD5AndDES", result.algorithm());
    }
}

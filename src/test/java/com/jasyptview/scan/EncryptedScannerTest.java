package com.jasyptview.scan;

import com.jasyptview.core.JasyptSettings;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class EncryptedScannerTest {
    @Test
    public void scansYamlWithNestedPaths() {
        String yaml = """
                spring:
                  datasource:
                    username: ENC(qsJcsdsrMbeyKWqhqQekIJc92BvzDERzXbejC6TKKhECUqWUia3vfGqRd9mCBaMm)
                    password: "ENC(4SZTL7AC/EplaEy+xY5ub3vmF82sao8fJuS+7eOa0/QhNSsvbPceiZiPwWEzEIfr7EatWIXRkQKftK/L/nUgDA==)"
                  data:
                    redis:
                      password: ENC(JzmOQV8K/F6k+rk8Vd6EA2rLP3piO4LW1pJAN6jl2RYe0aXRz8zKC9CRFnFjNzax)
                """;

        List<EncryptedEntry> entries = EncryptedScanner.scan(
                yaml, "application-cloud.yml", "src/main/resources/application-cloud.yml",
                JasyptSettings.defaults()
        );

        assertEquals(3, entries.size());
        assertEquals("spring.datasource.username", entries.get(0).keyPath());
        assertEquals("spring.datasource.password", entries.get(1).keyPath());
        assertEquals("spring.data.redis.password", entries.get(2).keyPath());
        for (EncryptedEntry entry : entries) {
            assertEquals(
                    entry.cipherText(),
                    yaml.substring(entry.cipherStartOffset(), entry.cipherEndOffset())
            );
            assertEquals("ENC(" + entry.cipherText() + ")", entry.rawToken());
        }
    }

    @Test
    public void ignoresCommentsInYaml() {
        String yaml = """
                # disabled: ENC(AAA)
                spring:
                  redis:
                    password: ENC(BBB) # real value
                    other: plain # ENC(CCC)
                """;

        List<EncryptedEntry> entries = EncryptedScanner.scan(
                yaml, "application.yml", "application.yml", JasyptSettings.defaults()
        );

        assertEquals(1, entries.size());
        assertEquals("spring.redis.password", entries.get(0).keyPath());
        assertEquals("BBB", entries.get(0).cipherText());
    }

    @Test
    public void scansPropertiesAndSkipsComments() {
        String properties = """
                # jasypt.encryptor.password=ENC(AAA)
                ! ignored=ENC(CCC)
                jasypt.encryptor.password=secret
                db.password = ENC(BBB)
                db.url: jdbc:postgresql://localhost/db
                """;

        List<EncryptedEntry> entries = EncryptedScanner.scan(
                properties, "jasypt.properties", "jasypt.properties", JasyptSettings.defaults()
        );

        assertEquals(1, entries.size());
        assertEquals("db.password", entries.get(0).keyPath());
        assertEquals("BBB", entries.get(0).cipherText());
        assertEquals(4, entries.get(0).lineNumber());
    }

    @Test
    public void scansYamlSequences() {
        String yaml = """
                nng:
                  mqtt:
                    configs:
                      - runway: 1
                        password: ENC(AAA)
                      - runway: 2
                        password: ENC(BBB)
                """;

        List<EncryptedEntry> entries = EncryptedScanner.scan(
                yaml, "application.yml", "application.yml", JasyptSettings.defaults()
        );

        assertEquals(2, entries.size());
        assertEquals("nng.mqtt.configs[0].password", entries.get(0).keyPath());
        assertEquals("nng.mqtt.configs[1].password", entries.get(1).keyPath());
    }

    @Test
    public void supportsCustomPrefixAndSuffix() {
        String yaml = "secret: SEC[value-123]\n";
        List<EncryptedEntry> entries = EncryptedScanner.scan(
                yaml, "application.yml", "application.yml", "SEC[", "]"
        );

        assertEquals(1, entries.size());
        assertEquals("secret", entries.get(0).keyPath());
        assertEquals("value-123", entries.get(0).cipherText());
    }

    @Test
    public void doesNotMatchEmptyToken() {
        List<EncryptedEntry> entries = EncryptedScanner.scan(
                "a: ENC()\n", "application.yml", "application.yml", JasyptSettings.defaults()
        );
        assertTrue(entries.isEmpty());
    }

    @Test
    public void crlfTextYieldsDocumentOffsets() {
        String crlf = "spring:\r\n  datasource:\r\n    username: ENC(AAA)\r\n    password: ENC(BBB)\r\n";
        String document = crlf.replace("\r\n", "\n");

        List<EncryptedEntry> entries = EncryptedScanner.scan(
                crlf, "application.yml", "application.yml", JasyptSettings.defaults()
        );

        assertEquals(2, entries.size());
        for (EncryptedEntry entry : entries) {
            assertEquals(
                    entry.cipherText(),
                    document.substring(entry.cipherStartOffset(), entry.cipherEndOffset())
            );
            assertTrue(document.startsWith(
                    "ENC(" + entry.cipherText() + ")",
                    entry.cipherStartOffset() - 4
            ));
            assertEquals(')', document.charAt(entry.tokenEndOffset() - 1));
        }
    }
}

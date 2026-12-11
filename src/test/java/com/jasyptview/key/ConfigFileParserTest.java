package com.jasyptview.key;

import com.jasyptview.core.CryptoOverrides;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public class ConfigFileParserTest {
    @Test
    public void parsesNestedYamlJasyptConfiguration() {
        String yaml = """
                jasypt:
                  encryptor:
                    password: secret
                    algorithm: PBEWithMD5AndDES
                    key-obtention-iterations: 5000
                    property:
                      prefix: "SEC["
                      suffix: "]"
                """;

        Map<String, String> values = ConfigFileParser.parse("application.yml", yaml);
        CryptoOverrides overrides = ConfigFileParser.cryptoOverrides(values);

        assertEquals("secret", ConfigFileParser.password(values));
        assertEquals("PBEWithMD5AndDES", overrides.algorithm());
        assertEquals(Integer.valueOf(5000), overrides.keyObtentionIterations());
        assertEquals("SEC[", overrides.propertyPrefix());
        assertEquals("]", overrides.propertySuffix());
    }

    @Test
    public void parsesPropertiesWithCamelCaseKeys() {
        String properties = """
                jasypt.encryptor.password=secret
                jasypt.encryptor.algorithm=PBEWithMD5AndDES
                jasypt.encryptor.keyObtentionIterations=2000
                jasypt.encryptor.stringOutputType=hexadecimal
                """;

        Map<String, String> values = ConfigFileParser.parse("jasypt.properties", properties);
        CryptoOverrides overrides = ConfigFileParser.cryptoOverrides(values);

        assertEquals("secret", ConfigFileParser.password(values));
        assertEquals("PBEWithMD5AndDES", overrides.algorithm());
        assertEquals(Integer.valueOf(2000), overrides.keyObtentionIterations());
        assertEquals("hexadecimal", overrides.stringOutputType());
    }

    @Test
    public void parsesDotEnv() {
        String env = """
                # local secrets
                export JASYPT_ENCRYPTOR_PASSWORD="secret"
                JASYPT_ENCRYPTOR_ALGORITHM=PBEWithMD5AndDES
                """;

        Map<String, String> values = ConfigFileParser.parse(".env", env);
        assertEquals("secret", ConfigFileParser.password(values));
        assertEquals("PBEWithMD5AndDES", ConfigFileParser.cryptoOverrides(values).algorithm());
    }

    @Test
    public void plainKeyFileKeepsBase64Padding() throws Exception {
        Path file = Files.createTempFile("jasypt-key", ".txt");
        try {
            Files.writeString(file, "abc==\n", StandardCharsets.UTF_8);
            assertEquals("abc==", KeyFileParser.read(file).password());
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void resolvesPlaceholdersFromSystemProperties() {
        String property = "jasyptview.test." + System.nanoTime();
        System.setProperty(property, "resolved");
        try {
            assertEquals("resolved", PlaceholderResolver.resolve("${" + property + "}"));
            assertEquals("fallback", PlaceholderResolver.resolve("${missing.property:fallback}"));
        } finally {
            System.clearProperty(property);
        }
    }
}

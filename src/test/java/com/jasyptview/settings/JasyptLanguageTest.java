package com.jasyptview.settings;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.assertEquals;

public class JasyptLanguageTest {
    @Test
    public void followsIdeByDefault() {
        assertEquals(Locale.SIMPLIFIED_CHINESE,
                JasyptLanguage.FOLLOW_IDE.resolve(Locale.SIMPLIFIED_CHINESE));
        assertEquals(Locale.ENGLISH,
                JasyptLanguage.FOLLOW_IDE.resolve(Locale.ENGLISH));
    }

    @Test
    public void explicitLanguageOverridesIde() {
        assertEquals(Locale.ENGLISH,
                JasyptLanguage.ENGLISH.resolve(Locale.SIMPLIFIED_CHINESE));
        assertEquals(Locale.SIMPLIFIED_CHINESE,
                JasyptLanguage.CHINESE.resolve(Locale.ENGLISH));
    }

    @Test
    public void unknownPreferenceFallsBackToIde() {
        assertEquals(JasyptLanguage.FOLLOW_IDE, JasyptLanguage.fromId(null));
        assertEquals(JasyptLanguage.FOLLOW_IDE, JasyptLanguage.fromId("unknown"));
    }

    @Test
    public void idsRoundTrip() {
        for (JasyptLanguage language : JasyptLanguage.values()) {
            assertEquals(language, JasyptLanguage.fromId(language.id()));
        }
    }

    @Test
    public void newSettingsFollowTheIde() {
        assertEquals(JasyptLanguage.FOLLOW_IDE.id(), new JasyptGlobalSettings.State().language);
    }
}

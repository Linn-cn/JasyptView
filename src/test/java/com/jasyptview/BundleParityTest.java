package com.jasyptview;

import org.junit.Test;

import java.util.Locale;
import java.util.ResourceBundle;
import java.util.TreeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class BundleParityTest {
    private static final ResourceBundle.Control CONTROL = ResourceBundle.Control.getNoFallbackControl(
            ResourceBundle.Control.FORMAT_PROPERTIES);

    @Test
    public void englishAndChineseBundlesExposeTheSameKeys() {
        assertEquals(keys(Locale.ENGLISH), keys(Locale.SIMPLIFIED_CHINESE));
    }

    @Test
    public void englishBundleContainsNoChineseText() {
        ResourceBundle bundle = bundle(Locale.ENGLISH);
        for (String key : bundle.keySet()) {
            String value = bundle.getString(key);
            assertFalse(key + " -> " + value, value.codePoints().anyMatch(
                    codePoint -> Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN));
        }
    }

    private static TreeSet<String> keys(Locale locale) {
        return new TreeSet<>(bundle(locale).keySet());
    }

    private static ResourceBundle bundle(Locale locale) {
        return ResourceBundle.getBundle(
                "messages.JasyptViewBundle", locale, BundleParityTest.class.getClassLoader(), CONTROL);
    }
}

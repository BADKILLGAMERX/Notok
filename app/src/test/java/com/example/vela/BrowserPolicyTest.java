package com.example.vela;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BrowserPolicyTest {
    @Test
    public void upgradesExplicitHttpAndAcceptsHttps() {
        assertEquals("https://example.com/path", BrowserPolicy.addressToUrl("http://example.com/path"));
        assertEquals("https://example.com/path", BrowserPolicy.addressToUrl("https://example.com/path"));
    }

    @Test
    public void recognizesBareHostsAndSearchTerms() {
        assertEquals("https://example.com", BrowserPolicy.addressToUrl("example.com"));
        assertEquals("https://duckduckgo.com/?q=vale+privacy", BrowserPolicy.addressToUrl("vale privacy"));
        assertEquals(null, BrowserPolicy.addressToUrl("   "));
    }

    @Test
    public void trackerRulesMatchHostBoundaries() {
        assertTrue(TrackerBlocker.isBlockedHost("google-analytics.com"));
        assertTrue(TrackerBlocker.isBlockedHost("cdn.google-analytics.com"));
        assertFalse(TrackerBlocker.isBlockedHost("notgoogle-analytics.com"));
        assertFalse(TrackerBlocker.isBlockedHost("example.com"));
    }
}

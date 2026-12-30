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

    @Test
    public void pageInspectorAllowsSafeCssEdits() {
        assertTrue(DevToolsPolicy.isSafeCssProperty("background-color"));
        assertTrue(DevToolsPolicy.isSafeCssProperty("--vale-accent"));
        assertTrue(DevToolsPolicy.isSafeCssValue("#42e6c4"));
        assertTrue(DevToolsPolicy.isSafeCssValue("rgb(10, 20, 30)"));
    }

    @Test
    public void pageInspectorRejectsExecutableOrExternalCssValues() {
        assertFalse(DevToolsPolicy.isSafeCssProperty("color;display"));
        assertFalse(DevToolsPolicy.isSafeCssValue("url(https://example.com/track)"));
        assertFalse(DevToolsPolicy.isSafeCssValue("expression(alert(1))"));
        assertFalse(DevToolsPolicy.isSafeCssValue("javascript:alert(1)"));
        assertFalse(DevToolsPolicy.isSafeCssValue("red\nblue"));
    }

    @Test
    public void devtoolsCaptureRemovesCredentialsQueriesAndFragments() {
        assertEquals(
                "https://example.com/private/path",
                DevToolsPrivacyPolicy.redactUrl(
                        "https://user:secret@example.com/private/path?token=private#section"));
    }

    @Test
    public void devtoolsCaptureHidesNonWebAndInvalidSources() {
        assertEquals("data:[source hidden]", DevToolsPrivacyPolicy.redactUrl("data:text/html,secret"));
        assertEquals("[source hidden]", DevToolsPrivacyPolicy.redactUrl("not a url"));
    }
}

package com.tanguy.tabkiosk.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM tests of the pure validation logic (TD-001, partial). Run: ./gradlew :app:testReleaseUnitTest */
class PureLogicTest {

    // ---------------------------------------------------------------- FEAT-014

    private val list = listOf("ha.maison.lan", "*.example.com", "192.168.1.10:8123")

    @Test fun schemesStillFiltered() {
        assertFalse(UrlPolicy.isAllowed("ftp://ha.maison.lan/", list))
        assertFalse(UrlPolicy.isAllowed("javascript:alert(1)", emptyList()))
        assertTrue(UrlPolicy.isAllowed("file:///android_asset/local/status.html", list))
        assertTrue(UrlPolicy.isAllowed("about:blank", list))
    }

    @Test fun emptyWhitelistAllowsAllHttp() {
        assertTrue(UrlPolicy.isAllowed("https://anything.org/x", emptyList()))
    }

    @Test fun exactHost() {
        assertTrue(UrlPolicy.isAllowed("http://ha.maison.lan:8123/lovelace", list))
        assertTrue(UrlPolicy.isAllowed("http://HA.Maison.LAN/", list))
        assertFalse(UrlPolicy.isAllowed("http://evil.ha.maison.lan/", list))
        assertFalse(UrlPolicy.isAllowed("http://ha.maison.lan.evil.com/", list))
    }

    @Test fun wildcardIsSubdomainsOnly() {
        assertTrue(UrlPolicy.isAllowed("https://a.example.com/", list))
        assertTrue(UrlPolicy.isAllowed("https://a.b.example.com/", list))
        assertFalse(UrlPolicy.isAllowed("https://example.com/", list))
        assertFalse(UrlPolicy.isAllowed("https://notexample.com/", list))
    }

    @Test fun hostAndPort() {
        assertTrue(UrlPolicy.isAllowed("http://192.168.1.10:8123/", list))
        assertFalse(UrlPolicy.isAllowed("http://192.168.1.10/", list))
        assertFalse(UrlPolicy.isAllowed("http://192.168.1.10:8124/", list))
    }

    @Test fun userInfoDoesNotFoolHost() {
        assertFalse(UrlPolicy.isAllowed("http://ha.maison.lan@evil.com/", list))
    }

    @Test fun patternSyntax() {
        assertTrue(UrlPolicy.isValidPattern("*.example.com"))
        assertTrue(UrlPolicy.isValidPattern("192.168.1.10:8123"))
        assertFalse(UrlPolicy.isValidPattern("https://example.com"))
        assertFalse(UrlPolicy.isValidPattern("exa mple.com"))
    }

    // ---------------------------------------------------------------- FEAT-007

    @Test fun rangeSameDay() {
        assertTrue(SleepSchedule.inRange(12 * 60, 9 * 60, 18 * 60))
        assertFalse(SleepSchedule.inRange(18 * 60, 9 * 60, 18 * 60))
        assertFalse(SleepSchedule.inRange(8 * 60, 9 * 60, 18 * 60))
    }

    @Test fun rangeAcrossMidnight() {
        val start = 23 * 60
        val end = 7 * 60
        assertTrue(SleepSchedule.inRange(23 * 60, start, end))
        assertTrue(SleepSchedule.inRange(2 * 60, start, end))
        assertFalse(SleepSchedule.inRange(7 * 60, start, end))
        assertFalse(SleepSchedule.inRange(12 * 60, start, end))
    }

    @Test fun emptyRangeNeverSleeps() {
        assertFalse(SleepSchedule.inRange(600, 600, 600))
    }

    @Test fun timeParsing() {
        assertTrue(ConfigStore.isValidTime(""))
        assertTrue(ConfigStore.isValidTime("07:05"))
        assertFalse(ConfigStore.isValidTime("7:05"))
        assertFalse(ConfigStore.isValidTime("24:00"))
        assertEquals(23 * 60 + 59, ConfigStore.minutesOf("23:59"))
        assertNull(ConfigStore.minutesOf(""))
    }

    // ---------------------------------------------------------------- v0.2.0

    @Test fun deviceIdAndTopics() {
        assertTrue(ConfigStore.isValidDeviceId("tab-a1b2c3"))
        assertFalse(ConfigStore.isValidDeviceId(""))
        assertFalse(ConfigStore.isValidDeviceId("a/b"))
        assertFalse(ConfigStore.isValidDeviceId("a+b"))
        assertTrue(ConfigStore.isValidBaseTopic(""))
        assertTrue(ConfigStore.isValidBaseTopic("maison/salon/tab"))
        assertFalse(ConfigStore.isValidBaseTopic("maison/#"))
        assertFalse(ConfigStore.isValidBaseTopic("maison//tab"))
        assertFalse(ConfigStore.isValidBaseTopic("/maison"))
    }

    @Test fun ports() {
        assertFalse(ConfigStore.isValidPort(0))
        assertFalse(ConfigStore.isValidPort(1023))
        assertTrue(ConfigStore.isValidPort(8080))
        assertFalse(ConfigStore.isValidPort(99999))
    }

    @Test fun localPages() {
        assertEquals("status", LocalPages.normalize("status.html"))
        assertNull(LocalPages.normalize("../status"))
        assertNull(LocalPages.normalize("foo"))
    }

    // ---------------------------------------------------------------- FEAT-031

    @Test fun iconHrefRelativeResolved() {
        val html = """<head><link rel="icon" href="/static/icons/favicon.png"></head>"""
        assertEquals(
            "http://ha.maison.lan:8123/static/icons/favicon.png",
            Shortcuts.parseIconHref(html, "http://ha.maison.lan:8123/lovelace/0"),
        )
    }

    @Test fun iconHrefPrefersTouchIconAndSkipsSvg() {
        val html = """
            <link rel="shortcut icon" href='favicon.ico'>
            <link href="/icon.svg" rel="icon" type="image/svg+xml">
            <LINK REL="apple-touch-icon" HREF="https://cdn.example.com/touch.png">
        """
        assertEquals("https://cdn.example.com/touch.png", Shortcuts.parseIconHref(html, "https://example.com/a/b"))
        assertEquals(
            "https://example.com/a/favicon.ico",
            Shortcuts.parseIconHref(html.lines().take(3).joinToString("\n"), "https://example.com/a/b"),
        )
    }

    @Test fun iconHrefAbsentOrIgnored() {
        assertNull(Shortcuts.parseIconHref("<html><body>x</body></html>", "https://example.com/"))
        assertNull(Shortcuts.parseIconHref("""<link rel="mask-icon" href="/m.png">""", "https://example.com/"))
        assertNull(Shortcuts.parseIconHref("""<link rel="stylesheet" href="/s.css">""", "https://example.com/"))
    }

    @Test fun originNormalized() {
        assertEquals("https://example.com", Shortcuts.originOf("https://Example.com:443/x?y=1"))
        assertEquals("http://ha.maison.lan:8123", Shortcuts.originOf("http://ha.maison.lan:8123/lovelace"))
        assertNull(Shortcuts.originOf("file:///android_asset/local/status.html"))
        assertNull(Shortcuts.originOf(""))
    }

    @Test fun initialFromLabelOrHost() {
        assertEquals("S", Shortcuts.initial(" salon", "https://ha.lan/"))
        assertEquals("M", Shortcuts.initial("", "https://www.meteo.fr/"))
        assertEquals("?", Shortcuts.initial("", "not a url"))
    }

    // ---------------------------------------------------------------- FEAT-033

    @Test fun shortcutValidationAcceptsEmptyAndAllowed() {
        assertNull(Shortcuts.validate("", "", list))
        assertNull(Shortcuts.validate("http://ha.maison.lan:8123/lovelace", "Salon", list))
        assertNull(Shortcuts.validate("https://anything.org/", "x".repeat(24), emptyList()))
    }

    @Test fun shortcutValidationRejects() {
        assertEquals("url not allowed", Shortcuts.validate("https://evil.org/", "", list))
        assertEquals("url not allowed", Shortcuts.validate("ftp://ha.maison.lan/", "", emptyList()))
        assertEquals("label longer than 24 characters", Shortcuts.validate("", "x".repeat(25), list))
    }

    // ---------------------------------------------------------------- FEAT-034

    @Test fun profilePinFormat() {
        assertTrue(Profiles.isValidPin("1234"))
        assertTrue(Profiles.isValidPin("0000"))
        assertFalse(Profiles.isValidPin("123"))
        assertFalse(Profiles.isValidPin("12a4"))
        assertFalse(Profiles.isValidPin("12345"))
    }

    @Test fun profilePinHashRoundTrip() {
        val stored = Profiles.hashPin("4321")
        assertTrue(Profiles.isValidPinHash(stored))
        assertTrue(Profiles.verifyPin("4321", stored))
        assertFalse(Profiles.verifyPin("1234", stored))
        assertTrue(stored != Profiles.hashPin("4321"))
        assertTrue(Profiles.verifyPin("", ""))
        assertFalse(Profiles.verifyPin("4321", "garbage"))
    }

    @Test fun profileNameValidation() {
        assertNull(Profiles.validateName("", listOf("Alice")))
        assertNull(Profiles.validateName("Bob", listOf("Alice")))
        assertEquals("name already used", Profiles.validateName("alice", listOf("Alice")))
        assertEquals("name reserved", Profiles.validateName("commun", emptyList()))
        assertEquals("name longer than 16 characters", Profiles.validateName("x".repeat(17), emptyList()))
    }

    @Test fun profileDataSwap() {
        val root = java.nio.file.Files.createTempDirectory("profiles").toFile()
        try {
            val live = java.io.File(root, "app_webview")
            val store = java.io.File(root, "profiles")
            java.io.File(live, "Cookies").apply { parentFile.mkdirs(); writeText("commun") }

            // Missing marker = Commun owns the live folder; target with no data starts empty.
            assertTrue(Profiles.swapDataDir(live, store, 1))
            assertFalse(live.exists())
            java.io.File(live, "Cookies").apply { parentFile.mkdirs(); writeText("alice") }

            assertFalse(Profiles.swapDataDir(live, store, 1))
            assertTrue(Profiles.swapDataDir(live, store, 0))
            assertEquals("commun", java.io.File(live, "Cookies").readText())
            assertTrue(Profiles.swapDataDir(live, store, 1))
            assertEquals("alice", java.io.File(live, "Cookies").readText())

            // Deleted profile: its live data is discarded, not parked.
            assertTrue(Profiles.swapDataDir(live, store, 0) { it != 1 })
            assertEquals("commun", java.io.File(live, "Cookies").readText())
            assertFalse(java.io.File(store, "1/app_webview").exists())
        } finally {
            root.deleteRecursively()
        }
    }
}

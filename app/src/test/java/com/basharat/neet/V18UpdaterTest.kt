package com.basharat.neet

import com.basharat.neet.update.Updater
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.18.0: semver-aware tag comparison for the in-app updater. */
class V18UpdaterTest {
    @Test fun newerPatchMinorMajor() {
        assertTrue(Updater.isNewer("v0.18.1", "0.18.0"))
        assertTrue(Updater.isNewer("v0.19.0", "0.18.9"))
        assertTrue(Updater.isNewer("v1.0.0", "0.99.99"))
        assertTrue(Updater.isNewer("v0.18.10", "0.18.9"))
    }

    @Test fun sameOrOlder() {
        assertFalse(Updater.isNewer("v0.18.0", "0.18.0"))
        assertFalse(Updater.isNewer("0.18", "0.18.0"))
        assertFalse(Updater.isNewer("v0.17.5", "0.18.0"))
        assertFalse(Updater.isNewer("v0.18.0+build7", "0.18.0"))
    }

    @Test fun preReleases() {
        assertTrue(Updater.isNewer("v0.18.0", "0.18.0-beta.2"))
        assertFalse(Updater.isNewer("v0.18.0-beta.2", "0.18.0"))
        assertTrue(Updater.isNewer("v0.18.0-beta.10", "0.18.0-beta.2"))
        assertTrue(Updater.isNewer("v0.19.0-rc.1", "0.18.0"))
    }
}

package com.basharat.neet

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.basharat.neet.data.settings.AppSettings
import com.basharat.neet.data.settings.toSettings
import com.basharat.neet.data.settings.writeTo
import com.basharat.neet.ui.components.StreakFlameDefaults
import com.basharat.neet.ui.syllabus.BadgeTravel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.23.0: "The badges travel" keys and rules, the Badges Travel setting, the streak flame's pop curve. */
class V23BadgesTravelTest {

    @After fun clear() {
        BadgeTravel.covered = null
    }

    @Test fun keysMatchOnBothSidesAndNeverCollide() {
        assertEquals(BadgeTravel.badgeKey("p11-3", 7L), BadgeTravel.badgeKey("p11-3", 7L))
        assertNotEquals(BadgeTravel.badgeKey("p11-3", 7L), BadgeTravel.badgeKey("p11-3", 8L))
        assertNotEquals(BadgeTravel.badgeKey("p11-3", 7L), BadgeTravel.badgeKey("p11-31", 7L))
        assertNotEquals(BadgeTravel.nameKey("p11-3"), BadgeTravel.badgeKey("p11-3", 0L))
    }

    @Test fun onlyTheCoveredChapterTicksQuietly() {
        assertFalse(BadgeTravel.quietInRow("c1"))
        BadgeTravel.covered = "c1"
        assertTrue(BadgeTravel.quietInRow("c1"))
        assertFalse(BadgeTravel.quietInRow("c2"))
    }

    @Test fun reduceMotionOrSwitchOffMeansNoFlight() {
        assertTrue(BadgeTravel.enabled(setting = true, reduceMotion = false))
        assertFalse(BadgeTravel.enabled(setting = true, reduceMotion = true))
        assertFalse(BadgeTravel.enabled(setting = false, reduceMotion = false))
    }

    @Test fun settingDefaultsOnAndRoundTrips() {
        assertTrue(AppSettings().badgesTravel)
        assertTrue(emptyPreferences().toSettings().badgesTravel)
        val p = mutablePreferencesOf()
        AppSettings(badgesTravel = false).writeTo(p)
        assertFalse(p.toSettings().badgesTravel)
    }

    @Test fun flamePopIsOneBumpThatEndsAtRest() {
        assertEquals(0f, StreakFlameDefaults.bump(900f, 1000f), 0f)
        assertEquals(0f, StreakFlameDefaults.bump(1360f, 1000f), 0f)
        assertEquals(1f, StreakFlameDefaults.bump(1108f, 1000f), 0.01f)
        assertTrue(StreakFlameDefaults.bump(1250f, 1000f) in 0.01f..0.99f)
    }
}

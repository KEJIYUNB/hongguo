package xyz.kejiyu.hongguo.hooks

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CoreFeatureDefaultsTest {
    private val keys = listOf("ad_block", "vip_unlock", "vip_icon")
    private fun preferences() = RuntimeEnvironment.getApplication().getSharedPreferences("core_feature_defaults", Context.MODE_PRIVATE)
    private fun values(state: CoreFeatureDefaultsFixture) = listOf(state.gAdOn, state.gVipOn, state.gVipIconOn)

    @Test fun runtimeInitialStateEnablesOnlyTheThreeRequestedFeatures() {
        val state = CoreFeatureDefaultsFixture()
        assertEquals(listOf(true, true, true), values(state))
        assertFalse(state.gMasterOn)
    }

    @Test fun missingPreferencesEnableTheThreeWithoutWritingOrEnablingMaster() {
        val preferences = preferences()
        preferences.edit().clear().commit()
        val state = CoreFeatureDefaultsFixture()
        state.load(preferences)
        assertEquals(listOf(true, true, true), values(state))
        assertFalse(state.gMasterOn)
        assertTrue(preferences.all.isEmpty())
    }

    @Test fun allSavedCombinationsAndMasterArePreservedAcrossReload() {
        val preferences = preferences()
        for (mask in 0..7) {
            val expected = keys.indices.map { mask and (1 shl it) != 0 }
            val editor = preferences.edit().clear().putBoolean("master_on", true)
            keys.forEachIndexed { index, key -> editor.putBoolean(key, expected[index]) }
            editor.commit()
            val original = HashMap(preferences.all)
            repeat(2) {
                val state = CoreFeatureDefaultsFixture()
                state.load(preferences)
                assertEquals(expected, values(state))
                assertTrue(state.gMasterOn)
                assertEquals(original, preferences.all)
            }
        }
    }

    @Test fun onlyMissingKeysUseTheNewDefault() {
        val preferences = preferences()
        keys.forEachIndexed { missing, _ ->
            val editor = preferences.edit().clear()
            keys.filterIndexed { index, _ -> index != missing }.forEach { editor.putBoolean(it, false) }
            editor.commit()
            val state = CoreFeatureDefaultsFixture()
            state.load(preferences)
            assertEquals(keys.indices.map { it == missing }, values(state))
            assertFalse(state.gMasterOn)
            assertEquals(2, preferences.all.size)
        }
    }

    @Test fun disablingAfterFirstLoadStaysDisabled() {
        val preferences = preferences()
        preferences.edit().clear().commit()
        val state = CoreFeatureDefaultsFixture()
        state.load(preferences)
        val editor = preferences.edit()
        keys.forEach { editor.putBoolean(it, false) }
        editor.commit()
        state.load(preferences)
        assertEquals(listOf(false, false, false), values(state))
        assertFalse(state.gMasterOn)
    }
}

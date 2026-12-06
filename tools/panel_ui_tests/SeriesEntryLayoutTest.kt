package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.Configuration
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

class EntryHolder(val root: View) {
    var configurations = 0
    var resets = 0
    fun getRootView(): View = root
    fun configure(configuration: Configuration) { configurations++; reset() }
    fun reset() { resets++ }
}
class EntryPager(val value: EntryHolder) { fun holder(): EntryHolder = value }
class EntryFragment(val activity: Activity, val value: EntryHolder) {
    fun pager(): EntryPager = EntryPager(value)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class SeriesEntryLayoutTest {
    private lateinit var activity: Activity
    private lateinit var holder: EntryHolder
    private lateinit var fragment: EntryFragment

    @Before fun setup() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        holder = EntryHolder(root)
        fragment = EntryFragment(activity, holder)
        Hooks.gCurrentActivity = activity
        Hooks.gMasterOn = true
        Hooks.gRestoreControlsOnPause = true
        Hooks.windowFragments.clear()
        Hooks.windowHolders.clear()
        Hooks.frameHolder = null
        Hooks.windowFragments.add(fragment)
        Hooks.windowHolders.add(holder)
        Hooks.statusApplications = 0
        Hooks.navigationApplications = 0
        Hooks.pauseReconciliations = 0
        Hooks.layoutScans = 0
    }

    @After fun cleanup() {
        Hooks.windowFragments.clear()
        Hooks.windowHolders.clear()
        Hooks.gCurrentActivity = null
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        activity.finish()
    }

    private fun settle() { Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS) }

    @Test fun entryAndResumeKeepNativeRendererLayout() {
        Hooks.reapplySeriesPageState(fragment, "onCreateContent", refreshLayout = false)
        Hooks.reapplySeriesPageState(fragment, "onResume", refreshLayout = false)
        settle()
        assertEquals(0, holder.configurations)
        assertEquals(0, holder.resets)
        assertEquals(4, Hooks.statusApplications)
        assertEquals(2, Hooks.pauseReconciliations)
    }

    @Test fun realConfigurationStillUpdatesOncePerPass() {
        Hooks.refreshShortVideoWindowLayout(activity)
        assertEquals(1, holder.configurations)
        assertEquals(1, holder.resets)
    }

    @Test fun configurationDoesNotAddThirdEightyMillisecondReset() {
        Hooks.reapplySeriesPageState(fragment, "onConfigurationChanged", refreshLayout = true)
        settle()
        assertEquals(2, holder.configurations)
        assertEquals(2, holder.resets)
        assertEquals(1, Hooks.pauseReconciliations)
    }

    @Test fun staleActivityCannotResetNewWindow() {
        val next = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.reapplySeriesPageState(fragment, "onConfigurationChanged", refreshLayout = true)
        Hooks.gCurrentActivity = next
        settle()
        assertEquals(0, holder.configurations)
        assertEquals(0, Hooks.statusApplications)
        assertEquals(0, Hooks.pauseReconciliations)
        next.finish()
    }

    @Test fun otherWindowVisibleHolderIsExcluded() {
        val next = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = FrameLayout(next)
        next.setContentView(view)
        val foreign = EntryHolder(view)
        Hooks.windowHolders.add(foreign)
        Hooks.refreshShortVideoWindowLayout(activity)
        assertEquals(1, holder.configurations)
        assertEquals(0, foreign.configurations)
        next.finish()
    }

    @Test fun masterOffDoesNotScheduleNativeResets() {
        Hooks.gMasterOn = false
        Hooks.reapplySeriesPageState(fragment, "onResume", refreshLayout = false)
        settle()
        assertEquals(0, holder.resets)
    }
}

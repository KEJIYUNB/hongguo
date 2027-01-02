package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import com.dragon.read.base.basescale.ScaleImageView
import com.dragon.read.base.basescale.ScaleLayout
import com.dragon.read.widget.tab.SlidingTabLayout
import com.dragon.read.widget.viewpager.CustomScrollViewPager
import com.facebook.drawee.view.SimpleDraweeView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config


class NativeInformationPanelFixture(context: android.content.Context) : FrameLayout(context)
class NativeUiHolderFixture(private val root: View, context: android.content.Context) {
    @JvmField val fullscreen = android.widget.TextView(context).apply { text = "全屏观看" }
    fun getRootView(): View = root
}

@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
class HomeHeaderTest {
    private lateinit var activity: Activity
    private lateinit var outer: FrameLayout
    private lateinit var header: FrameLayout
    private lateinit var actions: ConstraintLayout
    private lateinit var search: FrameLayout
    private lateinit var other: FrameLayout
    private lateinit var menu: ScaleImageView
    private lateinit var tabs: SlidingTabLayout

    @Before fun setup() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 75232L
        Hooks.topNames.clear()
        outer = FrameLayout(activity)
        activity.setContentView(outer)
        outer.addView(CustomScrollViewPager())
        header = FrameLayout(activity)
        outer.addView(header)
        actions = ConstraintLayout(activity)
        header.addView(actions)
        tabs = SlidingTabLayout(activity, CustomScrollViewPager())
        actions.addView(tabs)
        search = FrameLayout(activity)
        search.addView(ScaleLayout(activity))
        search.addView(FrameLayout(activity).also { it.addView(SimpleDraweeView(activity)) })
        actions.addView(search)
        menu = ScaleImageView(activity)
        actions.addView(menu)
        other = FrameLayout(activity)
        actions.addView(other)
    }

    @After fun cleanup() {
        Hooks.topNames.clear()
    }

    private fun named(view: View, name: String) { Hooks.topNames[view] = name }

    @Test fun currentIdsIdentifySearchAndDoNotSelectOtherFrame() {
        named(header, "ja2")
        named(actions, "ja1")
        named(search, "i0d")
        named(other, "so")
        assertTrue(Hooks.isHomeSearchButton(search))
        assertFalse(Hooks.isHomeSearchButton(other))
        assertFalse(Hooks.isHomeSearchButton(menu))
        assertTrue(Hooks.isHomeMenuButton(menu))
        assertTrue(Hooks.isHomeTopTab(tabs))
    }

    @Test fun changedIdsUseSearchChildrenWhenTwoFramesExist() {
        assertTrue(Hooks.isHomeSearchButton(search))
        assertFalse(Hooks.isHomeSearchButton(other))
    }

    @Test fun matchingIdOutsideHomeHeaderIsRejected() {
        named(header, "ja2")
        named(actions, "ja1")
        named(search, "i0d")
        outer.removeViewAt(0)
        assertFalse(Hooks.isHomeSearchButton(search))
    }

    @Test fun duplicateSearchStructureIsRejectedInsteadOfTakingFirst() {
        other.addView(ScaleLayout(activity))
        other.addView(FrameLayout(activity).also { it.addView(SimpleDraweeView(activity)) })
        assertFalse(Hooks.isHomeSearchButton(search))
        assertFalse(Hooks.isHomeSearchButton(other))
    }

    @Test fun knownIdStillRequiresCorrectControlClass() {
        val incorrect = View(activity)
        actions.addView(incorrect)
        named(header, "ja2")
        named(actions, "ja1")
        named(incorrect, "i0d")
        assertFalse(Hooks.isHomeSearchButton(incorrect))
    }

    @Test fun expandedSearchBarUsesItsOwnHomeStructure() {
        val bar = androidx.appcompat.widget.StretchLeftLayout(activity)
        bar.addView(com.dragon.read.component.biz.impl.bookmall.search.SearchWordDisplayView(activity))
        header.addView(bar)
        assertTrue(Hooks.isHomeSearchButton(bar))
        header.removeView(bar)
        outer.addView(bar)
        assertFalse(Hooks.isHomeSearchButton(bar))
    }
    @Test fun legacy63599HomeControlsUseNativeToolbarAndViews() {
        Hooks.gTargetVersionCode = 63599L
        val legacyHeader = FrameLayout(activity)
        named(legacyHeader, "ha")
        val legacyTabs = SlidingTabLayout(activity, CustomScrollViewPager())
        legacyHeader.addView(legacyTabs)
        val legacySearch = com.dragon.read.component.biz.impl.bookmall.search.SearchWordDisplayView(activity)
        legacyHeader.addView(legacySearch)
        val legacyMenu = View(activity)
        named(legacyMenu, "ezr")
        legacyHeader.addView(legacyMenu)
        outer.addView(legacyHeader)
        assertTrue(Hooks.isHomeTopTab(legacyTabs))
        assertTrue(Hooks.isHomeSearchButton(legacySearch))
        assertTrue(Hooks.isHomeSearchButton(legacyMenu))
        assertFalse(Hooks.isHomeMenuButton(legacyMenu))
        val outside = FrameLayout(activity)
        val outsideTabs = SlidingTabLayout(activity, CustomScrollViewPager())
        outside.addView(outsideTabs)
        outer.addView(outside)
        assertFalse(Hooks.isHomeTopTab(outsideTabs))
        Hooks.gTargetVersionCode = 75232L
    }

    @Test fun nativeInfoUsesCurrentClassAndHolderOwnership() {
        val previous = Hooks.gNames
        val panel = NativeInformationPanelFixture(activity)
        val outside = NativeInformationPanelFixture(activity)
        val root = FrameLayout(activity)
        root.addView(panel)
        val holder = NativeUiHolderFixture(root, activity)
        Hooks.windowHolders.add(holder)
        Hooks.gUiVideoRoots[root] = true
        try {
            Hooks.gNames = previous.copy(hostUiFamily = "native_views", videoInfoHeaderClass = panel.javaClass.name)
            assertFalse(Hooks.isCnPlayerLayout())
            assertTrue(Hooks.isVideoInfoBlock(panel))
            assertFalse(Hooks.isVideoInfoBlock(outside))
            Hooks.gNames = previous.copy(hostUiFamily = "unknown", videoInfoHeaderClass = panel.javaClass.name)
            assertTrue(Hooks.isCnPlayerLayout())
            assertFalse(Hooks.isVideoInfoBlock(panel))
        } finally {
            Hooks.gNames = previous
            Hooks.gUiVideoRoots.remove(root)
            Hooks.windowHolders.remove(holder)
        }
    }

    @Test fun nativeFullscreenTextMustBeTheBoundHolderField() {
        val previous = Hooks.gNames
        val root = FrameLayout(activity)
        val holder = NativeUiHolderFixture(root, activity)
        root.addView(holder.fullscreen)
        val unrelated = android.widget.TextView(activity).apply { text = "全屏观看" }
        root.addView(unrelated)
        Hooks.windowHolders.add(holder)
        try {
            Hooks.gNames = previous.copy(fullscreenWatchField = "fullscreen")
            assertTrue(Hooks.isFullscreenWatchControl(holder.fullscreen))
            assertFalse(Hooks.isFullscreenWatchControl(unrelated))
            Hooks.gNames = previous.copy(fullscreenWatchField = "missing")
            assertFalse(Hooks.isFullscreenWatchControl(holder.fullscreen))
        } finally {
            Hooks.gNames = previous
            Hooks.windowHolders.remove(holder)
        }
    }

}

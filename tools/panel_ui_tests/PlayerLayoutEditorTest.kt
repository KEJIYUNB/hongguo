package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.widget.FrameLayout
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PlayerLayoutEditorTest {
    @org.junit.After fun cleanupEditor() {
        PlayerLayoutEditor.close(false)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(500))
    }
    @Test fun transformsRoundTripAndInvalidDataIsIgnored() {
        val t = PlayerLayoutEditor.Transform(12f, -16f, 0.8f, 1.2f)
        assertEquals(t, PlayerLayoutEditor.decode(PlayerLayoutEditor.encode(mapOf("one" to t)))["one"])
        assertTrue(PlayerLayoutEditor.decode("invalid").isEmpty())
    }
    @Test fun extremeTransformsAreClamped() {
        val t = PlayerLayoutEditor.normalized(PlayerLayoutEditor.Transform(Float.NaN, 99999f, 0.01f, 9f))
        assertEquals(0f, t.x, 0f); assertEquals(1600f, t.y, 0f)
        assertEquals(0.5f, t.sx, 0f); assertEquals(1.8f, t.sy, 0f)
    }
    @Test fun liveAdjustmentDoesNotAccumulateAndResetRestoresBase() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = View(activity).apply { tag = "KEJIYU_LIQUID_GLASS_BAR"; translationX = 10f }
        val root = FrameLayout(activity); root.addView(view); activity.setContentView(root)
        PlayerLayoutEditor.setTransform(view, PlayerLayoutEditor.Transform(x = 4f, sx = 1.2f))
        repeat(5) { PlayerLayoutEditor.applyView(view) }
        assertEquals(10f + 4 * view.resources.displayMetrics.density, view.translationX, 0.01f)
        assertEquals(1.2f, view.scaleX, 0.01f)
        PlayerLayoutEditor.setTransform(view, null)
        assertEquals(10f, view.translationX, 0.01f); assertEquals(1f, view.scaleX, 0.01f)
        activity.finish()
    }

    @Test fun editorOpensOnPlaybackAndCancelRevertsTheLivePreview() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gPrefs = activity.getSharedPreferences("layout-editor-test", 0)
        Hooks.gPrefs!!.edit().clear().commit()
        val view = View(activity).apply { tag = "KEJIYU_LIQUID_GLASS_BAR" }
        activity.setContentView(view)
        PlayerLayoutEditor.open(activity)
        assertTrue(PlayerLayoutEditor.isOpen)
        PlayerLayoutEditor.setTransform(view, PlayerLayoutEditor.Transform(x = 8f))
        assertEquals(8f * view.resources.displayMetrics.density, view.translationX, 0.01f)
        PlayerLayoutEditor.close(false)
        assertFalse(PlayerLayoutEditor.isOpen)
        assertEquals(0f, view.translationX, 0.01f)
        activity.finish()
    }

    @Test fun bottomGroupLeftShiftIsBoundedOnNarrowScreens() {
        assertEquals(12, LiquidGlassBar.dockShift(400, 1f))
        assertTrue(LiquidGlassBar.dockShift(280, 1f) >= 0)
        assertTrue(LiquidGlassBar.dockShift(280, 1f) <= 12)
    }

    private fun scene(): Triple<Activity, FrameLayout, View> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gPrefs = activity.getSharedPreferences("picker-fixed-test", 0)
        Hooks.gPrefs!!.edit().clear().commit()
        Hooks.gCurrentActivity = activity
        Hooks.gMasterOn = true
        val content = FrameLayout(activity)
        val like = FrameLayout(activity).apply { isClickable = true }
        Hooks.topNames[like] = "frw"
        like.addView(android.widget.TextView(activity).apply { text = "123" }, FrameLayout.LayoutParams(60, 40))
        content.addView(like, FrameLayout.LayoutParams(80, 80).apply { leftMargin = 260; topMargin = 150 })
        activity.setContentView(content)
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 400, 900)
        content.layout(0, 0, 400, 900)
        like.layout(260, 150, 340, 230)
        return Triple(activity, content, like)
    }

    @Test fun fullscreenGlassStageDoesNotStealHitFromOriginalButton() {
        val (activity, content, like) = scene()
        val decor = activity.window.decorView as FrameLayout
        decor.addView(FrameLayout(activity).apply { tag = "KEJIYU_GLASS_BUTTON_STAGE" }, FrameLayout.LayoutParams(-1, -1))
        decor.getChildAt(decor.childCount - 1).layout(0, 0, 400, 900)
        val xy = IntArray(2)
        like.getLocationOnScreen(xy)
        assertSame(like, PlayerLayoutEditor.hitTarget(decor, xy[0] + 20, xy[1] + 20))
        assertEquals("点赞", PlayerLayoutEditor.targets(decor).first { it.second === like }.first)
        activity.finish()
    }

    @Test fun nativeLikeRemainsEditableWithoutAGlassReplacement() {
        val (activity, content, like) = scene()
        LiquidGlassBar.enabled = true
        try {
            LiquidGlassButtons.scan(content)
            assertNull(LiquidGlassButtons.replacementFor(like))
            val xy = IntArray(2); like.getLocationOnScreen(xy)
            assertNotNull(PlayerLayoutEditor.key(like))
            assertSame(like, PlayerLayoutEditor.hitTarget(activity.window.decorView, xy[0] + 20, xy[1] + 20))
        } finally {
            LiquidGlassBar.enabled = false
            LiquidGlassButtons.refresh()
            activity.finish()
        }
    }

    @Test fun actualPickerTouchSelectsThenDragsTheButtonImmediately() {
        val (activity, content, like) = scene()
        try {
            PlayerLayoutEditor.open(activity)
            val decor = activity.window.decorView as FrameLayout
            val layer = decor.getChildAt(decor.childCount - 1) as FrameLayout
            val picker = layer.getChildAt(0)
            layer.layout(0, 0, 400, 900)
            picker.layout(0, 0, 400, 900)
            val xy = IntArray(2); like.getLocationOnScreen(xy)
            fun send(action: Int, x: Float, y: Float) {
                val event = android.view.MotionEvent.obtain(0L, 10L, action, x, y, 0)
                picker.dispatchTouchEvent(event)
                event.recycle()
            }
            send(android.view.MotionEvent.ACTION_DOWN, xy[0] + 20f, xy[1] + 20f)
            assertSame(like, PlayerLayoutEditor.selectedView())
            send(android.view.MotionEvent.ACTION_MOVE, xy[0] + 36f, xy[1] + 28f)
            assertEquals(16f, like.translationX, 0.1f)
            assertEquals(8f, like.translationY, 0.1f)
            send(android.view.MotionEvent.ACTION_UP, xy[0] + 36f, xy[1] + 28f)
            PlayerLayoutEditor.close(false)
            assertEquals(0f, like.translationX, 0.1f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun namedControlListSelectsLikeWithoutTappingThroughOverlays() {
        val (activity, content, like) = scene()
        try {
            PlayerLayoutEditor.open(activity)
            val decor = activity.window.decorView as FrameLayout
            val layer = decor.getChildAt(decor.childCount - 1) as FrameLayout
            fun spinner(view: View): android.widget.Spinner? {
                if (view is android.widget.Spinner) return view
                if (view is android.view.ViewGroup) for (i in 0 until view.childCount) {
                    spinner(view.getChildAt(i))?.let { return it }
                }
                return null
            }
            val list = spinner(layer)!!
            val index = (0 until list.adapter.count).first { list.adapter.getItem(it) == "点赞" }
            list.onItemSelectedListener!!.onItemSelected(list, null, index, index.toLong())
            assertSame(like, PlayerLayoutEditor.selectedView())
            PlayerLayoutEditor.setTransform(like, PlayerLayoutEditor.Transform(y = 6f))
            assertEquals(6f * like.resources.displayMetrics.density, like.translationY, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun anonymousSiblingControlsHaveDifferentPersistenceKeys() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val parent = FrameLayout(activity)
        val first = View(activity)
        val second = View(activity)
        parent.addView(first); parent.addView(second)
        activity.setContentView(parent)
        assertNotNull(PlayerLayoutEditor.key(first))
        assertNotEquals(PlayerLayoutEditor.key(first), PlayerLayoutEditor.key(second))
        activity.finish()
    }

    @Test fun editingFramesNeverRediscoverTheWholeLayout() {
        val (activity, content, like) = scene()
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(like, PlayerLayoutEditor.Transform(x = 4f))
            val scans = PlayerLayoutEditor.bindingScans
            repeat(60) { PlayerLayoutEditor.onFrame() }
            assertEquals(scans, PlayerLayoutEditor.bindingScans)
            assertEquals(4f * like.resources.displayMetrics.density, like.translationX, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun editingKeepsGlassSnapshotInsteadOfReallocatingIt() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gCurrentActivity = activity
        val view = LiquidGlassView(activity)
        activity.setContentView(view)
        val field = LiquidGlassView::class.java.getDeclaredField("snapshotBitmap").apply { isAccessible = true }
        val bitmap = android.graphics.Bitmap.createBitmap(10, 10, android.graphics.Bitmap.Config.ARGB_8888)
        field.set(view, bitmap)
        try {
            PlayerLayoutEditor.open(activity)
            repeat(30) { view.requestBackdrop() }
            assertSame(bitmap, field.get(view))
            assertTrue(PlayerLayoutEditor.blocksPlaybackGestures())
            PlayerLayoutEditor.close(false)
            assertTrue(PlayerLayoutEditor.blocksPlaybackGestures())
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(400))
            assertFalse(PlayerLayoutEditor.blocksPlaybackGestures())
        } finally {
            PlayerLayoutEditor.close(false)
            view.release()
            activity.finish()
        }
    }

    @Test fun oldGlassControlOffsetsMigrateToTheirNativeControls() {
        val old = "glass.com.phoenix.read.75164:control:点赞"
        val decoded = PlayerLayoutEditor.decode(PlayerLayoutEditor.encode(mapOf(old to PlayerLayoutEditor.Transform(x = 8f))))
        assertEquals(8f, decoded[old.removePrefix("glass.")]!!.x, 0f)
        assertFalse(decoded.containsKey(old))
    }

    @Test fun savedPlacementSurvivesNewInstanceDifferentLayoutAndLateHostReset() {
        val first = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gCurrentActivity = first
        Hooks.gMasterOn = true
        val prefs = first.getSharedPreferences("stable-anchor-test", 0)
        prefs.edit().clear().commit()
        Hooks.gPrefs = prefs
        fun makeView(activity: Activity, left: Int, top: Int, size: Int): View {
            val parent = FrameLayout(activity)
            val view = View(activity)
            Hooks.topNames[view] = "frw"
            parent.addView(view, FrameLayout.LayoutParams(size, size))
            activity.setContentView(parent)
            val root = activity.window.decorView
            root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 400, 900)
            parent.layout(0, 0, 400, 900)
            view.layout(left, top, left + size, top + size)
            return view
        }
        val original = makeView(first, 200, 150, 60)
        PlayerLayoutEditor.open(first)
        PlayerLayoutEditor.setTransform(original, PlayerLayoutEditor.Transform(x = -8f, y = 12f, sx = 1.2f))
        PlayerLayoutEditor.close(true)
        val saved = PlayerLayoutEditor.decode(prefs.getString("player_layout_transforms_v1", "{}")!!).values.single()
        assertNotNull(saved.cx)
        first.finish()
        org.robolectric.util.ReflectionHelpers.setField(PlayerLayoutEditor, "cachedRaw", "force-reload")
        val second = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gCurrentActivity = second
        Hooks.gPrefs = prefs
        val restored = makeView(second, 160, 200, 80)
        try {
            PlayerLayoutEditor.attach(second.window.decorView, force = true)
            PlayerLayoutEditor.applyView(restored)
            val actual = PlayerLayoutEditor.snapshotTransform(restored, PlayerLayoutEditor.Transform())
            assertEquals(saved.cx!!, actual.cx!!, 0.001f)
            assertEquals(saved.cy!!, actual.cy!!, 0.001f)
            assertEquals(saved.vw!!, actual.vw!!, 0.01f)
            restored.translationY = 0f
            restored.layout(180, 230, 260, 310)
            repeat(5) { PlayerLayoutEditor.applyView(restored) }
            val late = PlayerLayoutEditor.snapshotTransform(restored, PlayerLayoutEditor.Transform())
            assertEquals(saved.cx!!, late.cx!!, 0.001f)
            assertEquals(saved.cy!!, late.cy!!, 0.001f)
            assertEquals(saved.vh!!, late.vh!!, 0.01f)
        } finally {
            prefs.edit().clear().commit()
            second.finish()
        }
    }

    @Test fun persistedNativeControlsStillTravelWithTheirOwnVideoPage() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gCurrentActivity = activity
        val parent = FrameLayout(activity)
        val page = com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout(activity)
        val like = View(activity)
        Hooks.topNames[like] = "frw"
        parent.addView(page, FrameLayout.LayoutParams(400, 600))
        page.addView(like, FrameLayout.LayoutParams(60, 60))
        activity.setContentView(parent)
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 400, 900)
        parent.layout(0, 0, 400, 900); page.layout(0, 0, 400, 600); like.layout(200, 150, 260, 210)
        val prefs = activity.getSharedPreferences("page-anchor-test", 0)
        prefs.edit().clear().commit(); Hooks.gPrefs = prefs
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(like, PlayerLayoutEditor.Transform(y = 6f))
            PlayerLayoutEditor.close(true)
            PlayerLayoutEditor.applyView(like)
            val local = like.translationY
            for (offset in listOf(-400f, -120f, 0f, 120f, 400f)) {
                page.translationY = offset
                PlayerLayoutEditor.applyView(like)
                assertEquals(local, like.translationY, 0.01f)
            }
        } finally {
            prefs.edit().clear().commit()
            activity.finish()
        }
    }

    @Test fun anchoredReeditThenResetMustRestoreNativeTranslationNotTheRebasedEditOrigin() {
        val (activity, content, source) = scene()
        Hooks.topNames[source] = "fid"
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(source, PlayerLayoutEditor.Transform(x = -20f, y = 10f))
            PlayerLayoutEditor.close(true)
            source.layout(200, 180, 280, 260)
            source.translationX = 0f; source.translationY = 0f
            PlayerLayoutEditor.applyView(source)
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(source, PlayerLayoutEditor.Transform(x = -16f, y = 10f))
            PlayerLayoutEditor.setTransform(source, null)
            assertEquals(0f, source.translationX, 0.01f)
            assertEquals(0f, source.translationY, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun clearAllImmediatelyRestoresLiveViewsAndCannotBeResurrectedByCancel() {
        val (activity, content, favorite) = scene()
        Hooks.topNames[favorite] = "fid"
        val prefs = Hooks.gPrefs!!
        prefs.edit().putBoolean("unrelated_feature", true).commit()
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -40f, sx = 1.4f))
            PlayerLayoutEditor.close(true)
            favorite.layout(180, 180, 260, 260)
            favorite.translationX = 0f
            favorite.scaleX = 1f
            PlayerLayoutEditor.applyView(favorite)
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -36f, sx = 1.2f))
            assertTrue(PlayerLayoutEditor.clearLayouts())
            assertEquals(0f, favorite.translationX, 0.01f)
            assertEquals(1f, favorite.scaleX, 0.01f)
            assertTrue(PlayerLayoutEditor.decode(prefs.getString("player_layout_transforms_v1", "{}")!!).isEmpty())
            PlayerLayoutEditor.close(false)
            repeat(5) { PlayerLayoutEditor.onFrame() }
            assertEquals(0f, favorite.translationX, 0.01f)
            assertTrue(prefs.getBoolean("unrelated_feature", false))
            org.robolectric.util.ReflectionHelpers.setField(PlayerLayoutEditor, "cachedRaw", "reload-clear")
            assertFalse(PlayerLayoutEditor.hasSaved())
        } finally {
            PlayerLayoutEditor.close(false)
            prefs.edit().clear().commit()
            activity.finish()
        }
    }

    @Test fun singleResetClearsAllVisibleInstancesOfThatKeyButPreservesOtherControls() {
        val (activity, content, favorite) = scene()
        Hooks.topNames[favorite] = "fid"
        val comment = View(activity)
        Hooks.topNames[comment] = "ckg"
        content.addView(comment, FrameLayout.LayoutParams(60, 60))
        comment.layout(200, 80, 260, 140)
        val prefs = Hooks.gPrefs!!
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -20f))
            PlayerLayoutEditor.setTransform(comment, PlayerLayoutEditor.Transform(y = 12f))
            PlayerLayoutEditor.close(true)
            val secondFavorite = View(activity)
            Hooks.topNames[secondFavorite] = "fid"
            content.addView(secondFavorite, FrameLayout.LayoutParams(80, 80))
            secondFavorite.layout(260, 150, 340, 230)
            PlayerLayoutEditor.applyView(secondFavorite)
            PlayerLayoutEditor.open(activity)
            assertTrue(PlayerLayoutEditor.resetControl(favorite))
            assertEquals(0f, secondFavorite.translationX, 0.01f)
            assertEquals(0f, favorite.translationX, 0.01f)
            assertEquals(12f * comment.resources.displayMetrics.density, comment.translationY, 0.01f)
            val stored = PlayerLayoutEditor.decode(prefs.getString("player_layout_transforms_v1", "{}")!!)
            assertFalse(stored.containsKey(PlayerLayoutEditor.key(favorite)))
            assertTrue(stored.containsKey(PlayerLayoutEditor.key(comment)))
            PlayerLayoutEditor.close(false)
            assertEquals(0f, favorite.translationX, 0.01f)
            assertEquals(12f * comment.resources.displayMetrics.density, comment.translationY, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            prefs.edit().clear().commit()
            activity.finish()
        }
    }

    @Test fun clearStillRestoresWhenObserverBindingWasRecreatedOnTheSameLiveView() {
        val (activity, content, favorite) = scene()
        Hooks.topNames[favorite] = "fid"
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -60f, y = 24f, sx = 1.3f))
            PlayerLayoutEditor.close(true)
            val records = org.robolectric.util.ReflectionHelpers.getField<MutableMap<View, Any>>(PlayerLayoutEditor, "applied")
            records.clear()
            PlayerLayoutEditor.applyView(favorite)
            PlayerLayoutEditor.open(activity)
            assertTrue(PlayerLayoutEditor.clearLayouts())
            assertEquals(0f, favorite.translationX, 0.01f)
            assertEquals(0f, favorite.translationY, 0.01f)
            assertEquals(1f, favorite.scaleX, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun resetDoesNotLeaveTheLastEditedPositionWhenNativeChangedOneAxis() {
        val (activity, content, favorite) = scene()
        Hooks.topNames[favorite] = "fid"
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -60f, y = 24f))
            favorite.translationY = 0f
            assertTrue(PlayerLayoutEditor.resetControl(favorite))
            assertEquals(0f, favorite.translationX, 0.01f)
            assertEquals(0f, favorite.translationY, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun resetAfterBindingLossRestoresTheActualScreenBox() {
        val (activity, content, favorite) = scene()
        Hooks.topNames[favorite] = "fid"
        fun bounds(): android.graphics.Rect {
            val xy = IntArray(2)
            favorite.getLocationOnScreen(xy)
            return android.graphics.Rect(xy[0], xy[1], xy[0] + favorite.width, xy[1] + favorite.height)
        }
        val original = bounds()
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -80f, y = 30f))
            PlayerLayoutEditor.close(true)
            org.robolectric.util.ReflectionHelpers.getField<MutableMap<View, Any>>(PlayerLayoutEditor, "applied").clear()
            PlayerLayoutEditor.applyView(favorite)
            assertNotEquals(original, bounds())
            PlayerLayoutEditor.open(activity)
            assertTrue(PlayerLayoutEditor.resetControl(favorite))
            assertEquals(original, bounds())
            PlayerLayoutEditor.close(false)
            repeat(5) { PlayerLayoutEditor.onFrame() }
            assertEquals(original, bounds())
            assertFalse(PlayerLayoutEditor.hasSaved())
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun clearingDoesNotConditionallySkipAnExternallyChangedTranslation() {
        val (activity, content, favorite) = scene()
        Hooks.topNames[favorite] = "fid"
        try {
            PlayerLayoutEditor.open(activity)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = -60f))
            favorite.translationX += 2f
            assertTrue(PlayerLayoutEditor.clearLayouts())
            assertEquals(0f, favorite.translationX, 0.01f)
            PlayerLayoutEditor.close(false)
            assertEquals(0f, favorite.translationX, 0.01f)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun cancelDoesNotRemoveDecorChildInsideActiveLayoutTraversal() {
        val (activity, content, favorite) = scene()
        PlayerLayoutEditor.open(activity)
        val decor = activity.window.decorView as FrameLayout
        val layer = decor.getChildAt(decor.childCount - 1)
        var countDuringLayout = -1
        val originalCount = decor.childCount
        val trigger = object : View(activity) {
            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                PlayerLayoutEditor.close(false)
                countDuringLayout = decor.childCount
            }
        }
        content.addView(trigger, FrameLayout.LayoutParams(10, 10))
        try {
            trigger.layout(0, 0, 10, 10)
            assertFalse(PlayerLayoutEditor.isOpen)
            assertEquals(originalCount, countDuringLayout)
            assertSame(decor, layer.parent)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNull(layer.parent)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }

    @Test fun repeatedCancelAndImmediateReopenOnlyRemovesTheOldLayer() {
        val (activity, content, favorite) = scene()
        try {
            PlayerLayoutEditor.open(activity)
            val decor = activity.window.decorView as FrameLayout
            val old = decor.getChildAt(decor.childCount - 1)
            PlayerLayoutEditor.setTransform(favorite, PlayerLayoutEditor.Transform(x = 12f))
            PlayerLayoutEditor.close(false)
            PlayerLayoutEditor.close(false)
            assertEquals(0f, favorite.translationX, 0.01f)
            PlayerLayoutEditor.open(activity)
            val current = decor.getChildAt(decor.childCount - 1)
            assertNotSame(old, current)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNull(old.parent)
            assertSame(decor, current.parent)
            assertTrue(PlayerLayoutEditor.isOpen)
        } finally {
            PlayerLayoutEditor.close(false)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            activity.finish()
        }
    }

    @Test fun cancelDuringContentDetachDoesNotModifyDecorUntilNextMessage() {
        val (activity, content, favorite) = scene()
        PlayerLayoutEditor.open(activity)
        val decor = activity.window.decorView as FrameLayout
        val layer = decor.getChildAt(decor.childCount - 1)
        var parentAtCallback: Any? = null
        val trigger = View(activity)
        trigger.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                PlayerLayoutEditor.close(false)
                parentAtCallback = layer.parent
            }
        })
        content.addView(trigger)
        try {
            content.removeView(trigger)
            assertSame(decor, parentAtCallback)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertNull(layer.parent)
            assertFalse(PlayerLayoutEditor.isOpen)
        } finally {
            PlayerLayoutEditor.close(false)
            activity.finish()
        }
    }
}

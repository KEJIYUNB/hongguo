package xyz.kejiyu.hongguo.hooks

import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class NewFeatureQueryTest {
    enum class Tab { FIRST, SECOND }
    interface RenamedItem { fun zeta(): Tab; fun caption(): TextView? }
    class RenamedBar { fun zz(): List<RenamedItem> = emptyList() }
    class AmbiguousBar { fun zz(): List<RenamedItem> = emptyList(); fun yy(): List<RenamedItem> = emptyList() }
    interface AmbiguousItem { fun a(): Tab; fun b(): Tab; fun caption(): TextView? }
    class RenamedActivity {
        fun route(type: Tab, a: Boolean, b: Boolean, reason: String, c: Boolean, d: Boolean) {}
        fun unrelated(type: Tab, a: Boolean) {}
    }
    class RenamedOverseaActivity {
        fun route(type: Tab, a: Boolean, b: Boolean, reason: String, c: Boolean) {}
        fun unrelated(type: Tab, a: Boolean) {}
        fun other(type: Tab, a: Boolean, b: String, reason: String, c: Boolean) {}
    }
    class AndroidBar(context: android.content.Context) : android.widget.FrameLayout(context) {
        fun tabs(): List<RenamedItem> = emptyList()
    }
    @Test fun androidInheritedTouchableListIsNotATabList() {
        assertEquals("tabs", NewFeatureContracts.listGetter(AndroidBar::class.java)?.name)
        assertNull(NewFeatureContracts.listGetter(android.widget.FrameLayout::class.java))
    }
    @Test fun obfuscatedTabMethodsAreResolvedByGenericAndReturnType() {
        assertEquals("zz", NewFeatureContracts.listGetter(RenamedBar::class.java)!!.name)
        assertEquals(RenamedItem::class.java, NewFeatureContracts.element(NewFeatureContracts.listGetter(RenamedBar::class.java)!!.genericReturnType))
        assertEquals("zeta", NewFeatureContracts.typeGetter(RenamedItem::class.java)!!.name)
        assertEquals("caption", NewFeatureContracts.textGetter(RenamedItem::class.java)!!.name)
    }
    @Test fun ambiguousGettersAreNotGuessed() {
        assertNull(NewFeatureContracts.listGetter(AmbiguousBar::class.java))
        assertNull(NewFeatureContracts.typeGetter(AmbiguousItem::class.java))
    }
    @Test fun renamedNavigateMethodMatchesFullSignatureOnly() {
        assertEquals(listOf("route"), NewFeatureContracts.navigation(RenamedActivity::class.java, Tab::class.java).map { it.name })
    }
    interface RightState
    class CountState(val count: String, val visible: Boolean = true) : RightState
    interface RightEvent
    interface NativeRightContract {
        fun getView(): android.view.View
        fun h(value: RightState)
        fun event(value: RightEvent)
        fun release()
    }
    interface NativeShareContract : NativeRightContract
    class NativeShare(context: android.content.Context) : android.widget.LinearLayout(context), NativeShareContract {
        override fun getView(): android.view.View = this
        override fun h(value: RightState) {}
        override fun event(value: RightEvent) {}
        override fun release() {}
    }
    @Test fun nativeRightBindingIsDerivedFromSharedInterfaceNotObfuscatedName() {
        val method = NewFeatureContracts.rightBinding(NativeShare::class.java)
        assertNotNull(method)
        assertEquals("h", method!!.name)
        assertEquals(RightState::class.java, method.parameterTypes.single())
        assertNull(NewFeatureContracts.rightBinding(RenamedActivity::class.java))
    }

    interface CommentContract : NativeRightContract { fun getOnGuideFinished(): Any? }
    interface ShareContract : NativeRightContract
    class ShareRenderer(context: android.content.Context) : android.widget.FrameLayout(context), ShareContract {
        override fun getView(): android.view.View = this
        override fun h(value: RightState) {}
        override fun event(value: RightEvent) {}
        override fun release() {}
    }
    class NativeComment(context: android.content.Context) : android.widget.LinearLayout(context), CommentContract {
        override fun getView(): android.view.View = this
        override fun h(value: RightState) {}
        override fun event(value: RightEvent) {}
        override fun release() {}
        override fun getOnGuideFinished(): Any? = null
    }
    @Test fun shareRoleUsesRendererInterfaceInsteadOfObfuscatedClassOrMissingGetter() {
        assertEquals("SHARE", NewFeatureContracts.rightRole(ShareRenderer::class.java, ShareRenderer::class.java))
        assertEquals("COMMENT", NewFeatureContracts.rightRole(NativeComment::class.java, ShareRenderer::class.java))
        assertNull(NewFeatureContracts.rightRole(NativeShare::class.java, ShareRenderer::class.java))
        assertNull(NewFeatureContracts.rightRole(RenamedActivity::class.java, ShareRenderer::class.java))
    }

    class HiddenCountView(context: android.content.Context) : android.widget.LinearLayout(context), NativeRightContract {
        val caption = TextView(context)
        var runs = 0
        init { addView(caption) }
        override fun getView(): android.view.View = this
        override fun h(value: RightState) {
            runs++
            val state = value as CountState
            val requested = if (state.visible) android.view.View.VISIBLE else android.view.View.GONE
            if (Hooks.allowRightNativeBind(this)) {
                Hooks.recordRightNativeVisibility(this, requested)
                visibility = requested
            } else visibility = android.view.View.GONE
            if (visibility != android.view.View.VISIBLE) return
            caption.text = state.count
        }
        override fun event(value: RightEvent) {}
        override fun release() {}
    }
    @Test fun internationalHiddenLikeAndCommentBindCountsBeforeRestoringTheirVisibility() {
        val oldNames = Hooks.gNames
        val oldPackage = Hooks.gPkg
        val oldVersion = Hooks.gTargetVersionCode
        val oldMaster = Hooks.gMasterOn
        val oldHidden = Hooks.rightHiddenForTest
        try {
            Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
            Hooks.gTargetVersionCode = 74332L
            Hooks.gMasterOn = true
            Hooks.rightHiddenForTest = true
            val method = HiddenCountView::class.java.getDeclaredMethod("h", RightState::class.java)
            for ((kind, count) in listOf("LIKE" to "5571", "COMMENT" to "195")) {
                val module = xyz.kejiyu.hongguo.MainHook()
                Hooks.gNames = oldNames.copy(rightBindingMethods = listOf(
                    "$kind|${HiddenCountView::class.java.name}|h|${RightState::class.java.name}"))
                Hooks.installRightBindingFix(module, javaClass.classLoader!!)
                val bind = module.hooks[method]
                assertNotNull("International $kind count binding hook must be installed", bind)
                val view = HiddenCountView(org.robolectric.RuntimeEnvironment.getApplication())
                val state = CountState(count)
                view.visibility = android.view.View.GONE
                requireNotNull(bind).intercept(object : io.github.libxposed.api.XposedInterface.Chain {
                    override val thisObject: Any = view
                    override val args: List<Any?> = listOf(state)
                    override fun proceed(): Any? { view.h(state); return null }
                })
                assertEquals(count, view.caption.text.toString())
                assertEquals(android.view.View.GONE, view.visibility)
                assertEquals(1, view.runs)
                assertNull(Hooks.rightBindingRecovery.bindingRoot())
                Hooks.rightHiddenForTest = false
                requireNotNull(bind).intercept(object : io.github.libxposed.api.XposedInterface.Chain {
                    override val thisObject: Any = view
                    override val args: List<Any?> = listOf(state)
                    override fun proceed(): Any? { view.h(state); return null }
                })
                assertEquals(android.view.View.VISIBLE, view.visibility)
                assertEquals(count, view.caption.text.toString())
                Hooks.rightHiddenForTest = true
            }
        } finally {
            Hooks.gNames = oldNames
            Hooks.gPkg = oldPackage
            Hooks.gTargetVersionCode = oldVersion
            Hooks.gMasterOn = oldMaster
            Hooks.rightHiddenForTest = oldHidden
            Hooks.gKnownRightControlViews.clear()
            Hooks.gSavedViewStates.clear()
            Hooks.rightBindingKinds.clear()
        }
    }

    @Test fun overseaNavigateMethodAcceptsFiveParameters() {
        assertEquals(listOf("route"), NewFeatureContracts.navigation(RenamedOverseaActivity::class.java, Tab::class.java).map { it.name })
    }
}

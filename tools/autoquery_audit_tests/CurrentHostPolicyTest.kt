package xyz.kejiyu.hongguo.hooks

private open class ParentMaskHolder { private val cover = android.view.View() }
private class CurrentMaskHolder : ParentMaskHolder() { private val cover = android.view.View() }
private open class OldTextHolder { private val text = "old" }
private class CurrentWrongTextHolder : OldTextHolder() { private val text = 1 }
private class FlagClearService { fun leave(value: Boolean) {} }
private class PairClearService { fun leave(value: Boolean, userAction: Boolean) {} }
private class AmbiguousClearService {
    fun leave(value: Boolean) {}
    fun leave(value: Boolean, userAction: Boolean) {}
}

fun main() {
    var checks = 0
    fun expect(value: Boolean, reason: String) { check(value) { reason }; checks++ }
    val loader = CurrentMaskHolder::class.java.classLoader
    val holder = CurrentMaskHolder::class.java.name
    val base = ParentMaskHolder::class.java.name
    val actual = TargetNames.CN.copy(shortHolder = holder, holderBaseS1 = base, shortControlsMethod = "",
        resolutionController = "", resolutionModelMethods = emptyList(), qualityCapsule = "")
    expect(ProfileInspector.criticalProblems(actual, loader).isEmpty(), "current native host does not require missing optional implementation families")
    expect("shortControlsMethod" in ProfileInspector.criticalProblems(actual.copy(shortControlsMethod = "missing"), loader),
        "assigned invalid control method is still rejected")
    expect("resolutionEngineField" in ProfileInspector.criticalProblems(actual.copy(resolutionController = "missing.Type"), loader),
        "assigned invalid resolution contract is still rejected")
    expect("qualityCapsule" in ProfileInspector.criticalProblems(actual.copy(qualityCapsule = "missing.Type"), loader),
        "assigned invalid quality UI contract is still rejected")
    expect(DexTargetValidation.problems(TargetOverride(shortHolder = holder, holderBaseS1 = base, shortMaskField = "cover"), loader).isEmpty(),
        "nearest native shadowed View field matches actual consumer lookup")
    val wrong = TargetOverride(shortHolder = CurrentWrongTextHolder::class.java.name, fullscreenWatchField = "text")
    expect("fullscreenWatchField" in DexTargetValidation.problems(wrong, loader), "wrong nearest field cannot be replaced by a convenient parent field")
    expect(AdaptiveUiContracts.clearMethod(FlagClearService::class.java)?.parameterCount == 1, "one-flag clear service supported")
    expect(AdaptiveUiContracts.clearMethod(PairClearService::class.java)?.parameterCount == 2, "current native two-flag clear service supported")
    expect(AdaptiveUiContracts.clearMethod(AmbiguousClearService::class.java) == null, "ambiguous clear service remains unresolved")
    val native = TargetOverride(hostUiFamily = "native_views", shortCleanManagerField = "service", shortCleanManagerMethod = "leave",
        fullscreenWatchField = "full", shortHolder = holder, holderBaseS1 = base)
    val coverage = native.coverageReport(TargetNames.CN_PACKAGE, 63599)
    expect(setOf("commentPromotionStateClass", "commentPromotionTextFields", "fullscreenWatchClass", "shortControlsMethod") == coverage.nativePaths.keys,
        "only proven native alternatives are exempted from newer implementation slots")
    expect("danmakuEntranceClass" in coverage.unresolved && "downloadConfigClass" in coverage.unresolved,
        "unconfirmed absence is not silently treated as unsupported or native")
    expect(native.copy(hostUiFamily = "unknown").coverageReport(TargetNames.CN_PACKAGE, 63599).nativePaths.isEmpty(),
        "unknown host cannot gain native exemptions from version number")
    expect(native.copy(shortCleanManagerMethod = null).coverageReport(TargetNames.CN_PACKAGE, 63599).nativePaths["shortControlsMethod"] == null,
        "missing replacement clear implementation is not exempted")
    val summary = native.hostSummary()
    expect("KMP" in summary && "仍待适配或确认" in summary, "native summary distinguishes alternate path from pending functionality")
    expect("shortControlsMethod" !in summary && "commentPromotionStateClass" !in summary, "user summary is by function, raw diagnostics stay in logs")
    expect("hostUiFamily" in DexTargetValidation.problems(native.copy(hostUiFamily = "invented"), loader),
        "unknown family tag invalidates cached profile")
    val mapped = TargetNames.applyOverride(TargetNames.CN, native, "any-detected-version")
    expect(mapped.hideIdNames.isEmpty() && mapped.progressIdNames.isEmpty() && mapped.rightContainerIdNames.isEmpty(),
        "native view host never inherits newer compressed resource aliases")
    expect(mapped.seriesToolbarProfile == "none", "native view host never inherits newer series toolbar layout recipe")
    expect(native.copy(hostUiFamily = "unknown").hostSummary().contains("仍待适配或确认"), "unknown host remains visibly pending")
    println("ALL $checks CURRENT HOST APPLICABILITY TESTS PASSED")
}

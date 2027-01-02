import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description='长按倍速覆盖、显示同步与来源跟踪回归，不安装宿主')
    parser.add_argument('--gradle-cache', type=Path, required=True)
    parser.add_argument('--source-root', type=Path, default=ROOT)
    args = parser.parse_args()
    hooks_source = ROOT / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    tested = args.source_root / 'app/src/main/kotlin/xyz/kejiyu/hongguo/hooks'
    cache = args.gradle_cache / 'caches/modules-2/files-2.1'

    def jar(group, artifact, version):
        files = list((cache / group / artifact / version).rglob('*.jar'))
        if len(files) != 1:
            raise ValueError((group, artifact, version))
        return str(files[0])

    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.1.0')
    compiler = ':'.join([jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.1.0'), stdlib,
                         jar('org.jetbrains.kotlin', 'kotlin-script-runtime', '2.1.0'),
                         jar('org.jetbrains.kotlin', 'kotlin-daemon-embeddable', '2.1.0'),
                         jar('org.jetbrains.intellij.deps', 'trove4j', '1.0.20200330'),
                         jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.6.4'),
                         jar('org.jetbrains', 'annotations', '13.0')])

    speed = (tested / 'logic/PlaybackSpeed.kt').read_text()
    begin = speed.index('internal const val SPEED_MIN')
    end = speed.index('internal fun Hooks.defaultSpeedSummary(', begin)
    format_speed = speed[begin:end]

    clock = '''package android.os

object SystemClock {
    @JvmStatic var now: Long = 10000L
    @JvmStatic fun uptimeMillis(): Long = now
}
'''

    fixture = r'''package xyz.kejiyu.hongguo.hooks

import android.os.SystemClock

class FakeEditor {
    val values = LinkedHashMap<String, Any?>()
    fun putFloat(key: String, value: Float): FakeEditor { values[key] = value; return this }
    fun apply() {}
}

class FakePrefs {
    val editor = FakeEditor()
    fun edit(): FakeEditor = editor
}

internal object Hooks {
    var gMasterOn = true
    var gLongPressSpeed = 0f
    var gLongPressHostSpeed = 0f
    var gLongPressSpeedUntil = 0L
    var gManualSpeedPriority = false
    var gDefaultSpeed = 1.0f
    var gPrefs: FakePrefs? = FakePrefs()
    const val LONG_PRESS_SPEED_PREF = "long_press_speed"
}

FORMAT_SPEED

fun main() {
    var count = 0
    fun expect(value: Boolean, title: String) { check(value) { title }; count++ }
    expect(normalizeLongPressSpeed(0f) == 0f, "zero keeps follow-native")
    expect(normalizeLongPressSpeed(-2f) == 0f, "negative keeps follow-native")
    expect(normalizeLongPressSpeed(Float.NaN) == 0f, "nan keeps follow-native")
    expect(normalizeLongPressSpeed(2.9f) == 2.9f, "custom decimal keeps typed value")
    expect(normalizeLongPressSpeed(9f) == 9f, "value above preset list keeps typed value")
    expect(normalizeLongPressSpeed(2.345f) == 2.35f, "value rounds to two decimals")
    expect(normalizeLongPressSpeed(0.02f) == 0.1f, "value below floor clamps to min")
    expect(normalizeLongPressSpeed(500f) == 100f, "huge value clamps to max")
    expect(normalizeLongPressSpeed(Float.POSITIVE_INFINITY) == 0f, "infinite keeps follow-native")
    expect(Hooks.normalizeDefaultSpeed(2.35f) == 2.35f, "default speed keeps custom value")
    expect(Hooks.normalizeDefaultSpeed(0f) == 1f, "default speed falls back to 1x")
    expect(Hooks.normalizeDefaultSpeed(500f) == 100f, "default speed clamps to max")
    expect(Hooks.normalizeDefaultSpeed(Float.NaN) == 1f, "default speed rejects nan")
    expect(formatSpeedValue(4.2f) == "4.2x", "format keeps custom long press speed")
    expect(formatSpeedValue(2.35f) == "2.35x", "format keeps two decimals")
    expect(formatSpeedValue(3f) == "3.0x", "format keeps integer style")
    expect(Hooks.formatSpeed(2f) == "2.0x", "default speed format unchanged")
    expect(parseSpeedInput("2.35") == 2.35f, "typed decimal is accepted")
    expect(parseSpeedInput(" 2.3x ") == 2.3f, "trailing x and spaces are tolerated")
    expect(parseSpeedInput("2,5") == 2.5f, "comma decimal is accepted")
    expect(parseSpeedInput("0.1") == 0.1f, "min boundary is accepted")
    expect(parseSpeedInput("100") == 100f, "max boundary is accepted")
    expect(parseSpeedInput("0") == null, "zero input is rejected")
    expect(parseSpeedInput("0.05") == null, "below min is rejected")
    expect(parseSpeedInput("101") == null, "above max is rejected")
    expect(parseSpeedInput("abc") == null, "non numeric is rejected")
    expect(parseSpeedInput("") == null, "empty text is rejected")
    expect(parseSpeedInput(null) == null, "null text is rejected")
    Hooks.gLongPressSpeed = 3f
    expect(Hooks.longPressSpeedOverride("LONG_PRESS") == 300, "long press replaces native percent")
    expect(Hooks.longPressSpeedOverride("HORIZONTAL_DRAG") == null, "edge drag keeps native percent")
    expect(Hooks.longPressSpeedOverride("LONG_PRESS_RELEASE") == null, "release keeps native restore")
    expect(Hooks.longPressSpeedUiValue(2f) == null, "no ui rewrite before press")
    Hooks.recordLongPressSpeedOverride(200, 300)
    expect(Hooks.longPressSpeedUiValue(2f) == 3f, "long press ui shows configured speed")
    expect(Hooks.longPressSpeedUiValue(1.5f) == null, "unrelated speed value not rewritten")
    SystemClock.now += 701L
    expect(Hooks.longPressSpeedUiValue(2f) == null, "expired window stops rewriting")
    Hooks.recordLongPressSpeedOverride(200, 300)
    Hooks.clearLongPressSpeedUi()
    expect(Hooks.longPressSpeedUiValue(2f) == null, "release clears ui rewrite")
    expect(Hooks.longPressSpeedSummary() == "长按速度 3.0x", "summary shows configured speed")
    Hooks.saveLongPressSpeed(4.2f)
    expect(Hooks.gLongPressSpeed == 4.2f, "saving keeps the custom speed")
    expect(Hooks.gPrefs!!.editor.values[Hooks.LONG_PRESS_SPEED_PREF] == 4.2f, "saving persists custom speed")
    expect(Hooks.longPressSpeedSummary() == "长按速度 4.2x", "summary shows the custom speed")
    expect(Hooks.longPressSpeedOverride("LONG_PRESS") == 420, "custom speed drives the commit percent")
    expect(Hooks.gLongPressSpeedUntil == 0L, "saving clears ui window")
    Hooks.saveLongPressSpeed(0f)
    expect(Hooks.longPressSpeedSummary() == "跟随红果原生手势", "zero restores follow-native label")
    Hooks.gManualSpeedPriority = false
    Hooks.gLongPressSpeed = 0f
    expect(!Hooks.speedGestureTracked("LONG_PRESS"), "follow-native without priority tracks nothing")
    expect(!Hooks.speedGestureTracked("LONG_PRESS_RELEASE"), "release untracked without priority")
    Hooks.gLongPressSpeed = 3f
    expect(Hooks.speedGestureTracked("LONG_PRESS"), "long press override tracks press")
    expect(Hooks.speedGestureTracked("LONG_PRESS_RELEASE"), "long press override tracks release")
    expect(!Hooks.speedGestureTracked("HORIZONTAL_DRAG"), "drag stays untracked without priority")
    Hooks.gManualSpeedPriority = true
    expect(Hooks.speedGestureTracked("HORIZONTAL_DRAG"), "priority keeps tracking drag")
    Hooks.gMasterOn = false
    expect(Hooks.longPressSpeedOverride("LONG_PRESS") == null, "master off disables override")
    expect(!Hooks.speedGestureTracked("LONG_PRESS") || Hooks.gManualSpeedPriority, "master off does not force tracking")
    Hooks.gMasterOn = true
    Hooks.gLongPressSpeed = 5f
    expect(Hooks.longPressSpeedPercent() == 500, "percent uses rounded option value")
    expect(normalizeLongPressSpeed(Hooks.gLongPressSpeed) == 5f, "five times option is supported")
    Hooks.gLongPressSpeed = 2.35f
    expect(Hooks.longPressSpeedPercent() == 235, "custom percent keeps typed decimals")
    Hooks.gLongPressSpeed = 12.5f
    expect(Hooks.longPressSpeedPercent() == 1250, "percent above five times still works")
    expect(Hooks.longPressSpeedSummary() == "长按速度 12.5x", "summary shows speed above five times")
    val speed_source = java.io.File(Paths.SPEED).readText()
    expect("longPressSpeedOverride(source)" in speed_source, "commit hook asks for long press override")
    expect("args[0] = fixedPercent" in speed_source, "commit hook rewrites native percent")
    expect("recordLongPressSpeedOverride(hostPercent, fixedPercent)" in speed_source, "commit hook records host percent")
    expect("clearLongPressSpeedUi()" in speed_source, "release clears long press display window")
    expect("longPressSpeedUiValue(chain.getArg(0) as? Float)" in speed_source, "ui hook rewrites displayed speed")
    expect("longPressSpeedTips" in speed_source, "tips view hook installed")
    expect("if (!longPressSpeedSelected()) return@Hooker chain.proceed()" in speed_source, "tips hook only runs when long press speed set")
    expect("applyTips.invoke(chain.thisObject, speed, null)" in speed_source, "tips text uses reported effective speed")
    val editors_source = java.io.File(Paths.EDITORS).readText()
    expect(editors_source.split("customSpeedInputRow(").size - 1 == 3, "both editors plus helper build the custom input row")
    expect("parseSpeedInput(input.text?.toString())" in editors_source, "custom row parses the typed speed")
    expect("saveDefaultSpeedValue(value)" in editors_source, "custom default speed saves the typed value")
    expect("saveLongPressSpeed(value)" in editors_source, "custom long press speed saves the typed value")
    expect("scheduleDefaultSpeedApply(\"custom-input\")" in editors_source, "custom default speed applies right away")
    expect("默认倍速自定义输入" in editors_source, "custom default speed logs the typed value")
    expect("长按倍速自定义输入" in editors_source, "custom long press speed logs the typed value")
    val logic_source = java.io.File(Paths.LOGIC).readText()
    expect("if (!gMasterOn || !gDefaultSpeedOn || !speedGestureTracked(source)) return action()" in logic_source,
        "manual tracking respects long press override")
    expect("if (!gManualSpeedPriority && normalizeLongPressSpeed(gLongPressSpeed) <= 0f) return false" in logic_source,
        "manual speed state accepts long press override")
    println("ALL $count LONG PRESS SPEED CHECKS PASSED")
}
'''

    fixture = fixture.replace('FORMAT_SPEED', format_speed)

    with tempfile.TemporaryDirectory(prefix='hongguo-longpress-speed-') as temp:
        work = Path(temp)
        (work / 'Clock.kt').write_text(clock)
        (work / 'Paths.kt').write_text(
            'package xyz.kejiyu.hongguo.hooks\n\nobject Paths {\n'
            '    const val SPEED = "' + str(tested / 'install/SpeedHooks.kt') + '"\n'
            '    const val LOGIC = "' + str(tested / 'logic/PlaybackSpeed.kt') + '"\n'
            '    const val EDITORS = "' + str(tested / 'logic/PlaybackEditors.kt') + '"\n'
            '}\n')
        (work / 'Fixture.kt').write_text(fixture)
        subprocess.run(['java', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-nowarn',
                        '-no-stdlib', '-no-reflect', '-classpath', stdlib, '-d', str(work / 'classes'),
                        str(work / 'Clock.kt'), str(work / 'Paths.kt'), str(work / 'Fixture.kt'),
                        str(tested / 'logic/LongPressSpeed.kt')], check=True)
        subprocess.run(['java', '-cp', str(work / 'classes') + ':' + stdlib,
                        'xyz.kejiyu.hongguo.hooks.FixtureKt'], check=True)
    assert hooks_source.exists()


if __name__ == '__main__':
    main()

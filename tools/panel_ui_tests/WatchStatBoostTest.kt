package xyz.kejiyu.hongguo.hooks

import org.junit.Assert.*
import org.junit.Test
import io.github.libxposed.api.XposedInterface

class WatchStatBoostTest {
    class Record {
        @JvmField var q = "100"
        @JvmField var n = "200"
        @JvmField var o = "300"
    }
    class Other {
        @JvmField var q = "100"
    }
    class TimeOnly {
        @JvmField var q = "100"
    }
    class OddRatios {
        @JvmField var q = "100"
        @JvmField var n = "0"
        @JvmField var o = "not-a-number"
    }
    class TypedRatio {
        @JvmField var q = "100"
        @JvmField var n = 200
        @JvmField var o = "300"
    }
    class RoundingRecord {
        @JvmField var q = "101"
        @JvmField var n = "101"
        @JvmField var o = "101"
    }
    @Test fun changesOnlyCopiedCumulativeTime() {
        val source = Record()
        val copy = WatchStatBoost.copyRecord(source, 2f, Record::class.java) as Record
        assertNotSame(source, copy)
        assertEquals("200", copy.q)
        assertEquals("400", copy.n)
        assertEquals("600", copy.o)
        assertEquals("100", source.q)
        assertEquals("200", source.n)
        assertEquals("300", source.o)
    }
    @Test fun ratioFieldsRoundWithSameFactor() {
        val source = RoundingRecord()
        val copy = WatchStatBoost.copyRecord(source, 1.5f, RoundingRecord::class.java) as RoundingRecord
        assertEquals("152", copy.q)
        assertEquals("152", copy.n)
        assertEquals("152", copy.o)
        assertEquals("101", source.q)
        assertEquals("101", source.n)
        assertEquals("101", source.o)
    }
    @Test fun missingRatioFieldsStillScaleTime() {
        val source = TimeOnly()
        val copy = WatchStatBoost.copyRecord(source, 2f, TimeOnly::class.java) as TimeOnly
        assertNotSame(source, copy)
        assertEquals("200", copy.q)
        assertEquals("100", source.q)
    }
    @Test fun invalidRatioFieldsKeepOriginalWhileTimeScales() {
        val odd = OddRatios()
        val oddCopy = WatchStatBoost.copyRecord(odd, 2f, OddRatios::class.java) as OddRatios
        assertEquals("200", oddCopy.q)
        assertEquals("0", oddCopy.n)
        assertEquals("not-a-number", oddCopy.o)
        assertEquals("0", odd.n)
        assertEquals("not-a-number", odd.o)

        val negative = OddRatios().apply { n = "-5"; o = Long.MAX_VALUE.toString() }
        val negativeCopy = WatchStatBoost.copyRecord(negative, 2f, OddRatios::class.java) as OddRatios
        assertEquals("200", negativeCopy.q)
        assertEquals("-5", negativeCopy.n)
        assertEquals(Long.MAX_VALUE.toString(), negativeCopy.o)

        val typed = TypedRatio()
        val typedCopy = WatchStatBoost.copyRecord(typed, 2f, TypedRatio::class.java) as TypedRatio
        assertEquals("200", typedCopy.q)
        assertEquals(200, typedCopy.n)
        assertEquals("600", typedCopy.o)
    }
    @Test fun exactModelAndNoOpInputsPassThrough() {
        assertNull(WatchStatBoost.copyRecord(Other(), 2f, Record::class.java))
        assertNull(WatchStatBoost.copyRecord(Record(), 1f, Record::class.java))
        assertNull(WatchStatBoost.copyRecord(Record().apply { q = "invalid" }, 2f, Record::class.java))
        assertNull(WatchStatBoost.copyRecord(Record().apply { q = Long.MAX_VALUE.toString() }, 5f, Record::class.java))
    }
    @Test fun allPreferenceTypesAreBounded() {
        assertEquals(1f, WatchStatBoost.factor(true), 0f)
        assertEquals(1f, WatchStatBoost.factor(Float.NaN), 0f)
        assertEquals(5f, WatchStatBoost.factor(100L), 0f)
        assertEquals(3f, WatchStatBoost.factor("3"), 0f)
        assertEquals(2f, WatchStatBoost.factor(2), 0f)
    }
    @Test fun hostFailureIsNotRetried() {
        var count = 0
        val failure = IllegalStateException("host failure")
        val chain = object : XposedInterface.Chain {
            override val thisObject: Any = this
            override val args: List<Any?> = listOf(listOf(Record()))
            override fun proceed(): Any? { count++; throw failure }
            override fun proceed(args: Array<Any?>): Any? { count++; throw failure }
        }
        val actual = runCatching { WatchStatBoost.dispatch(chain, Record::class.java, 2f) }.exceptionOrNull()
        assertSame(failure, actual)
        assertEquals(1, count)
    }
}

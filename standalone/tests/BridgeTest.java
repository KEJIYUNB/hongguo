import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import xyz.kejiyu.hongguo.standalone.StaticBridge;

public final class BridgeTest {
    static int originals;
    static int calls;
    static final List<String> order = new ArrayList<>();
    public static int value(int number) { originals++; return number + 1; }
    public static String text(String value) { return value; }
    public static void main(String[] args) throws Throwable {
        StaticBridge.initialize(BridgeTest.class.getClassLoader(), text -> { });
        Method method = BridgeTest.class.getMethod("value", int.class);
        XposedInterface.HookHandle before = StaticBridge.register(method, "arguments", 100,
                XposedInterface.ExceptionMode.PROTECTIVE, chain -> {
                    order.add("before");
                    Object value = chain.proceed(new Object[]{(Integer) chain.getArg(0) * 2});
                    order.add("after");
                    return (Integer) value + 10;
                });
        XposedInterface.HookHandle lower = StaticBridge.register(method, "lower", 0,
                XposedInterface.ExceptionMode.PROTECTIVE, chain -> {
                    order.add("lower");
                    return chain.proceed();
                });
        Object value = StaticBridge.invoke(method, null, new Object[]{3}, (target, values) -> value((Integer) values[0]));
        check(value.equals(17), "参数替换和返回值修改");
        check(originals == 1, "原方法调用一次");
        check(order.equals(Arrays.asList("before", "lower", "after")), "优先级和后处理顺序");
        before.replaceHook(chain -> 42);
        check(StaticBridge.invoke(method, null, new Object[]{1}, (target, values) -> value(1)).equals(42), "跳过原方法");
        check(originals == 1, "跳过不重复执行");
        before.unhook();
        lower.unhook();
        check(StaticBridge.invoke(method, null, new Object[]{2}, (target, values) -> value(2)).equals(3), "取消Hook");
        XposedInterface.HookHandle safe = StaticBridge.register(method, "protect", 0,
                XposedInterface.ExceptionMode.PROTECTIVE, chain -> { throw new IllegalStateException("callback"); });
        check(StaticBridge.invoke(method, null, new Object[]{8}, (target, values) -> value(8)).equals(9), "回调异常继续原调用");
        safe.unhook();
        RuntimeException original = new RuntimeException("original");
        XposedInterface.HookHandle rethrow = StaticBridge.register(method, "rethrow", 0,
                XposedInterface.ExceptionMode.PROTECTIVE, chain -> chain.proceed());
        try {
            StaticBridge.invoke(method, null, new Object[]{0}, (target, values) -> { throw original; });
            throw new AssertionError("原异常丢失");
        } catch (RuntimeException caught) {
            check(caught == original, "原异常身份保留");
        }
        rethrow.unhook();
        safe = StaticBridge.register(method, "after-error", 0, XposedInterface.ExceptionMode.PROTECTIVE, chain -> {
            chain.proceed();
            throw new IllegalStateException("after");
        });
        int previous = originals;
        check(StaticBridge.invoke(method, null, new Object[]{5}, (target, values) -> value(5)).equals(6), "后处理异常保留原返回值");
        check(originals == previous + 1, "后处理异常不重跑原方法");
        safe.unhook();
        System.out.println("PASS " + calls + " bridge checks");
    }
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        calls++;
    }
}

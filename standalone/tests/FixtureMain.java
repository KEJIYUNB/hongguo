import fixture.Fixture;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import xyz.kejiyu.hongguo.standalone.StaticBridge;

public final class FixtureMain {
    static int checks;
    static int constructed;
    public static void main(String[] args) throws Throwable {
        StaticBridge.initialize(Fixture.class.getClassLoader(), message -> { });
        Constructor<Fixture> ctor = Fixture.class.getConstructor(int.class);
        XposedInterface.HookHandle constructorHook = StaticBridge.register(ctor, "constructor", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> {
                    check(((Integer) chain.getArg(0)) == 5, "constructor original input");
                    check(((Fixture) chain.getThisObject()).seed == 8, "constructor after body");
                    constructed++;
                    return chain.proceed();
                });
        Fixture target = new Fixture(5);
        check(constructed == 1, "constructor hook executes");
        constructorHook.unhook();
        check(target.add(1, 2) == 11, "unhooked fast path");
        check(Fixture.wide(7L, 2.0) == 9L, "wide fast path");
        Method add = Fixture.class.getMethod("add", int.class, int.class);
        XposedInterface.HookHandle handle = StaticBridge.register(add, "add", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> (Integer) chain.proceed(new Object[]{2, 4}) * 2);
        check(target.add(1, 1) == 28, "real dex call to hook and modified original");
        handle.unhook();
        check(target.add(1, 1) == 10, "real dex unhook");
        handle = StaticBridge.register(Fixture.class.getMethod("wide", long.class, double.class), "wide", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> (Long) chain.proceed() + 100L);
        check(Fixture.wide(4L, 3.0) == 107L, "long/double parameter boxing");
        handle.unhook();
        handle = StaticBridge.register(Fixture.class.getMethod("echo", String.class), "ref", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> "hook:" + chain.proceed());
        check(target.echo("x").equals("hook:x8"), "reference return");
        handle.unhook();
        handle = StaticBridge.register(Fixture.class.getMethod("flag", boolean.class), "boolean", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> true);
        check(target.flag(true), "primitive boolean return");
        handle.unhook();
        handle = StaticBridge.register(Fixture.class.getMethod("fraction", double.class), "double", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> (Double) chain.proceed() + 0.5);
        check(target.fraction(1.25) == 3.0, "double return");
        handle.unhook();
        handle = StaticBridge.register(Fixture.class.getMethod("assign", int.class), "void", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> chain.proceed(new Object[]{19}));
        target.assign(1);
        check(target.seed == 19, "void original and modified parameter");
        handle.unhook();
        Method secret = Fixture.class.getDeclaredMethod("secret", int.class);
        handle = StaticBridge.register(secret, "private", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> (Integer) chain.proceed() + 10);
        check(target.privateCall(1) == 15, "private invoke-direct");
        handle.unhook();
        handle = StaticBridge.register(Fixture.class.getMethod("locked", int.class), "locked", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> (Integer) chain.proceed() + 1);
        check(target.locked(1) == 3, "synchronized wrapper");
        handle.unhook();
        handle = StaticBridge.register(Fixture.class.getMethod("fail"), "throw", 0,
                XposedInterface.ExceptionMode.PASSTHROUGH, chain -> chain.proceed());
        try {
            target.fail();
            throw new AssertionError("original exception swallowed");
        } catch (IllegalStateException failure) {
            check(failure.getMessage().equals("fixture-original"), "original exception type and message");
        }
        handle.unhook();
        check(StaticBridge.declaredMethods(Fixture.class).length == 10, "renamed originals hidden from module reflection");
        System.out.println("PASS " + checks + " transformed DEX checks");
    }
    static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        checks++;
    }
}

package xyz.kejiyu.hongguo.standalone;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class StaticBridge {
    public interface Terminal {
        Object call(Object receiver, Object[] args) throws Throwable;
    }

    public interface Reporter {
        void report(String text);
    }

    private static final ConcurrentHashMap<Executable, List<Registration>> HOOKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Method> METHODS = new ConcurrentHashMap<>();
    private static final Set<String> ACTIVE = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final Set<String> FIRED = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static volatile ClassLoader hostLoader = StaticBridge.class.getClassLoader();
    private static volatile Reporter reporter;
    private static final ConcurrentHashMap<String, Method> ORIGINALS = new ConcurrentHashMap<>();

    private StaticBridge() {
    }

    public static void initialize(ClassLoader loader, Reporter output) {
        hostLoader = loader;
        reporter = output;
    }

    public static Method[] declaredMethods(Class<?> type) {
        return visibleMethods(type.getDeclaredMethods());
    }

    public static Method[] publicMethods(Class<?> type) {
        return visibleMethods(type.getMethods());
    }

    private static Method[] visibleMethods(Method[] methods) {
        List<Method> result = new ArrayList<>();
        for (Method method : methods) if (!method.getName().startsWith("$k$")) result.add(method);
        return result.toArray(new Method[0]);
    }

    public static String descriptor(Class<?> type) {
        if (type.isArray()) return type.getName().replace('.', '/');
        if (!type.isPrimitive()) return "L" + type.getName().replace('.', '/') + ";";
        if (type == void.class) return "V";
        if (type == boolean.class) return "Z";
        if (type == byte.class) return "B";
        if (type == char.class) return "C";
        if (type == short.class) return "S";
        if (type == int.class) return "I";
        if (type == long.class) return "J";
        if (type == float.class) return "F";
        return "D";
    }

    public static String key(Executable executable) {
        StringBuilder text = new StringBuilder(descriptor(executable.getDeclaringClass()));
        text.append("->").append(executable instanceof Constructor ? "<init>" : executable.getName()).append('(');
        for (Class<?> parameter : executable.getParameterTypes()) text.append(descriptor(parameter));
        return text.append(')').append(executable instanceof Method ? descriptor(((Method) executable).getReturnType()) : "V").toString();
    }

    public static String originalName(String key) {
        return "$k$" + Integer.toHexString(key.hashCode());
    }

    public static boolean instrumented(Executable executable) {
        try {
            executable.getDeclaringClass().getDeclaredMethod(originalName(key(executable)), executable.getParameterTypes());
            return true;
        } catch (NoSuchMethodException absent) {
            return false;
        }
    }

    public static Registration register(Executable executable, String id, int priority,
                                        XposedInterface.ExceptionMode mode, XposedInterface.Hooker hooker) {
        if (hooker == null) throw new NullPointerException("hooker");
        Registration result = new Registration(executable, id, priority, mode, hooker);
        synchronized (HOOKS) {
            List<Registration> copy = new ArrayList<>();
            List<Registration> current = HOOKS.get(executable);
            if (current != null) copy.addAll(current);
            copy.add(result);
            copy.sort(Comparator.comparingInt((Registration entry) -> entry.priority).reversed()
                    .thenComparingLong(entry -> entry.sequence));
            HOOKS.put(executable, Collections.unmodifiableList(copy));
            ACTIVE.add(key(executable));
        }
        return result;
    }

    public static boolean hasHooks(String key) {
        return ACTIVE.contains(key);
    }

    public static Object dispatch(String key, Object receiver, Object[] args) throws Throwable {
        Method wrapper = resolve(key);
        Method original = ORIGINALS.get(key);
        if (original == null) {
            original = wrapper.getDeclaringClass().getDeclaredMethod(originalName(key), wrapper.getParameterTypes());
            original.setAccessible(true);
            ORIGINALS.put(key, original);
        }
        Method targetMethod = original;
        return invoke(wrapper, receiver, args, (target, values) -> reflect(targetMethod, target, values));
    }

    public static Object callSystem(String key, Object receiver, Object[] args) throws Throwable {
        Method method = resolve(key);
        Object result = invoke(method, receiver, args, (target, values) -> reflect(method, target, values));
        if (key.equals("Landroid/app/Dialog;->show()V") && receiver instanceof android.app.Dialog) {
            ModuleHost.bindDialog((android.app.Dialog) receiver);
        }
        return result;
    }

    public static void constructed(String key, Object receiver, Object[] args) throws Throwable {
        if (!ACTIVE.contains(key)) return;
        int arrow = key.indexOf("->");
        Class<?> owner = load(key.substring(0, arrow));
        Constructor<?> constructor = owner.getDeclaredConstructor(parameters(key));
        invoke(constructor, receiver, args, (target, values) -> null);
    }

    public static Object invoke(Executable executable, Object receiver, Object[] args, Terminal terminal) throws Throwable {
        List<Registration> entries = HOOKS.get(executable);
        if (entries == null || entries.isEmpty()) return terminal.call(receiver, args);
        if (FIRED.add(key(executable))) report("hook 已执行 | " + key(executable));
        return next(executable, entries, 0, receiver, args, terminal);
    }

    private static Object next(Executable executable, List<Registration> entries, int index,
                               Object receiver, Object[] args, Terminal terminal) throws Throwable {
        if (index >= entries.size()) return terminal.call(receiver, args);
        Registration registration = entries.get(index);
        CallChain chain = new CallChain(executable, entries, index + 1, receiver, args, terminal);
        try {
            return registration.hooker.intercept(chain);
        } catch (Throwable failure) {
            if (registration.mode == XposedInterface.ExceptionMode.PASSTHROUGH || failure == chain.failure) throw failure;
            report("hook 回调异常 | id=" + registration.id + " | " + failure);
            if (!chain.proceeded) return chain.proceed();
            if (chain.failure != null) throw chain.failure;
            return chain.result;
        }
    }

    private static Object reflect(Method method, Object receiver, Object[] args) throws Throwable {
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException wrapper) {
            throw wrapper.getCause();
        }
    }

    private static Method resolve(String key) throws ReflectiveOperationException {
        Method cached = METHODS.get(key);
        if (cached != null) return cached;
        int arrow = key.indexOf("->");
        int paren = key.indexOf('(', arrow);
        Class<?> owner = load(key.substring(0, arrow));
        String name = key.substring(arrow + 2, paren);
        Class<?>[] types = parameters(key);
        Method method = null;
        for (Method candidate : owner.getDeclaredMethods()) {
            if (key(candidate).equals(key)) {
                method = candidate;
                break;
            }
        }
        if (method == null) {
            Class<?> returnType = load(key.substring(key.indexOf(')') + 1));
            for (Method candidate : owner.getMethods()) {
                if (candidate.getName().equals(name) && Arrays.equals(candidate.getParameterTypes(), types)
                        && candidate.getReturnType() == returnType) {
                    method = candidate;
                    break;
                }
            }
        }
        if (method == null) throw new NoSuchMethodException(key);
        if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isPublic(method.getDeclaringClass().getModifiers())) method.setAccessible(true);
        METHODS.put(key, method);
        return method;
    }

    private static Class<?>[] parameters(String key) throws ClassNotFoundException {
        List<Class<?>> result = new ArrayList<>();
        int pos = key.indexOf('(') + 1;
        int end = key.indexOf(')', pos);
        while (pos < end) {
            int start = pos;
            while (key.charAt(pos) == '[') pos++;
            if (key.charAt(pos) == 'L') pos = key.indexOf(';', pos) + 1;
            else pos++;
            result.add(load(key.substring(start, pos)));
        }
        return result.toArray(new Class<?>[0]);
    }

    private static Class<?> load(String type) throws ClassNotFoundException {
        switch (type) {
            case "V": return void.class;
            case "Z": return boolean.class;
            case "B": return byte.class;
            case "C": return char.class;
            case "S": return short.class;
            case "I": return int.class;
            case "J": return long.class;
            case "F": return float.class;
            case "D": return double.class;
            default: return Class.forName(type.startsWith("L") ? type.substring(1, type.length() - 1).replace('/', '.') : type.replace('/', '.'), false, hostLoader);
        }
    }

    private static void report(String text) {
        Reporter output = reporter;
        if (output != null) output.report(text);
    }

    public static final class Registration implements XposedInterface.HookHandle {
        private final Executable executable;
        private final String id;
        private final int priority;
        private final long sequence = SEQUENCE.getAndIncrement();
        private final XposedInterface.ExceptionMode mode;
        private volatile XposedInterface.Hooker hooker;

        Registration(Executable executable, String id, int priority, XposedInterface.ExceptionMode mode, XposedInterface.Hooker hooker) {
            this.executable = executable;
            this.id = id;
            this.priority = priority;
            this.mode = mode;
            this.hooker = hooker;
        }

        public Executable getExecutable() { return executable; }
        public String getId() { return id; }
        public XposedInterface.HookHandle replaceHook(XposedInterface.Hooker replacement) {
            if (replacement == null) throw new NullPointerException("replacement");
            hooker = replacement;
            return this;
        }
        public void unhook() {
            synchronized (HOOKS) {
                List<Registration> current = HOOKS.get(executable);
                if (current == null) return;
                List<Registration> copy = new ArrayList<>(current);
                copy.remove(this);
                if (copy.isEmpty()) { HOOKS.remove(executable); ACTIVE.remove(key(executable)); }
                else HOOKS.put(executable, Collections.unmodifiableList(copy));
            }
        }
    }

    private static final class CallChain implements XposedInterface.Chain {
        private final Executable executable;
        private final List<Registration> entries;
        private final int index;
        private final Object receiver;
        private final Object[] args;
        private final Terminal terminal;
        private boolean proceeded;
        private Object result;
        private Throwable failure;

        CallChain(Executable executable, List<Registration> entries, int index, Object receiver, Object[] args, Terminal terminal) {
            this.executable = executable;
            this.entries = entries;
            this.index = index;
            this.receiver = receiver;
            this.args = args;
            this.terminal = terminal;
        }

        public Executable getExecutable() { return executable; }
        public Object getThisObject() { return receiver; }
        public List<Object> getArgs() { return Collections.unmodifiableList(Arrays.asList(args)); }
        public Object getArg(int index) { return args[index]; }
        public Object proceed() throws Throwable { return proceedWith(receiver, args); }
        public Object proceed(Object[] values) throws Throwable { return proceedWith(receiver, values); }
        public Object proceedWith(Object target) throws Throwable { return proceedWith(target, args); }
        public Object proceedWith(Object target, Object[] values) throws Throwable {
            proceeded = true;
            try {
                result = next(executable, entries, index, target, values, terminal);
                failure = null;
                return result;
            } catch (Throwable error) {
                failure = error;
                throw error;
            }
        }
    }
}

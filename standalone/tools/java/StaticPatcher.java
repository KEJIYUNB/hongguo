import org.jf.dexlib2.*;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.iface.instruction.*;
import org.jf.dexlib2.iface.reference.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import org.jf.dexlib2.immutable.reference.*;
import org.jf.dexlib2.writer.pool.DexPool;
import org.jf.dexlib2.builder.*;
import org.jf.dexlib2.builder.instruction.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class StaticPatcher {
    static final String BRIDGE = "Lxyz/kejiyu/hongguo/standalone/StaticBridge;";
    static final String GEN = "Lxyz/kejiyu/hongguo/standalone/generated/Calls;";
    static final String SIGFORGE = "Lxyz/kejiyu/hongguo/standalone/SignatureForge;";
    static final String OWN_PREFIX = "Lxyz/kejiyu/hongguo/standalone/";
    static int sigWrites;
    static final Opcodes OPS = Opcodes.forApi(35);
    static final Set<String> SYSTEM = new HashSet<>(Arrays.asList(
        "Landroid/view/View;->setVisibility(I)V",
        "Landroid/view/View;->setLayoutParams(Landroid/view/ViewGroup$LayoutParams;)V",
        "Landroid/view/View;->setPadding(IIII)V",
        "Landroid/view/View;->setPaddingRelative(IIII)V",
        "Landroid/view/View;->setAlpha(F)V",
        "Landroid/view/View;->dispatchTouchEvent(Landroid/view/MotionEvent;)Z",
        "Landroid/view/View;->dispatchPointerEvent(Landroid/view/MotionEvent;)Z",
        "Landroid/view/ViewGroup;->addView(Landroid/view/View;)V",
        "Landroid/view/ViewGroup;->addView(Landroid/view/View;I)V",
        "Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V",
        "Landroid/view/ViewGroup;->addView(Landroid/view/View;ILandroid/view/ViewGroup$LayoutParams;)V",
        "Landroid/view/ViewGroup;->removeView(Landroid/view/View;)V",
        "Landroid/view/Window;->setAttributes(Landroid/view/WindowManager$LayoutParams;)V",
        "Landroid/view/Window;->setStatusBarColor(I)V",
        "Landroid/view/Window;->setNavigationBarColor(I)V",
        "Landroid/view/Window;->setFlags(II)V",
        "Landroid/view/Window;->addFlags(I)V",
        "Landroid/view/Window;->clearFlags(I)V",
        "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V",
        "Landroid/app/Dialog;->show()V",
        "Landroid/app/Dialog;->dismiss()V",
        "Landroid/app/Dialog;->dispatchTouchEvent(Landroid/view/MotionEvent;)Z"
    ));
    static final Map<String, ClassDef> CLASSES = new HashMap<>();
    static final Set<String> TARGETS = new HashSet<>();
    static final Map<String, ImmutableMethod> HELPERS = new LinkedHashMap<>();
    static final Set<String> SUPPORTED = new TreeSet<>();
    static int wrapped, constructors, redirects;

    static String key(MethodReference method) {
        StringBuilder out = new StringBuilder(method.getDefiningClass()).append("->").append(method.getName()).append('(');
        for (CharSequence type : method.getParameterTypes()) out.append(type);
        return out.append(')').append(method.getReturnType()).toString();
    }
    static String original(String key) { return "$k$" + Integer.toHexString(key.hashCode()); }
    static boolean wide(String type) { return type.equals("J") || type.equals("D"); }
    static boolean object(String type) { return type.startsWith("L") || type.startsWith("["); }
    static int words(List<String> types) { int count = 0; for (String t : types) count += wide(t) ? 2 : 1; return count; }
    static List<String> params(MethodReference method) {
        List<String> out = new ArrayList<>();
        for (CharSequence type : method.getParameterTypes()) out.add(type.toString());
        return out;
    }
    static ImmutableMethodReference ref(String owner, String name, List<String> params, String returns) {
        return new ImmutableMethodReference(owner, name, params, returns);
    }
    static String boxed(String type) {
        switch (type) {
            case "Z": return "Ljava/lang/Boolean;";
            case "B": return "Ljava/lang/Byte;";
            case "C": return "Ljava/lang/Character;";
            case "S": return "Ljava/lang/Short;";
            case "I": return "Ljava/lang/Integer;";
            case "J": return "Ljava/lang/Long;";
            case "F": return "Ljava/lang/Float;";
            case "D": return "Ljava/lang/Double;";
            default: throw new IllegalArgumentException(type);
        }
    }
    static String unbox(String type) {
        switch (type) {
            case "Z": return "booleanValue";
            case "B": return "byteValue";
            case "C": return "charValue";
            case "S": return "shortValue";
            case "I": return "intValue";
            case "J": return "longValue";
            case "F": return "floatValue";
            case "D": return "doubleValue";
            default: throw new IllegalArgumentException(type);
        }
    }
    static List<ImmutableMethodParameter> typed(List<String> params) {
        List<ImmutableMethodParameter> out = new ArrayList<>();
        for (String t : params) out.add(new ImmutableMethodParameter(t, Collections.emptySet(), null));
        return out;
    }
    static ImmutableMethodImplementation dispatchBody(String key, List<String> args, boolean isStatic, String returns, String action) {
        List<Instruction> out = new ArrayList<>();
        int count = words(args) + (isStatic ? 0 : 1);
        int registers = 6 + count;
        out.add(new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO, 0, new ImmutableStringReference(key)));
        if (isStatic) out.add(new ImmutableInstruction11n(Opcode.CONST_4, 1, 0));
        else out.add(new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 1, 6));
        out.add(new ImmutableInstruction21s(Opcode.CONST_16, 2, args.size()));
        out.add(new ImmutableInstruction22c(Opcode.NEW_ARRAY, 2, 2, new ImmutableTypeReference("[Ljava/lang/Object;")));
        int source = 6 + (isStatic ? 0 : 1);
        for (int index = 0; index < args.size(); index++) {
            String type = args.get(index);
            out.add(new ImmutableInstruction22x(object(type) ? Opcode.MOVE_OBJECT_FROM16 : wide(type) ? Opcode.MOVE_WIDE_FROM16 : Opcode.MOVE_FROM16, 4, source));
            if (!object(type)) {
                out.add(new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, 4, wide(type) ? 2 : 1,
                    ref(boxed(type), "valueOf", Collections.singletonList(type), boxed(type))));
                out.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 4));
            }
            out.add(new ImmutableInstruction21s(Opcode.CONST_16, 3, index));
            out.add(new ImmutableInstruction23x(Opcode.APUT_OBJECT, 4, 2, 3));
            source += wide(type) ? 2 : 1;
        }
        out.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 3, 0, 1, 2, 0, 0,
            ref(BRIDGE, action, Arrays.asList("Ljava/lang/String;", "Ljava/lang/Object;", "[Ljava/lang/Object;"), action.equals("constructed") ? "V" : "Ljava/lang/Object;")));
        if (returns.equals("V")) {
            out.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        } else {
            out.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
            out.add(new ImmutableInstruction21c(Opcode.CHECK_CAST, 0, new ImmutableTypeReference(object(returns) ? returns : boxed(returns))));
            if (!object(returns)) {
                out.add(new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, 0, 0, 0, 0, 0,
                    ref(boxed(returns), unbox(returns), Collections.emptyList(), returns)));
                out.add(new ImmutableInstruction11x(wide(returns) ? Opcode.MOVE_RESULT_WIDE : Opcode.MOVE_RESULT, 0));
            }
            out.add(new ImmutableInstruction11x(object(returns) ? Opcode.RETURN_OBJECT : wide(returns) ? Opcode.RETURN_WIDE : Opcode.RETURN, 0));
        }
        return new ImmutableMethodImplementation(registers, out, Collections.emptyList(), Collections.emptyList());
    }
    static ImmutableMethod method(Method method, String name, int flags, MethodImplementation body) {
        return new ImmutableMethod(method.getDefiningClass(), name, method.getParameters(), method.getReturnType(), flags,
            method.getAnnotations(), method.getHiddenApiRestrictions(), body);
    }
    static String systemKey(MethodReference method) {
        String signature = key(method).substring(method.getDefiningClass().length());
        String owner = method.getDefiningClass();
        Set<String> seen = new HashSet<>();
        while (owner != null && seen.add(owner)) {
            if (SYSTEM.contains(owner + signature)) return owner + signature;
            ClassDef definition = CLASSES.get(owner);
            if (definition != null) {
                for (Method declared : definition.getMethods()) {
                    if (key(declared).substring(owner.length()).equals(signature)) return null;
                }
            }
            owner = definition == null ? null : definition.getSuperclass();
        }
        return null;
    }
    static ImmutableMethodReference helper(MethodReference source, String action, String dispatchKey) {
        String id = action + ':' + dispatchKey;
        String name = "h" + Integer.toHexString(id.hashCode());
        List<String> args = new ArrayList<>();
        args.add("Ljava/lang/Object;");
        args.addAll(params(source));
        if (!HELPERS.containsKey(id)) {
            HELPERS.put(id, new ImmutableMethod(GEN, name, typed(args), action.equals("constructed") ? "V" : source.getReturnType(),
                AccessFlags.PUBLIC.getValue() | AccessFlags.STATIC.getValue(), Collections.emptySet(), Collections.emptySet(),
                dispatchBody(dispatchKey, params(source), false, action.equals("constructed") ? "V" : source.getReturnType(), action)));
        }
        return ref(GEN, name, args, action.equals("constructed") ? "V" : source.getReturnType());
    }
    static MethodImplementation callsites(MethodImplementation body) {
        MutableMethodImplementation copy = null;
        List<Instruction> instructions = new ArrayList<>();
        for (Instruction instruction : body.getInstructions()) instructions.add(instruction);
        for (int index = instructions.size() - 1; index >= 0; index--) {
            Instruction instruction = instructions.get(index);
            Opcode opcode = instruction.getOpcode();
            if (opcode != Opcode.INVOKE_VIRTUAL && opcode != Opcode.INVOKE_VIRTUAL_RANGE) continue;
            Reference reference = ((ReferenceInstruction) instruction).getReference();
            if (!(reference instanceof MethodReference)) continue;
            MethodReference invoked = (MethodReference) reference;
            String system = systemKey(invoked);
            if (system == null) continue;
            if (copy == null) copy = new MutableMethodImplementation(body);
            ImmutableMethodReference adapter = helper(invoked, "callSystem", system);
            if (instruction instanceof FiveRegisterInstruction) {
                FiveRegisterInstruction r = (FiveRegisterInstruction) instruction;
                copy.replaceInstruction(index, new BuilderInstruction35c(Opcode.INVOKE_STATIC, r.getRegisterCount(), r.getRegisterC(), r.getRegisterD(), r.getRegisterE(), r.getRegisterF(), r.getRegisterG(), adapter));
            } else {
                RegisterRangeInstruction r = (RegisterRangeInstruction) instruction;
                copy.replaceInstruction(index, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, r.getStartRegister(), r.getRegisterCount(), adapter));
            }
            SUPPORTED.add(system);
            redirects++;
        }
        return copy == null ? body : copy;
    }
    static MethodImplementation constructor(Method method, MethodImplementation body) {
        int count = words(params(method)) + 1;
        if (count > 255 || body.getRegisterCount() + count > 65535) return body;
        MutableMethodImplementation copy = new MutableMethodImplementation(body);
        ImmutableMethodReference adapter = helper(method, "constructed", key(method));
        int savedStart = body.getRegisterCount();
        for (int index = copy.getInstructions().size() - 1; index >= 0; index--) {
            if (copy.getInstructions().get(index).getOpcode() == Opcode.RETURN_VOID) {
                copy.addInstruction(index, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, savedStart, count, adapter));
            }
        }
        List<String> parameters = new ArrayList<>();
        parameters.add(method.getDefiningClass());
        parameters.addAll(params(method));
        int destination = savedStart - count;
        int source = savedStart;
        int prefix = 0;
        for (String parameter : parameters) {
            Opcode opcode = object(parameter) ? Opcode.MOVE_OBJECT_16 : wide(parameter) ? Opcode.MOVE_WIDE_16 : Opcode.MOVE_16;
            copy.addInstruction(prefix++, new BuilderInstruction32x(opcode, destination, source));
            int width = wide(parameter) ? 2 : 1;
            destination += width;
            source += width;
        }
        SUPPORTED.add(key(method));
        constructors++;
        return new ImmutableMethodImplementation(savedStart + count, copy.getInstructions(), copy.getTryBlocks(), copy.getDebugItems());
    }

    static MethodImplementation wrapper(Method method) {
        String key = key(method);
        List<String> parameters = params(method);
        boolean isStatic = AccessFlags.STATIC.isSet(method.getAccessFlags());
        int count = words(parameters) + (isStatic ? 0 : 1);
        List<Instruction> result = new ArrayList<>();
        result.add(new ImmutableInstruction31c(Opcode.CONST_STRING_JUMBO, 0, new ImmutableStringReference(key)));
        result.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                ref(BRIDGE, "hasHooks", Collections.singletonList("Ljava/lang/String;"), "Z")));
        result.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT, 1));
        List<Instruction> fast = new ArrayList<>();
        Opcode invoke = isStatic ? Opcode.INVOKE_STATIC_RANGE : Opcode.INVOKE_DIRECT_RANGE;
        fast.add(new ImmutableInstruction3rc(invoke, 6, count,
                ref(method.getDefiningClass(), original(key), parameters, method.getReturnType())));
        String returns = method.getReturnType();
        if (returns.equals("V")) fast.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        else {
            fast.add(new ImmutableInstruction11x(object(returns) ? Opcode.MOVE_RESULT_OBJECT : wide(returns) ? Opcode.MOVE_RESULT_WIDE : Opcode.MOVE_RESULT, 0));
            fast.add(new ImmutableInstruction11x(object(returns) ? Opcode.RETURN_OBJECT : wide(returns) ? Opcode.RETURN_WIDE : Opcode.RETURN, 0));
        }
        int skip = 2;
        for (Instruction instruction : fast) skip += instruction.getCodeUnits();
        result.add(new ImmutableInstruction21t(Opcode.IF_NEZ, 1, skip));
        result.addAll(fast);
        for (Instruction instruction : dispatchBody(key, parameters, isStatic, returns, "dispatch").getInstructions()) result.add(instruction);
        return new ImmutableMethodImplementation(6 + count, result, Collections.emptyList(), Collections.emptyList());
    }

    static ClassDef transform(ClassDef cls) {
        List<Method> out = new ArrayList<>();
        for (Method method : cls.getMethods()) {
            MethodImplementation body = method.getImplementation();
            if (body == null) { out.add(method); continue; }
            body = signatureCalls(body);
            body = callsites(body);
            if (method.getName().equals("<init>")) {
                out.add(method(method, method.getName(), method.getAccessFlags(), constructor(method, body)));
            } else if (!method.getName().startsWith("<") && !method.getName().startsWith("$k$")
                    && !AccessFlags.INTERFACE.isSet(cls.getAccessFlags())) {
                String key = key(method);
                int flags = method.getAccessFlags();
                int originalFlags = flags & ~(AccessFlags.SYNCHRONIZED.getValue() | AccessFlags.DECLARED_SYNCHRONIZED.getValue()
                        | AccessFlags.PUBLIC.getValue() | AccessFlags.PROTECTED.getValue());
                if (!AccessFlags.STATIC.isSet(flags)) originalFlags |= AccessFlags.PRIVATE.getValue();
                out.add(method(method, original(key), originalFlags, body));
                out.add(method(method, method.getName(), flags,
                    wrapper(method)));
                SUPPORTED.add(key);
                wrapped++;
            } else out.add(method(method, method.getName(), method.getAccessFlags(), body));
        }
        return new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), out);
    }
    static void writeShards(Path out, List<ClassDef> classes, int start) throws Exception {
        List<ClassDef> buffer = new ArrayList<>();
        int index = start;
        for (ClassDef cls : classes) {
            buffer.add(cls);
            if (buffer.size() >= 45) {
                DexPool.writeTo(out.resolve("classes" + index++ + ".dex").toString(), new ImmutableDexFile(OPS, buffer));
                buffer.clear();
            }
        }
        if (!buffer.isEmpty()) DexPool.writeTo(out.resolve("classes" + index + ".dex").toString(), new ImmutableDexFile(OPS, buffer));
    }
    static void module(Path input, Path output) throws Exception {
        DexFile dex = DexFileFactory.loadDexFile(input.toFile(), OPS);
        List<ClassDef> classes = new ArrayList<>();
        int changes = 0;
        for (ClassDef cls : dex.getClasses()) {
            List<Method> methods = new ArrayList<>();
            for (Method method : cls.getMethods()) {
                MethodImplementation body = method.getImplementation();
                if (body != null) {
                    body = callsites(body);
                }
                MutableMethodImplementation changed = null;
                if (body != null) {
                    List<Instruction> instructions = new ArrayList<>();
                    for (Instruction instruction : body.getInstructions()) instructions.add(instruction);
                    for (int index = instructions.size() - 1; index >= 0; index--) {
                        Instruction instruction = instructions.get(index);
                        if (!(instruction instanceof ReferenceInstruction)) continue;
                        Reference reference = ((ReferenceInstruction) instruction).getReference();
                        if (instruction.getOpcode() == Opcode.IGET_OBJECT && reference instanceof FieldReference) {
                            FieldReference field = (FieldReference) reference;
                            if (field.getDefiningClass().equals("Landroid/content/pm/ApplicationInfo;") && field.getName().equals("sourceDir")) {
                                if (changed == null) changed = new MutableMethodImplementation(body);
                                TwoRegisterInstruction registers = (TwoRegisterInstruction) instruction;
                                changed.replaceInstruction(index, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1,
                                    registers.getRegisterB(), 0, 0, 0, 0,
                                    ref("Lxyz/kejiyu/hongguo/standalone/RuntimePaths;", "sourceDir", Collections.singletonList("Landroid/content/pm/ApplicationInfo;"), "Ljava/lang/String;")));
                                changed.addInstruction(index + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, registers.getRegisterA()));
                                changes++;
                            }
                        }
                        if (instruction.getOpcode() == Opcode.INVOKE_VIRTUAL && reference instanceof MethodReference) {
                            MethodReference call = (MethodReference) reference;
                            if (call.getDefiningClass().equals("Ljava/lang/Class;") && call.getParameterTypes().isEmpty()
                                    && (call.getName().equals("getDeclaredMethods") || call.getName().equals("getMethods"))) {
                                if (changed == null) changed = new MutableMethodImplementation(body);
                                FiveRegisterInstruction registers = (FiveRegisterInstruction) instruction;
                                changed.replaceInstruction(index, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1,
                                    registers.getRegisterC(), 0, 0, 0, 0, ref(BRIDGE,
                                    call.getName().equals("getDeclaredMethods") ? "declaredMethods" : "publicMethods",
                                    Collections.singletonList("Ljava/lang/Class;"), "[Ljava/lang/reflect/Method;")));
                                changes++;
                            }
                        }
                    }
                }
                methods.add(changed == null ? method : method(method, method.getName(), method.getAccessFlags(), changed));
            }
            classes.add(new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods));
        }
        if (!HELPERS.isEmpty()) {
            classes.add(new ImmutableClassDef(GEN, AccessFlags.PUBLIC.getValue() | AccessFlags.FINAL.getValue(),
                    "Ljava/lang/Object;", Collections.emptyList(), null, Collections.emptySet(),
                    Collections.emptyList(), HELPERS.values()));
        }
        DexPool.writeTo(output.toString(), new ImmutableDexFile(OPS, classes));
        System.out.println("module callsite/reflection redirects=" + changes + " generatedHelpers=" + HELPERS.size());
    }

    static ImmutableMethodReference sigRef(String name, String returns) {
        return ref(SIGFORGE, name, Collections.singletonList(name.equals("signatures") ? "Landroid/content/pm/PackageInfo;" : "Landroid/content/pm/SigningInfo;"), returns);
    }
    static boolean sigTarget(Instruction instruction) {
        if (!(instruction instanceof ReferenceInstruction)) return false;
        Reference reference = ((ReferenceInstruction) instruction).getReference();
        Opcode opcode = instruction.getOpcode();
        if (opcode == Opcode.IGET_OBJECT && reference instanceof FieldReference) {
            FieldReference field = (FieldReference) reference;
            return field.getDefiningClass().equals("Landroid/content/pm/PackageInfo;") && field.getName().equals("signatures");
        }
        if (!(opcode == Opcode.INVOKE_VIRTUAL || opcode == Opcode.INVOKE_VIRTUAL_RANGE) || !(reference instanceof MethodReference)) return false;
        MethodReference method = (MethodReference) reference;
        if (!method.getDefiningClass().equals("Landroid/content/pm/SigningInfo;")) return false;
        String name = method.getName();
        return name.equals("getApkContentsSigners") || name.equals("getSigningCertificateHistory") || name.equals("hasMultipleSigners");
    }
    static boolean hasSignatureTarget(ClassDef cls) {
        for (Method method : cls.getMethods()) {
            MethodImplementation body = method.getImplementation();
            if (body == null) continue;
            for (Instruction instruction : body.getInstructions()) if (sigTarget(instruction)) return true;
        }
        return false;
    }
    static MethodImplementation signatureCalls(MethodImplementation body) {
        MutableMethodImplementation copy = null;
        List<Instruction> instructions = new ArrayList<>();
        for (Instruction instruction : body.getInstructions()) instructions.add(instruction);
        for (int index = instructions.size() - 1; index >= 0; index--) {
            Instruction instruction = instructions.get(index);
            if (!sigTarget(instruction)) continue;
            Opcode opcode = instruction.getOpcode();
            Reference reference = ((ReferenceInstruction) instruction).getReference();
            if (copy == null) copy = new MutableMethodImplementation(body);
            if (opcode == Opcode.IGET_OBJECT) {
                TwoRegisterInstruction registers = (TwoRegisterInstruction) instruction;
                int source = registers.getRegisterB();
                ImmutableMethodReference call = sigRef("signatures", "[Landroid/content/pm/Signature;");
                copy.replaceInstruction(index, source < 16
                        ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, source, 0, 0, 0, 0, call)
                        : new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, source, 1, call));
                copy.addInstruction(index + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, registers.getRegisterA()));
                sigWrites++;
                continue;
            }
            MethodReference method = (MethodReference) reference;
            String name = method.getName();
            String action = name.equals("getApkContentsSigners") ? "signers"
                    : name.equals("getSigningCertificateHistory") ? "history" : "multiple";
            ImmutableMethodReference call = sigRef(action, method.getReturnType());
            if (opcode == Opcode.INVOKE_VIRTUAL) {
                FiveRegisterInstruction registers = (FiveRegisterInstruction) instruction;
                if (registers.getRegisterCount() != 1) continue;
                int receiver = registers.getRegisterC();
                copy.replaceInstruction(index, receiver < 16
                        ? new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, receiver, 0, 0, 0, 0, call)
                        : new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, receiver, 1, call));
            } else {
                RegisterRangeInstruction registers = (RegisterRangeInstruction) instruction;
                copy.replaceInstruction(index, new BuilderInstruction3rc(Opcode.INVOKE_STATIC_RANGE, registers.getStartRegister(), 1, call));
            }
            sigWrites++;
        }
        return copy == null ? body : copy;
    }
    static ClassDef signatureClass(ClassDef cls) {
        List<Method> methods = new ArrayList<>();
        for (Method method : cls.getMethods()) {
            MethodImplementation body = method.getImplementation();
            methods.add(body == null ? method : method(method, method.getName(), method.getAccessFlags(), signatureCalls(body)));
        }
        return new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(), cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods);
    }

    public static void main(String[] args) throws Exception {
        if (args[0].equals("--module")) { module(Paths.get(args[1]), Paths.get(args[2])); return; }
        Path apk = Paths.get(args[0]);
        Path list = Paths.get(args[1]);
        Path output = Paths.get(args[2]);
        Files.createDirectories(output);
        TARGETS.addAll(Files.readAllLines(list, StandardCharsets.UTF_8));
        MultiDexContainer<?> container = DexFileFactory.loadDexContainer(apk.toFile(), OPS);
        List<String> names = new ArrayList<>(container.getDexEntryNames());
        for (String name : names) {
            DexFile dex = container.getEntry(name).getDexFile();
            for (ClassDef cls : dex.getClasses()) CLASSES.put(cls.getType(), cls);
        }
        Set<String> matched = new TreeSet<>();
        for (String target : TARGETS) {
            if (CLASSES.containsKey(target)) matched.add(target);
        }
        Set<String> descendants = new HashSet<>(matched);
        for (String target : matched) {
            String cursor = CLASSES.get(target).getSuperclass();
            for (int depth = 0; cursor != null && depth < 15; depth++) {
                ClassDef parent = CLASSES.get(cursor);
                if (parent == null || cursor.startsWith("Lkotlin/") || cursor.startsWith("Landroidx/")) break;
                descendants.add(cursor);
                cursor = parent.getSuperclass();
            }
        }
        for (String name : names) {
            List<ClassDef> changed = new ArrayList<>();
            List<ClassDef> unchanged = new ArrayList<>();
            for (ClassDef cls : container.getEntry(name).getDexFile().getClasses()) {
                if (descendants.contains(cls.getType())) changed.add(transform(cls));
                else if (!cls.getType().startsWith(OWN_PREFIX) && hasSignatureTarget(cls)) changed.add(signatureClass(cls));
                else unchanged.add(cls);
            }
            if (!changed.isEmpty()) {
                DexPool.writeTo(output.resolve(name).toString(), new ImmutableDexFile(OPS, unchanged));
                PATCHED.addAll(changed);
                System.out.println("patched " + name + " classes=" + changed.size());
            }
        }
        PATCHED.sort(Comparator.comparing(ClassDef::getType));
        PATCHED.add(new ImmutableClassDef(GEN, AccessFlags.PUBLIC.getValue() | AccessFlags.FINAL.getValue(), "Ljava/lang/Object;", Collections.emptyList(), null, Collections.emptySet(), Collections.emptyList(), HELPERS.values()));
        writeShards(output, PATCHED, names.size() + 2);
        Files.write(output.resolve("hooks.txt"), SUPPORTED, StandardCharsets.UTF_8);
        System.out.println("wrapped=" + wrapped + " constructors=" + constructors + " systemCalls=" + redirects + " classes=" + descendants.size() + " helpers=" + HELPERS.size() + " signatures=" + sigWrites);
    }
    static final List<ClassDef> PATCHED = new ArrayList<>();
}

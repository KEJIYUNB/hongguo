import java.io.BufferedInputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.ArrayList;
import java.util.zip.ZipFile;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;

public class HostContractInventory {
    static String clean(String value) {
        return value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r");
    }

    public static void main(String[] args) throws Exception {
        Set<String> owners = new HashSet<>(Arrays.asList(args).subList(2, args.length));
        try (ZipFile zip = new ZipFile(args[0]); PrintWriter out = new PrintWriter(args[1], StandardCharsets.UTF_8)) {
            for (var entry : Collections.list(zip.entries())) {
                if (!entry.getName().matches("classes[0-9]*\\.dex")) continue;
                var dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), new BufferedInputStream(zip.getInputStream(entry)));
                for (var type : dex.getClasses()) {
                    out.println("C\t" + type.getType() + "\t" + type.getSuperclass() + "\t" + type.getAccessFlags());
                    if (!owners.contains(type.getType())) continue;
                    for (var field : type.getFields()) {
                        out.println("F\t" + type.getType() + "\t" + field.getName() + "\t" + field.getType() + "\t" + field.getAccessFlags());
                    }
                    for (var method : type.getMethods()) {
                        Set<String> strings = new TreeSet<>();
                        var fieldRefs = new TreeSet<String>();
                        var calls = new ArrayList<String>();
                        var numbers = new ArrayList<String>();
                        if (Optional.ofNullable(method.getImplementation()).isPresent()) {
                            for (var instruction : method.getImplementation().getInstructions()) {
                                if (instruction instanceof WideLiteralInstruction) {
                                    numbers.add(Long.toString(((WideLiteralInstruction) instruction).getWideLiteral()));
                                }
                                if (!(instruction instanceof ReferenceInstruction)) continue;
                                var reference = ((ReferenceInstruction) instruction).getReference();
                                if (reference instanceof StringReference) strings.add(((StringReference) reference).getString());
                                if (reference instanceof FieldReference) fieldRefs.add(instruction.getOpcode().name() + " " + reference);
                                if (reference instanceof MethodReference) calls.add(reference.toString());
                            }
                        }
                        String proto = "(" + String.join("", method.getParameterTypes()) + ")" + method.getReturnType();
                        out.println("M\t" + type.getType() + "\t" + method.getName() + "\t" + proto + "\t" + method.getAccessFlags() +
                            "\t" + clean(String.join(" | ", fieldRefs)) + "\t" + clean(String.join(" | ", strings)) + "\t" + clean(String.join(" | ", calls)) + "\t" + String.join(",", numbers));
                    }
                }
            }
        }
    }
}

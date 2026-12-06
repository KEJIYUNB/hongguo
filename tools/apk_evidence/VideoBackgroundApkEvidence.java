import java.io.BufferedInputStream;
import java.util.Collections;
import java.util.zip.ZipFile;
import org.jf.dexlib2.AccessFlags;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.FieldReference;
import org.jf.dexlib2.iface.reference.MethodReference;

public class VideoBackgroundApkEvidence {
    public static void main(String[] args) throws Exception {
        String round = "Lcom/dragon/read/component/shortvideo/impl/v2/view/holder/RoundFrameLayout;";
        String data = "Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoData;";
        String holder = args[1].equals("cn") ? "Lgd5/b0;" : "Lx35/b0;";
        int roundCount = 0;
        int bindCount = 0;
        boolean layout = false;
        boolean attach = false;
        try (ZipFile zip = new ZipFile(args[0])) {
            for (var entry : Collections.list(zip.entries())) if (entry.getName().matches("classes[0-9]*\\.dex")) {
                try (var input = zip.getInputStream(entry)) {
                    var dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), new BufferedInputStream(input));
                    for (var type : dex.getClasses()) {
                        if (type.getType().equals(round)) {
                            if (!type.getSuperclass().equals("Landroid/widget/FrameLayout;")) throw new AssertionError("Round parent changed");
                            roundCount++;
                            for (var method : type.getMethods()) {
                                if (method.getName().equals("onLayout") && method.getParameterTypes().size() == 5) layout = true;
                                if (method.getName().equals("onAttachedToWindow") && method.getParameterTypes().isEmpty()) attach = true;
                            }
                        }
                        if (!type.getType().equals(holder)) continue;
                        for (var method : type.getMethods()) {
                            if (AccessFlags.STATIC.isSet(method.getAccessFlags()) || !method.getReturnType().equals("V") ||
                                method.getParameterTypes().size() != 1 || !method.getParameterTypes().get(0).equals(data)) continue;
                            bindCount++;
                            boolean parent = false;
                            boolean color = false;
                            boolean nativeData = false;
                            if (method.getImplementation() instanceof org.jf.dexlib2.iface.MethodImplementation)
                                for (var instruction : method.getImplementation().getInstructions()) if (instruction instanceof ReferenceInstruction) {
                                    var ref = ((ReferenceInstruction) instruction).getReference();
                                    if (ref instanceof MethodReference) {
                                        var call = (MethodReference) ref;
                                        if (call.getName().equals("getParent") && call.getDefiningClass().equals("Landroid/widget/FrameLayout;")) parent = true;
                                        if (call.getName().equals("setBackgroundColor") && call.getDefiningClass().equals("Landroid/view/View;")) color = true;
                                    }
                                    if (ref instanceof FieldReference) {
                                        var field = (FieldReference) ref;
                                        if (field.getDefiningClass().equals(data) && field.getName().equals("bgColorHex")) nativeData = true;
                                    }
                                }
                            if (!parent || !color || !nativeData) throw new AssertionError("Native background contract changed: " + method);
                            System.out.println("PASS " + args[1] + " native background bind " + method + " in " + entry.getName());
                        }
                    }
                }
            }
        }
        if (roundCount != 1 || bindCount != 1 || !layout || !attach) throw new AssertionError("Background class or bind is missing/ambiguous");
        System.out.println("PASS native RoundFrameLayout, parent backdrop, attach/layout and unique video-data bind; static evidence only");
    }
}

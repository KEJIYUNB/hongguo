import java.io.BufferedInputStream;
import java.util.*;
import java.util.zip.ZipFile;
import org.jf.dexlib2.AccessFlags;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;

public class FullscreenCommentApkEvidence {
    private static final String PREFIX = "Lcom/dragon/read/component/shortvideo/impl/fullscreen/";
    private static final String DATA = "Lcom/dragon/read/component/shortvideo/data/saas/video/SaasVideoData;";

    private static Method method(ClassDef type, String name, String... params) {
        List<Method> found = new ArrayList<>();
        for (var method : type.getMethods()) if (method.getName().equals(name) &&
            method.getParameterTypes().toString().equals(Arrays.asList(params).toString())) found.add(method);
        if (found.size() != 1) throw new AssertionError("Missing or ambiguous method " + type.getType() + "." + name);
        return found.get(0);
    }

    private static Set<String> references(Method method) {
        Set<String> result = new HashSet<>();
        if (method.getImplementation() instanceof org.jf.dexlib2.iface.MethodImplementation)
            for (var instruction : method.getImplementation().getInstructions())
                if (instruction instanceof ReferenceInstruction) result.add(((ReferenceInstruction) instruction).getReference().toString());
        return result;
    }

    private static void field(ClassDef type, String name, String expected) {
        int count = 0;
        for (var value : type.getFields()) if (value.getName().equals(name) && value.getType().equals(expected) &&
            !AccessFlags.STATIC.isSet(value.getAccessFlags())) count++;
        if (count != 1) throw new AssertionError("Field contract changed: " + type.getType() + "." + name);
    }

    public static void main(String[] args) throws Exception {
        boolean cn = args[1].equals("cn");
        String base = cn ? "Lgd5/a;" : "Lx35/a;";
        String parent = cn ? "Lgd5/p0;" : "Lx35/p0;";
        String registry = cn ? "Lkt4/a;" : "Llk4/a;";
        String iface = cn ? "Lzv4/a;" : "Lqm4/a;";
        String provider = cn ? "Liy4/d;" : "Luo4/d;";
        String event = cn ? "l" : "u";
        String dispatch = cn ? "G" : "K";
        String blocked = cn ? "m3" : "g3";
        String handler = PREFIX + "i$d;";
        String holder = PREFIX + "i;";
        String lock = PREFIX + "h;";
        String companion = PREFIX + "h$a;";
        String helperApi = "Lcom/dragon/read/component/shortvideo/impl/rightview/comment/ICommentDialogHelperApi;";
        String helper = "Lcom/dragon/read/component/shortvideo/impl/rightview/comment/CommentDialogHelper;";
        String utility = "Lcom/dragon/read/component/shortvideo/impl/rightview/comment/a;";
        String biz = cn ? "Lft4/b;" : "Lhk4/b;";
        String bizBase = cn ? "Let4/a;" : "Lgk4/a;";
        String style = cn ? "Lzv4/b;" : "Lqm4/b;";
        String request = cn ? "Lw95/l;" : "Lp05/l;";
        String nativeButton = cn ? "Ls35/f;" : PREFIX + "m;";
        String listener = cn ? "Ls35/d;" : "Lcu4/q2;";
        String resizeCallback = cn ? "Ls35/e;" : "Lcu4/n1;";
        String resize = "Lcom/dragon/read/widget/dialog/h;";
        String resizeInfo = "Lcom/dragon/read/widget/dialog/AdaptedToDialogInfo;";
        String resizeOwner = "Lcom/dragon/read/widget/dialog/u0;";
        String activeRight = "Lcom/dragon/read/component/shortvideo/impl/rightview/ShortSeriesRightView;";
        String commentUi = "Lcom/dragon/read/component/shortvideo/ssbiz/rightinteraction/comment/ui/a;";
        String vm = "Lcom/dragon/community/kmp_video_comment/VideoCommentListViewModel;";
        String listParam = cn ? "Lwu2/c;" : "Lro2/c;";
        String rightParam = cn ? "Lw95/d0;" : "Lp05/d0;";
        String uiRoot = cn ? "Ldi5/c;" : "Lj75/c;";
        String composeButton = cn ? "Lqg5/i;" : "Lu65/i;";
        String nativeButtonView = cn ? "Lqg5/n;" : "Lu65/n;";
        String listView = "Lcom/dragon/community/impl/list/a;";
        Set<String> targets = new HashSet<>(Set.of(base, parent, registry, handler, holder, lock, companion, provider,
            helperApi, helper, utility, biz, bizBase, style, request, nativeButton, listener, resizeCallback, resize,
            activeRight, commentUi, vm, listParam, uiRoot, composeButton, nativeButtonView, listView));
        Map<String, ClassDef> types = new HashMap<>();
        List<byte[]> backing = new ArrayList<>();
        try (ZipFile zip = new ZipFile(args[0])) {
            for (var entry : Collections.list(zip.entries())) if (entry.getName().matches("classes[0-9]*\\.dex")) {
                try (var input = zip.getInputStream(entry)) {
                    byte[] bytes = input.readAllBytes();
                    backing.add(bytes);
                    var dex = new DexBackedDexFile(Opcodes.getDefault(), bytes);
                    for (var type : dex.getClasses()) if (targets.contains(type.getType())) types.put(type.getType(), type);
                }
            }
            if (types.size() != targets.size()) throw new AssertionError("Missing fullscreen contract classes");
            field(types.get(base), "i", iface);
            field(types.get(base), "k", DATA);
            field(types.get(registry), "g", provider);
            field(types.get(lock), "a", "Z");
            if (!types.get(holder).getSuperclass().equals(parent)) throw new AssertionError("Fullscreen holder superclass changed");
            method(types.get(holder), "onBind", "Ljava/lang/Object;", "I");
            method(types.get(holder), "onAppear");
            method(types.get(holder), "release");
            method(types.get(provider), "getVideoData");
            Method lockGetter = method(types.get(companion), "a");
            if (!AccessFlags.STATIC.isSet(lockGetter.getAccessFlags()) || !lockGetter.getReturnType().equals(lock))
                throw new AssertionError("Lock getter changed");
            Set<String> nativeDoubleTap = references(method(types.get(handler), "onDoubleTap", "Landroid/view/MotionEvent;"));
            if (!nativeDoubleTap.contains(parent + "->" + blocked + "()Z")) throw new AssertionError("Native blocker changed");
            method(types.get(parent), blocked);
            Set<String> bridge = references(method(types.get(base), dispatch, "Landroid/os/Bundle;", "Ljava/lang/String;"));
            String eventInterface = cn ? "Lxv4/d;" : "Lom4/d;";
            if (!bridge.contains(eventInterface + "->" + event + "(Landroid/os/Bundle;Ljava/lang/String;)V"))
                throw new AssertionError("Holder no longer forwards native events");
            Set<String> bus = references(method(types.get(registry), event, "Landroid/os/Bundle;", "Ljava/lang/String;"));
            if (!bus.contains(eventInterface + "->" + event + "(Landroid/os/Bundle;Ljava/lang/String;)V"))
                throw new AssertionError("Registry no longer forwards events to native delegates");
            field(types.get(registry), "a", biz);
            field(types.get(bizBase), "bizContext", biz);
            field(types.get(helper), "activity", "Landroid/app/Activity;");
            field(types.get(request), "s", "Z");
            method(types.get(biz), cn ? "r" : "p", "Ljava/lang/Class;");
            method(types.get(base), "e");
            method(types.get(base), "h");
            method(types.get(registry), cn ? "z2" : "n0");
            method(types.get(style), "getType");
            method(types.get(helperApi), "isCommentDialogShowing");
            Method show = method(types.get(helperApi), "onShowCommentDialog", request,
                "Lcom/dragon/read/component/shortvideo/impl/rightview/comment/CommentDialogHelper$b;", "Z");
            int factories = 0;
            for (var nativeFactory : types.get(utility).getMethods()) {
                if (!nativeFactory.getReturnType().equals("V") || !AccessFlags.STATIC.isSet(nativeFactory.getAccessFlags()) ||
                    nativeFactory.getParameterTypes().size() != 23) continue;
                var params = nativeFactory.getParameterTypes();
                if (!params.get(9).equals("Landroid/app/Activity;") || !params.get(10).equals(provider) ||
                    !params.get(13).equals(DATA) || !params.get(16).equals(helperApi) || !params.get(18).equals("Z")) continue;
                if (!references(nativeFactory).contains(show.toString())) throw new AssertionError("Request factory does not invoke native comment service");
                boolean builds = references(nativeFactory).stream().anyMatch(ref -> ref.startsWith(request + "-><init>("));
                if (!builds) throw new AssertionError("No native request constructor");
                factories++;
            }
            if (factories != 1) throw new AssertionError("Missing unique 23-parameter native comment request factory");
            Method nativeShow = method(types.get(helper), "onShowCommentDialog", request,
                "Lcom/dragon/read/component/shortvideo/impl/rightview/comment/CommentDialogHelper$b;", "Z");
            Set<String> showRefs = references(nativeShow);
            if (!showRefs.contains(request + "->s:Z") || showRefs.stream().noneMatch(ref -> ref.contains("->adaptLandscapeFullScreenDialog(")))
                throw new AssertionError("Native landscape request flag/display adaptation changed");
            field(types.get(nativeButton), cn ? "a" : "d", biz);
            field(types.get(nativeButton), "b", cn ? "Lxv4/i;" : "Lom4/i;");
            field(types.get(nativeButton), cn ? "e" : "C", provider);
            method(types.get(listener), "onClick", "Landroid/view/View;");
            Set<String> clickRefs = references(method(types.get(listener), "onClick", "Landroid/view/View;"));
            if (cn) {
                field(types.get(nativeButton), "d", "Lac5/c;");
                Method nativeClick = method(types.get(nativeButton), "i", nativeButton, "Landroid/view/View;");
                if (!AccessFlags.STATIC.isSet(nativeClick.getAccessFlags()) || !clickRefs.contains(nativeClick.toString()))
                    throw new AssertionError("Native listener no longer delegates to complete comment button entry");
                Set<String> clickBody = references(nativeClick);
                if (clickBody.stream().noneMatch(ref -> ref.startsWith(utility + "->b(")) ||
                    !clickBody.contains(resizeCallback + "-><init>(" + nativeButton + ")V") ||
                    clickBody.stream().noneMatch(ref -> ref.contains("AdaptedToDialogInfo;-><init>(")))
                    throw new AssertionError("Native full click no longer connects comment request and resize notification");
                Set<String> onShow = references(method(types.get(resizeCallback), "onShow"));
                Set<String> onDismiss = references(method(types.get(resizeCallback), "onDismiss"));
                if (onShow.stream().noneMatch(ref -> ref.startsWith("Lcom/dragon/read/widget/dialog/h;->m(")) ||
                    onDismiss.stream().noneMatch(ref -> ref.startsWith("Lcom/dragon/read/widget/dialog/h;->h(")))
                    throw new AssertionError("Native resize show/dismiss lifecycle changed");
            } else {
                field(types.get(nativeButton), "B", "Lcom/dragon/read/component/shortvideo/impl/toplayer/CommentLayout;");
                field(types.get(nativeButton), "f", "Lcu4/n1;");
                if (!clickRefs.contains("Lcu4/n1;->a(J)V")) throw new AssertionError("Native click no longer uses page comment depend");
                method(types.get(listener), "<init>", nativeButton);
            }
            Set<String> adapter = references(method(types.get(helper), "adaptLandscapeFullScreenDialog", "Landroid/app/Dialog;",
                helper.substring(0, helper.length() - 1) + "$b;"));
            if (!adapter.contains("Landroid/app/Dialog;->setOnShowListener(Landroid/content/DialogInterface$OnShowListener;)V") ||
                !adapter.contains("Landroid/app/Dialog;->setOnDismissListener(Landroid/content/DialogInterface$OnDismissListener;)V"))
                throw new AssertionError("Landscape helper lost native show/dismiss listeners");
            String prepare = cn ? "Pg" : "uf";
            String progress = cn ? "L6" : "i6";
            String dismiss = cn ? "E0" : "x0";
            if (!references(method(types.get(resize), "a", resizeInfo, "I", "Z")).contains(resizeOwner + "->" + prepare + "(" + resizeInfo + ")V") ||
                !references(method(types.get(resize), "j", "F", "I")).contains(resizeOwner + "->" + progress + "(F" + resizeInfo + ")V") ||
                !references(method(types.get(resize), "g", "I", "Lcom/dragon/read/widget/dialog/AdaptedToDialogInfo$DialogType;")).contains(
                    resizeOwner + "->" + dismiss + "(" + resizeInfo + ")V"))
                throw new AssertionError("Native resize dispatcher contract changed");
            method(types.get(holder), prepare, resizeInfo);
            method(types.get(holder), dismiss, resizeInfo);
            Set<String> renderer = references(method(types.get(holder), cn ? "o4" : "h4", "F", "F", "F"));
            if (!renderer.containsAll(Set.of("Landroid/view/View;->setScaleX(F)V", "Landroid/view/View;->setScaleY(F)V",
                "Landroid/view/View;->setTranslationX(F)V")))
                throw new AssertionError("Native renderer no longer scales both axes and shifts horizontally");
            field(types.get(helper), "curRightView", rightParam);
            field(types.get(activeRight), "c", "Landroid/widget/FrameLayout;");
            field(types.get(activeRight), "e", cn ? "Lxv4/i;" : "Lom4/i;");
            field(types.get(activeRight), "f", biz);
            field(types.get(activeRight), "w", provider);
            field(types.get(activeRight), "n", commentUi);
            field(types.get(activeRight), "r", DATA);
            if (!references(method(types.get(helper), "onHolderSelected", rightParam, DATA)).contains(helper + "->curRightView:" + rightParam))
                throw new AssertionError("Helper no longer tracks native selected comment control");
            if (!references(method(types.get(helper), "getCurCommentCountData")).contains(helper + "->curRightView:" + rightParam))
                throw new AssertionError("Comment count no longer derives from selected control");
            method(types.get(uiRoot), "asView");
            if (!method(types.get(composeButton), "getOnClick").getReturnType().equals("Lkotlin/jvm/functions/Function0;") ||
                !method(types.get(nativeButtonView), "getOnClick").getReturnType().equals("Lkotlin/jvm/functions/Function0;"))
                throw new AssertionError("Native selected comment callback getter changed");
            if (!method(types.get(listView), "getKmpVideoListParam").getReturnType().equals(listParam))
                throw new AssertionError("Dialog list parameter identity cannot be verified");
            field(types.get(vm), "a", listParam);
            field(types.get(listParam), "a", "Ljava/lang/String;");
            field(types.get(listParam), "b", "Ljava/lang/String;");
            String automatic = cn ? "U1" : "G2";
            String manual = cn ? "o2" : "U2";
            if (!references(method(types.get(vm), automatic)).contains(vm + "->" + manual + "()Z"))
                throw new AssertionError("Automatic empty-list editor no longer delegates to separate manual editor");
            System.out.println("PASS " + args[1] + " selected native control owns comment count/data; empty-list auto editor separate from manual input");
            System.out.println("PASS " + args[1] + " native helper listeners and dispatcher preserve renderer aspect ratio, horizontal shift and dismiss restore");
            System.out.println("PASS " + args[1] + " same native fullscreen comment button owner/business/provider and complete OnClick path");
            System.out.println("PASS cn show/dismiss uses native resize notifications; oversea reuses original listener and page depend");
            System.out.println("PASS " + args[1] + " page-owned helper via business lookup; native factory builds request and calls onShowCommentDialog");
            System.out.println("PASS landscapeVideo flag reaches native landscape dialog adaptation; event broadcast alone is not display evidence");
            System.out.println("PASS native lock and blocker, onBind/onAppear/release signatures, onDoubleTap ownership; static evidence only");
        }
    }
}

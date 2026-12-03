import java.io.BufferedInputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;
import org.jf.dexlib2.AccessFlags;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.MethodImplementation;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.FieldReference;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.iface.reference.StringReference;

public class QueryMissApkEvidence {
    private static final Map<String,ClassDef> classes=new HashMap<>();
    private static boolean method(Method method,String result,String...params) {
        return method.getReturnType().equals(result)&&method.getParameterTypes().equals(List.of(params));
    }
    private static boolean instance(Method method) {
        return !AccessFlags.STATIC.isSet(method.getAccessFlags())&&!AccessFlags.ABSTRACT.isSet(method.getAccessFlags());
    }
    private static List<Method> methods(ClassDef type) {
        List<Method> result=new ArrayList<>();
        type.getMethods().forEach(result::add);
        return result;
    }
    private static boolean derives(String type,String parent) {
        for(int i=0;i<20&&type!=null;i++) {
            if(type.equals(parent))return true;
            ClassDef owner=classes.get(type);
            if(owner==null)return false;
            type=owner.getSuperclass();
        }
        return false;
    }
    private static Set<String> strings(Method method) {
        Set<String> result=new HashSet<>();
        if(method.getImplementation()!=null)for(var instruction:method.getImplementation().getInstructions()) {
            if(instruction instanceof ReferenceInstruction) {
                Object reference=((ReferenceInstruction)instruction).getReference();
                if(reference instanceof StringReference)result.add(((StringReference)reference).getString());
            }
        }
        return result;
    }
    private static boolean invokes(Method method,String name) {
        if(method.getImplementation()!=null)for(var instruction:method.getImplementation().getInstructions()) {
            if(instruction instanceof ReferenceInstruction) {
                Object reference=((ReferenceInstruction)instruction).getReference();
                if(reference instanceof MethodReference&&((MethodReference)reference).getName().equals(name))return true;
            }
        }
        return false;
    }
    private static void expect(Object actual,Object expected,String title) {
        if(!actual.equals(expected))throw new AssertionError(title+": actual="+actual+" expected="+expected);
        System.out.println("PASS "+title+" "+actual);
    }
    public static void main(String[] args)throws Exception {
        boolean cn=args[1].equals("cn");
        try(ZipFile zip=new ZipFile(args[0])) {
            for(var entry:Collections.list(zip.entries()))if(entry.getName().matches("classes[0-9]*\\.dex")) {
                try(var input=zip.getInputStream(entry)) {
                    var dex=DexBackedDexFile.fromInputStream(Opcodes.getDefault(),new BufferedInputStream(input));
                    for(var type:dex.getClasses())classes.put(type.getType(),type);
                }
            }
        }
        List<String> likes=new ArrayList<>(),notices=new ArrayList<>();
        for(ClassDef type:classes.values()) {
            List<Method> methods=methods(type);
            long pairs=methods.stream().filter(m->instance(m)&&method(m,"V","Lkotlin/Pair;")).count();
            if(derives(type.getType(),"Landroid/widget/FrameLayout;")&&pairs==1&&methods.stream().anyMatch(m->
                m.getName().equals("onDoubleTap")&&method(m,"Z","Landroid/view/MotionEvent;"))) {
                likes.add(type.getType()+"#"+methods.stream().filter(m->instance(m)&&method(m,"V","Lkotlin/Pair;")).findFirst().orElseThrow().getName());
            }
            long texts=0;
            for(var field:type.getInstanceFields())if(derives(field.getType(),"Landroid/widget/TextView;"))texts++;
            if(texts==1&&methods.stream().anyMatch(m->method(m,"Lcom/dragon/read/component/shortvideo/api/docker/viewmamanager/BizArea;"))&&
                methods.stream().anyMatch(m->method(m,"V","Landroid/os/Bundle;","Ljava/lang/String;"))&&
                methods.stream().anyMatch(m->method(m,"V","Lcom/ss/ttvideoengine/Resolution;","Lcom/ss/ttvideoengine/Resolution;")&&invokes(m,"showDefinitionFinishToast"))) {
                notices.add(type.getType());
            }
        }
        expect(likes,List.of(cn?"Lbv4/e;#c":"Lsl4/e;#a"),"unique native Pair/onDoubleTap view");
        expect(notices,List.of(cn?"Lch5/j;":"Lcu4/a3;"),"unique definition tip with own TextView and toast call");
        String adapter="Lcom/dragon/read/component/shortvideo/impl/v2/view/adapter/a;";
        String fragment="Lcom/dragon/read/component/shortvideo/impl/v2/ShortSeriesSingleFragment;";
        List<String> getters=new ArrayList<>(),factories=new ArrayList<>();
        for(var m:methods(classes.get(fragment)))if(instance(m)&&m.getParameterTypes().isEmpty()&&derives(m.getReturnType(),adapter)) {
            boolean reads=false,creates=false;
            if(m.getImplementation()!=null)for(var instruction:m.getImplementation().getInstructions()) {
                if(instruction instanceof ReferenceInstruction) {
                    Object ref=((ReferenceInstruction)instruction).getReference();
                    if(ref instanceof FieldReference&&derives(((FieldReference)ref).getType(),adapter))reads=true;
                    if(ref instanceof MethodReference&&((MethodReference)ref).getName().equals("<init>")&&derives(((MethodReference)ref).getDefiningClass(),adapter))creates=true;
                }
            }
            if(reads&&!creates)getters.add(m.getName());
            if(creates)factories.add(m.getName());
        }
        expect(getters,List.of(cn?"Bi":"eh"),"direct existing adapter getter");
        if(factories.isEmpty())throw new AssertionError("adapter factory evidence missing");
        System.out.println("PASS factory methods remain excluded "+factories);
        ClassDef model=classes.get(cn?"Lm36/f;":"Ltr5/f;");
        List<String> modelInts=new ArrayList<>();
        for(var f:model.getInstanceFields())if(f.getType().equals("I"))modelInts.add(f.getName());
        expect(modelInts.size(),3,"download model declares exactly three ints");
        ClassDef serializer=classes.get(cn?"Lm36/f$a;":"Ltr5/f$a;");
        Set<String> descriptorKeys=new HashSet<>();
        for(var m:serializer.getMethods())descriptorKeys.addAll(strings(m));
        for(String key:List.of("one_day_max_episode_limit","one_day_max_series_limit","total_max_series_limit")) {
            if(!descriptorKeys.contains(key))throw new AssertionError("descriptor key missing "+key);
        }
        if(methods(serializer).stream().noneMatch(m->m.getName().equals("deserialize")&&invokes(m,"decodeIntElement")))throw new AssertionError("int serializer missing");
        System.out.println("PASS actual download descriptor keys and int decoder");
        if(args.length>2) {
            var core=org.jf.dexlib2.DexFileFactory.loadDexFile(new File(args[2]),Opcodes.getDefault());
            int inherited=0;
            for(var type:core.getClasses())if(type.getType().equals("Ljava/lang/Object;"))for(var f:type.getInstanceFields())if(f.getType().equals("I"))inherited++;
            if(inherited<1)throw new AssertionError("ART monitor evidence missing");
            System.out.println("PASS Android Object adds "+inherited+" inherited int field(s), excluded by fixed mapper");
        }
        System.out.println("PASS "+args[1]+" current original APK static query evidence; not runtime Hook/UI validation");
    }
}

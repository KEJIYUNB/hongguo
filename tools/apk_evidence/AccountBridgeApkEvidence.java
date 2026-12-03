import java.io.BufferedInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipFile;
import org.jf.dexlib2.AccessFlags;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.MethodImplementation;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.FieldReference;
import org.jf.dexlib2.iface.reference.MethodReference;

public class AccountBridgeApkEvidence {
    private static final String OWNER="Lcom/dragon/read/hybrid/bridge/methods/getuserinfo/UserInfoResult;";
    private static final String MODEL="Lcom/dragon/read/user/model/VipInfoModel;";

    public static void main(String[] args) throws Exception {
        int builders=0;
        boolean model=false;
        try(ZipFile zip=new ZipFile(args[0])) {
            for(var entry:Collections.list(zip.entries()))if(entry.getName().matches("classes[0-9]*\\.dex")) {
                try(var input=zip.getInputStream(entry)) {
                    var dex=DexBackedDexFile.fromInputStream(Opcodes.getDefault(),new BufferedInputStream(input));
                    for(var type:dex.getClasses()) {
                        if(type.getType().equals(MODEL)) {
                            boolean expiry=false;
                            for(var field:type.getInstanceFields())if(field.getName().equals("expireTime")&&field.getType().equals("Ljava/lang/String;"))expiry=true;
                            if(!expiry)throw new AssertionError("Native expiry string field changed");
                            model=true;
                        }
                        if(!type.getType().equals(OWNER))continue;
                        for(Method method:type.getMethods()) {
                            if(!AccessFlags.STATIC.isSet(method.getAccessFlags())||!method.getParameterTypes().isEmpty()||
                                !method.getReturnType().equals(OWNER)||!(method.getImplementation() instanceof MethodImplementation))continue;
                            boolean expiry=false,parseLong=false,nativeModel=false,allModels=false;
                            List<String> refs=new ArrayList<>();
                            for(var instruction:method.getImplementation().getInstructions())if(instruction instanceof ReferenceInstruction) {
                                var ref=((ReferenceInstruction)instruction).getReference();
                                if(ref instanceof FieldReference) {
                                    var field=(FieldReference)ref;
                                    if(field.getDefiningClass().equals(MODEL)&&field.getName().equals("expireTime"))expiry=true;
                                }
                                if(ref instanceof MethodReference) {
                                    var call=(MethodReference)ref;
                                    if(call.getDefiningClass().equals("Ljava/lang/Long;")&&call.getName().equals("parseLong")&&
                                        call.getParameterTypes().equals(List.of("Ljava/lang/String;")))parseLong=true;
                                    if(call.getDefiningClass().equals("Lcom/dragon/read/component/biz/api/NsUserInfoDepend;")) {
                                        if(call.getName().equals("getVipInfoModel"))nativeModel=true;
                                        if(call.getName().equals("getAllVipInfo"))allModels=true;
                                    }
                                    if(call.getName().equals("getVipInfoModel")||call.getName().equals("getAllVipInfo")||call.getName().equals("parseLong"))refs.add(call.toString());
                                }
                            }
                            if(!expiry||!parseLong||!nativeModel||!allModels)throw new AssertionError("Account builder contract changed: "+method);
                            builders++;
                            System.out.println("PASS "+args[1]+" native userinfo builder "+method+" in "+entry.getName());
                            for(String ref:refs)System.out.println("  "+ref);
                        }
                    }
                }
            }
        }
        if(builders!=1||!model)throw new AssertionError("Expected one native account builder and expiry model");
        try {
            Long.parseLong("2099-12-31 23:59:59");
            throw new AssertionError("Old date unexpectedly accepted as timestamp");
        } catch(NumberFormatException expected) {
            System.out.println("PASS old module date text is incompatible with native timestamp parser");
        }
        System.out.println("PASS static account bridge evidence only; not target runtime/page acceptance");
    }
}

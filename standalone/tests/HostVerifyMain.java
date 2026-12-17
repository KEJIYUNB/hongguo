import dalvik.system.DexClassLoader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

public final class HostVerifyMain {
    public static void main(String[] args) throws Exception {
        ClassLoader loader = new DexClassLoader(args[0], args[2], null, HostVerifyMain.class.getClassLoader());
        List<String> targets = Files.readAllLines(Paths.get(args[1]));
        int verified = 0;
        int missingDependencies = 0;
        int rejected = 0;
        for (String target : targets) {
            String name = target.substring(1, target.length() - 1).replace('/', '.');
            try {
                Class<?> type = Class.forName(name, false, loader);
                type.getDeclaredMethods();
                type.getDeclaredConstructors();
                verified++;
            } catch (VerifyError failure) {
                rejected++;
                System.out.println("VERIFY_ERROR " + name + " " + failure);
            } catch (LinkageError failure) {
                missingDependencies++;
                System.out.println("DEPENDENCY_ERROR " + name + " " + failure);
            } catch (ClassNotFoundException failure) {
                rejected++;
                System.out.println("CLASS_MISSING " + name);
            }
        }
        System.out.println("HOST_VERIFY checked=" + targets.size() + " loaded=" + verified
                + " dependencyErrors=" + missingDependencies + " rejected=" + rejected);
        if (rejected != 0) throw new AssertionError("DEX verification failed");
    }
}

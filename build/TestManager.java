import java.io.File;
import java.nio.file.Path;
import java.util.List;

final class TestManager{
  public static void main(String[] args) throws Exception{
    var classes= DeployManager.classes();
    var tests= Build.out.resolve("manager_test");
    Build.fresh(tests);
    var path= classes+File.pathSeparator+DeployManager.modules+File.pathSeparator+Build.testJar;
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", tests.toString(), "-cp", path), Build.sources(Path.of("file_association_manager", "test"))));
    System.exit(Build.java(List.of("-ea", "--enable-native-access=ALL-UNNAMED", "-Dfileassociationmanager.pictures="+DeployManager.home.resolve("pictures"), "-Dfileassociationmanager.viewers="+Viewers.out, "-cp", tests+File.pathSeparator+path,
      "org.junit.platform.console.ConsoleLauncher", "execute", "--scan-class-path", tests.toString(), "--details=tree", "--disable-banner")));
  }
}

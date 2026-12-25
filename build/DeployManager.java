import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class DeployManager{
  static final Path home= Path.of("file_association_manager");
  static final String modules= Build.libraryJar+File.pathSeparator+Build.svgJar;
  static Path classes(){
    Build.library();
    var classes= Build.out.resolve("manager");
    Build.fresh(classes);
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", classes.toString(), "--module-path", modules), Build.sources(home.resolve("src"))));
    var src= home.resolve("src");
    Build.tree(src).stream().filter(p -> p.toString().endsWith(".txt")).forEach(p -> Build.copied(p, classes.resolve(src.relativize(p))));
    return classes;
  }
  public static void main(String[] args){
    var classes= classes();
    var jar= Build.out.resolve("file_association_manager.jar");
    Build.gone(jar);
    Build.tool("jar", List.of("--create", "--file", jar.toString(), "--main-class", "fileassociationmanager.Main", "-C", classes.toString(), "."));
    var icons= Build.out.resolve("manager_icons");
    var made= Build.java(List.of("--module-path", modules, "--add-modules", "com.github.weisj.jsvg,java.desktop", Path.of("build", "IconFiles.java").toString(), home.resolve("pictures").resolve("fearless.svg").toString(), icons.toString()));
    if (made != 0){ throw new Error(); }
    var icon= icons.resolve(Build.os.contains("win") ? "icon.ico" : Build.os.contains("mac") ? "icon.icns" : "icon.png");
    Build.gone(Build.out.resolve("file_association_manager"));
    var opener= icons.resolve("file_association_opener.properties");
    try{ Files.writeString(opener, "module=file_association_manager/fileassociationmanager.Opener\ndescription=File Association Manager\n"); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    Build.gone(Build.out.resolve("file_association_manager.app"));
    Build.tool("jpackage", List.of("--type", "app-image", "--name", "file_association_manager", "--description", "File Association Manager", "--dest", Build.out.toString(), "--icon", icon.toString(), "--add-launcher", "file_association_opener="+opener,
      "--java-options", "-ea", "--java-options", "--enable-native-access=fileassociations,file_association_manager", "--java-options", "-Dfileassociationmanager.pictures=$APPDIR", "--input", home.resolve("pictures").toString(),
      "--module-path", jar+File.pathSeparator+modules, "--module", "file_association_manager/fileassociationmanager.Main"));
  }
}

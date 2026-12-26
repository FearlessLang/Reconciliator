import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

final class DeployManager{
  static final Path home= Path.of("file_association_manager");
  static final String modules= Build.libraryJar+File.pathSeparator+Build.svgJar;
  static Path classes() throws Exception{
    Build.library();
    var classes= Build.out.resolve("manager");
    Build.fresh(classes);
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", classes.toString(), "--module-path", modules), Build.sources(home.resolve("src"))));
    Build.resources(home.resolve("src"), classes);
    return classes;
  }
  public static void main(String[] args) throws Exception{
    var classes= classes();
    var jar= Build.out.resolve("file_association_manager.jar");
    Build.gone(jar);
    Build.tool("jar", List.of("--create", "--file", jar.toString(), "--main-class", "fileassociationmanager.Main", "-C", classes.toString(), "."));
    var icons= Build.out.resolve("manager_icons");
    var made= Build.java(List.of("--module-path", modules, "--add-modules", "com.github.weisj.jsvg,java.desktop", Path.of("build", "IconFiles.java").toString(), home.resolve("pictures").resolve("fearless.svg").toString(), icons.toString()));
    if (made != 0){ throw new Error(); }
    var icon= icons.resolve(Build.os.contains("win") ? "icon.ico" : Build.os.contains("mac") ? "icon.icns" : "icon.png");
    Build.gone(Build.out.resolve("file_association_manager"));
    Build.gone(Build.out.resolve("file_association_manager.app"));
    var input= Build.out.resolve("manager_input");
    Build.fresh(input);
    for (var from : List.of(home.resolve("pictures"), Viewers.out)){
      for (var p : Build.tree(from).stream().skip(1).toList()){ Files.copy(p, input.resolve(from.relativize(p)), StandardCopyOption.COPY_ATTRIBUTES); }
    }
    var opener= Files.writeString(icons.resolve("file_association_opener.properties"), "module=file_association_manager/fileassociationmanager.Opener\ndescription=File Association Manager\n");
    Build.tool("jpackage", Build.with(Build.os.contains("mac") ? List.of("--add-launcher", "file_association_opener="+opener) : List.of(), List.of("--type", "app-image", "--name", "file_association_manager", "--description", "File Association Manager", "--dest", Build.out.toString(), "--icon", icon.toString(),
      "--java-options", "-ea", "--java-options", "--enable-native-access=fileassociations,file_association_manager", "--java-options", "-Dfileassociationmanager.pictures=$APPDIR", "--java-options", "-Dfileassociationmanager.viewers=$APPDIR", "--input", input.toString(),
      "--module-path", jar+File.pathSeparator+modules, "--module", "file_association_manager/fileassociationmanager.Main")));
  }
}

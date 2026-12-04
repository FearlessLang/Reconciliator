import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class DeployExample{
  public static void main(String[] args){
    Build.library();
    var classes= Build.out.resolve("example");
    Build.fresh(classes);
    var modules= Build.libraryJar+File.pathSeparator+Build.svgJar;
    Build.tool("javac", Build.with(List.of("--release", "22", "-d", classes.toString(), "--module-path", modules), Build.sources(Path.of("csv_example", "src"))));
    for (var icon : List.of("spreadsheet.svg", "database.svg")){
      try{ Files.copy(Path.of("csv_example", "src", "csvExample", icon), classes.resolve("csvExample").resolve(icon)); }
      catch (IOException e){ throw new UncheckedIOException(e); }
    }
    var jar= Build.out.resolve("csv_example.jar");
    jar.toFile().delete();
    Build.tool("jar", List.of("--create", "--file", jar.toString(), "--main-class", "csvExample.Main", "-C", classes.toString(), "."));
    Build.fresh(Build.out.resolve("csv_example"));
    Build.out.resolve("csv_example").toFile().delete();
    Build.tool("jpackage", List.of("--type", "app-image", "--name", "csv_example", "--dest", Build.out.toString(),
      "--module-path", jar+File.pathSeparator+modules, "--module", "csv_example/csvExample.Main"));
  }
}

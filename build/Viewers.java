import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

final class Viewers{
  static final Path out= Build.out.resolve("viewers");
  static final String end= Build.os.contains("win") ? ".exe" : "";
  static final List<String> names= List.of("text_viewer", "byte_viewer");
  public static void main(String[] args) throws Exception{
    var crate= Path.of("viewers");
    Release.run(crate, "cargo", "build", "--release", "--locked");
    Build.fresh(out);
    for (var name : names){ Files.copy(crate.resolve("target", "release", name+end), out.resolve(name+end), StandardCopyOption.COPY_ATTRIBUTES); }
  }
}

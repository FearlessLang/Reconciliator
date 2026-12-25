import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.spi.ToolProvider;
import java.util.stream.Stream;

final class Build{
  static final Path out= Path.of("out");
  static final Path libraryJar= Path.of("fileassociations.jar");
  static final Path svgJar= Path.of("csv_example", "jars", "jsvg-2.2.0.jar");
  static final Path testJar= Path.of("test_jars", "junit-platform-console-standalone-6.1.3.jar");
  static void tool(String name, List<String> args){
    var code= ToolProvider.findFirst(name).orElseThrow().run(System.out, System.err, args.toArray(String[]::new));
    if (code != 0){ throw new Error(name+" "+String.join(" ", args)+" ended with "+code); }
  }
  static List<String> sources(Path dir) throws IOException{ return tree(dir).stream().map(Path::toString).filter(f -> f.endsWith(".java")).toList(); }
  static List<Path> tree(Path dir) throws IOException{
    if (!Files.exists(dir)){ return List.of(); }
    try (var s= Files.walk(dir)){ return s.sorted().toList(); }
  }
  static void fresh(Path dir) throws IOException{
    gone(dir);
    Files.createDirectories(dir);
  }
  static void gone(Path p) throws IOException{ for (var f : tree(p).reversed()){ Files.delete(f); } }
  static final String os= System.getProperty("os.name").toLowerCase(Locale.ROOT);
  static List<String> with(List<String> options, List<String> files){ return Stream.concat(options.stream(), files.stream()).toList(); }
  static void library() throws IOException{
    if (!Files.isDirectory(Path.of("fileassociations", "src"))){ throw new Error(); }
    var classes= out.resolve("library");
    fresh(classes);
    tool("javac", with(List.of("--release", "22", "-d", classes.toString()), sources(Path.of("fileassociations", "src"))));
    resources(Path.of("fileassociations", "src"), classes);
    gone(libraryJar);
    tool("jar", List.of("--create", "--date", "2000-01-01T00:00:02Z", "--file", libraryJar.toString(), "-C", classes.toString(), "."));
  }
  static void resources(Path from, Path to) throws IOException{
    for (var p : tree(from)){ if (Files.isRegularFile(p) && !p.toString().endsWith(".java")){ Files.copy(p, to.resolve(from.relativize(p))); } }
  }
  static int java(List<String> args) throws IOException, InterruptedException{
    return new ProcessBuilder(with(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()), args)).inheritIO().start().waitFor();
  }
}

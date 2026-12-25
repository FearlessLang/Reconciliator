package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

record Opening(Path program, Optional<String> through){
  static Optional<Path> opener(){ return Optional.ofNullable(System.getProperty("jpackage.app-path")).map(p -> Path.of(p)).map(p -> p.resolveSibling(p.getFileName().toString().replace("file_association_manager", "file_opener"))); }
  static boolean isOpener(Path program){ return Types.base(program).equals("file_opener"); }
  static Optional<Opening> of(List<String> lines){ return lines.isEmpty() ? Optional.empty() : Optional.of(new Opening(Path.of(lines.getFirst()), lines.stream().skip(1).findFirst())); }
  List<String> lines(){ return Stream.concat(Stream.of(program.toString()), through.stream()).toList(); }
  private static Path place(String extension){ return Desk.here.ownFolder().resolve("through").resolve(Types.fileName(extension)+".txt"); }
  static Optional<Opening> remembered(String extension){
    try{ return of(Files.readAllLines(place(extension))); }
    catch (IOException _){ return Optional.empty(); }
  }
  Path command(){ return through.isEmpty() ? program : opener().orElseThrow(); }
  void remember(String extension){
    if (through.isEmpty()){ return; }
    try{
      Files.createDirectories(place(extension).getParent());
      Files.write(place(extension), lines());
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}

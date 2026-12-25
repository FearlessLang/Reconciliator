package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

record Opening(Path program, Optional<String> through){
  static Optional<Path> opener(){ return Optional.ofNullable(System.getProperty("jpackage.app-path")).map(p -> Path.of(p)).map(p -> p.resolveSibling(p.getFileName().toString().replace("file_association_manager", "file_opener"))); }
  private static Path place(String extension){ return Desk.here.ownFolder().resolve("through").resolve(Types.fileName(extension)+".txt"); }
  static Optional<Opening> remembered(String extension){
    try{
      var lines= Files.readAllLines(place(extension));
      return lines.size() == 2 ? Optional.of(new Opening(Path.of(lines.getLast()), Optional.of(lines.getFirst()))) : Optional.empty();
    }
    catch (IOException _){ return Optional.empty(); }
  }
  Path command(){ return through.isEmpty() ? program : opener().orElseThrow(); }
  void remember(String extension){
    if (through.isEmpty()){ return; }
    try{
      Files.createDirectories(place(extension).getParent());
      Files.write(place(extension), List.of(through.get(), program.toString()));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}

package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

record Opening(Path program, Optional<String> through){
  static Optional<Path> opener(){ return Optional.ofNullable(System.getProperty("jpackage.app-path")).map(p -> Path.of(p)).map(p -> p.resolveSibling(p.getFileName().toString().replace("file_association_manager", "file_opener"))); }
  private static Path place(String extension){ return Desk.here.ownFolder().resolve("through").resolve(HexFormat.of().formatHex(extension.getBytes(StandardCharsets.UTF_8))+".txt"); }
  static Optional<Opening> remembered(String extension){
    try{
      var lines= Files.readAllLines(place(extension));
      return lines.size() == 2 ? Optional.of(new Opening(Path.of(lines.getLast()), Optional.of(lines.getFirst()))) : Optional.empty();
    }
    catch (IOException _){ return Optional.empty(); }
  }
  Path used(String extension){
    if (through.isEmpty()){ return program; }
    try{
      Files.createDirectories(place(extension).getParent());
      Files.write(place(extension), List.of(through.get(), program.toString()));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return opener().orElseThrow();
  }
}

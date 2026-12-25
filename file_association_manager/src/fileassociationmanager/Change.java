package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import fileassociations.Extension;
import fileassociations.Objective;

record Change(String extension, Optional<Opening> opening, Optional<Path> picture, Dress dress){
  Change opened(Opening o){ return new Change(extension, Optional.of(o), picture, dress); }
  Change pictured(Path p){ return new Change(extension, opening, Optional.of(p), dress); }
  Change dressed(Dress d){ return new Change(extension, opening, picture, d); }
  Pic pic(){ return picture.map(p -> Pic.dressed(p, dress, extension)).orElseGet(() -> Pic.type(extension)); }
  Objective objective(Extension e){ return Library.objective(e, opening.orElseThrow().command(), picture.isPresent() && dress == Dress.plain ? picture.get() : stored((extension+"\n"+dress.name()+"\n"+picture.map(p -> p+"\n").orElse("")).getBytes(StandardCharsets.UTF_8), ".dress")); }
  static Optional<Change> read(Path file){
    try{
      var lines= Files.readAllLines(file);
      return Optional.of(new Change(lines.get(0), Optional.empty(), lines.stream().skip(2).findFirst().map(p -> Path.of(p)), Dress.valueOf(lines.get(1))));
    }
    catch (IOException | IndexOutOfBoundsException | IllegalArgumentException _){ return Optional.empty(); }
  }
  private static Path folder(){ return Desk.here.ownFolder().resolve("made"); }
  static Path stored(byte[] content, String kind){
    try{
      Files.createDirectories(folder());
      return Files.write(folder().resolve(UUID.nameUUIDFromBytes(content)+kind), content);
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void tidy(){
    var end= System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2);
    if (!Files.isDirectory(folder())){ return; }
    try (var files= Files.list(folder())){ files.map(Path::toFile).filter(f -> f.lastModified() < end).toList().forEach(java.io.File::delete); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}

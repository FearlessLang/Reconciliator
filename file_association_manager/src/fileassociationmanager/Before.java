package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

record Before(String extension, Optional<Opening> opening, Path picture, List<String> lists){
  private static Path folder(){ return Desk.here.ownFolder().resolve("before"); }
  private static Path place(String extension, String kind){ return folder().resolve(Types.fileName(extension)+kind); }
  Change change(){ return new Change(extension, opening, Optional.of(picture), Dress.plain); }
  static Optional<Before> of(String extension){
    var picture= place(extension, ".png");
    if (!Files.isRegularFile(picture)){ return Optional.empty(); }
    try{ return Optional.of(new Before(extension, Opening.of(Files.readAllLines(place(extension, ".txt"))), picture, Files.readAllLines(place(extension, ".lists")))); }
    catch (IOException | InvalidPathException _){ return Optional.empty(); }
  }
  static void remember(String extension, Optional<Opening> opening){
    try{
      Files.createDirectories(folder());
      Files.write(place(extension, ".txt"), opening.map(Opening::lines).orElse(List.of()));
      Files.write(place(extension, ".lists"), Desk.here.lists(extension));
      Files.write(place(extension, ".png"), Picture.png(new Pic(s -> Desk.here.typeIcon(extension, s)).buffered(256)));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void forget(String extension){
    try{
      Files.deleteIfExists(place(extension, ".png"));
      Files.deleteIfExists(place(extension, ".txt"));
      Files.deleteIfExists(place(extension, ".lists"));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static List<String> extensions(){
    if (!Files.isDirectory(folder())){ return List.of(); }
    try (var files= Files.list(folder())){
      return files.map(f -> f.getFileName().toString()).filter(n -> n.matches("(?:[0-9a-f]{2})+[.]png")).map(n -> new String(HexFormat.of().parseHex(n.replace(".png", "")), StandardCharsets.UTF_8)).sorted().toList();
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}

package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

record Before(String extension, Optional<Path> program, Path picture){
  private static Path folder(){ return Desk.here.ownFolder().resolve("before"); }
  private static Path place(String extension, String kind){ return folder().resolve(HexFormat.of().formatHex(extension.getBytes(StandardCharsets.UTF_8))+kind); }
  static Optional<Before> of(String extension){
    var text= place(extension, ".txt");
    var picture= place(extension, ".png");
    if (!Files.isRegularFile(text) || !Files.isRegularFile(picture)){ return Optional.empty(); }
    try{
      var line= Files.readString(text);
      return Optional.of(new Before(extension, line.isEmpty() ? Optional.empty() : Optional.of(Path.of(URI.create(line))), picture));
    }
    catch (IOException | IllegalArgumentException _){ return Optional.empty(); }
  }
  static void remember(String extension, Optional<Path> program){
    if (of(extension).isPresent()){ return; }
    try{
      Files.createDirectories(folder());
      Files.write(place(extension, ".png"), Picture.png(new Pic(s -> Desk.here.typeIcon(extension, s)).buffered(256)));
      Files.writeString(place(extension, ".txt"), program.map(p -> p.toUri().toString()).orElse(""));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void forget(String extension){
    try{
      Files.deleteIfExists(place(extension, ".txt"));
      Files.deleteIfExists(place(extension, ".png"));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static List<String> extensions(){
    if (!Files.isDirectory(folder())){ return List.of(); }
    try (var files= Files.list(folder())){
      return files.map(f -> f.getFileName().toString()).filter(n -> n.matches("(?:[0-9a-f]{2})+[.]txt")).map(n -> new String(HexFormat.of().parseHex(n.replace(".txt", "")), StandardCharsets.UTF_8)).sorted().toList();
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}

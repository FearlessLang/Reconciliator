package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

final class Before{
  private static Path folder(){ return Desk.here.ownFolder().resolve("before"); }
  private static Path place(String extension){ return folder().resolve(Types.fileName(extension)+".txt"); }
  static boolean isKnown(String extension){ return Files.isRegularFile(place(extension)); }
  static List<String> of(String extension){
    try{ return Files.readAllLines(place(extension)); }
    catch (IOException _){ return List.of(); }
  }
  static void remember(String extension){
    try{
      Files.createDirectories(folder());
      Files.write(place(extension), Desk.here.lists(extension));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void forget(String extension){
    try{ Files.deleteIfExists(place(extension)); }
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

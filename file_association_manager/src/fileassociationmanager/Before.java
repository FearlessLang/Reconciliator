package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

final class Before{
  private static Path folder(){ return Desk.here.ownFolder().resolve("before"); }
  private static Path place(String extension){ return folder().resolve(Types.fileName(extension)+".txt"); }
  static boolean isKnown(String extension){ return Files.isRegularFile(place(extension)); }
  static List<String> read(Path file){
    try{ return Files.readAllLines(file); }
    catch (IOException _){ return List.of(); }
  }
  static List<String> of(String extension){ return read(place(extension)); }
  static List<Opening> openings(String extension){ return of(extension).stream().filter(l -> l.startsWith(">")).flatMap(l -> Opening.of(List.of(l.substring(1).split("\t"))).stream()).toList(); }
  static Path face(String extension){ return folder().resolve(Types.fileName(extension)+".png"); }
  static Path worn(String extension){ return folder().resolve(Types.fileName(extension)+".worn.png"); }
  static void remember(String extension, List<Opening> openings){
    write(place(extension), Stream.concat(Desk.here.lists(extension).stream(), openings.stream().map(o -> ">"+String.join("\t", o.lines()))).toList());
    draw(Pic.type(extension), 96, face(extension));
  }
  static void wear(String extension, Pic pic){ draw(pic, 256, worn(extension)); }
  private static void draw(Pic pic, int size, Path file){
    try{ ImageIO.write(pic.buffered(size), "png", file.toFile()); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void forget(String extension){
    delete(place(extension));
    delete(face(extension));
    delete(worn(extension));
  }
  private static Path returning(){ return folder().resolve("returning"); }
  static boolean isReturning(){ return Files.exists(returning()); }
  static void returning(List<String> extensions){
    extensions().stream().filter(e -> !extensions.contains(e)).forEach(Before::forget);
    write(returning(), extensions);
  }
  static void returned(){ delete(returning()); }
  static void write(Path file, List<String> lines){
    try{
      Files.createDirectories(file.getParent());
      Files.write(file, lines);
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void delete(Path file){
    try{ Files.deleteIfExists(file); }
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

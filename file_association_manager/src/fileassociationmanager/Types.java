package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import fileassociations.FileAssociations;

final class Types{
  record Kind(String name, String picture, List<String> words, List<String> programs){}
  record Type(String extension, String name, Kind kind, List<String> words, List<String> programs){}
  static boolean isReserved(String extension){ return FileAssociations.reservedExtensions.stream().anyMatch(e -> e.name().equals(extension)); }
  static final Kind other= new Kind("Everything else", "symbol/question", List.of("star rocket heart diamond key crown gift fire cat dog dragon robot rainbow sun moon flower tree apple pizza cake trophy anchor bell lamp clock compass map ghost alien unicorn castle ship car dice guitar camera book").stream().flatMap(l -> Stream.of(l.split(" "))).toList(), List.of());
  static final List<Kind> kinds= new ArrayList<>();
  static final Map<String,Type> types= new LinkedHashMap<>();
  private static final Map<String,String> unknown= new ConcurrentHashMap<>();
  static{
    lines("types.txt").forEach(Types::line);
    kinds.add(other);
  }
  static List<String> lines(String resource){
    try (var in= Types.class.getResourceAsStream(resource)){ return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void line(String line){
    if (line.startsWith("[")){
      var parts= line.substring(1, line.length() - 1).split("[|]");
      kinds.add(new Kind(parts[0], parts[1], List.of(parts[2].split(" ")), List.of(parts[3].split(" "))));
      return;
    }
    var space= line.indexOf(' ');
    var parts= (line.substring(space + 1)+"||").split("[|]", -1);
    var extension= line.substring(0, space);
    types.put(extension, new Type(extension, parts[0], kinds.getLast(), split(parts[1]), split(parts[2])));
  }
  private static List<String> split(String text){ return Stream.of(text.split(" ")).filter(w -> !w.isEmpty()).toList(); }
  static List<String> programs(String extension){ return types.containsKey(extension) ? Stream.concat(types.get(extension).programs().stream(), kind(extension).programs().stream()).toList() : List.of(); }
  static Kind kind(String extension){ return types.containsKey(extension) ? types.get(extension).kind() : other; }
  static String name(String extension){ return types.containsKey(extension) ? types.get(extension).name() : unknown.computeIfAbsent(extension, Desk.here::typeName); }
  static List<String> words(String extension){
    var type= types.get(extension);
    return type == null ? other.words() : Stream.concat(type.words().stream(), type.kind().words().stream()).toList();
  }
  static String fileName(String extension){ return HexFormat.of().formatHex(extension.getBytes(StandardCharsets.UTF_8)); }
  static String base(Path file){ return file.getFileName() == null ? file.toString() : file.getFileName().toString().replaceFirst("[.][^.]*$", "").toLowerCase(Locale.ROOT); }
  static String extension(Path file){
    var name= file.getFileName() == null ? "" : file.getFileName().toString();
    return name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
  }
}

package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import fileassociations.FileAssociations;
import fileassociations.IconAssociation;

final class MacUndo{
  private static final String trace= "fileassociationmanagerundo";
  private static final String domain= "com.apple.LaunchServices/com.apple.launchservices.secure";
  private static final String lsregister= "/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister";
  private static final Path support= real(Path.of(System.getProperty("user.home"), "Library", "Application Support"));
  private static final Pattern choice= Pattern.compile("(?ms)^\\t\\t<dict>\\n.*?^\\t\\t</dict>\\n");
  private static final Pattern about= Pattern.compile("(?m)^\\t\\t\\t<key>LSHandler(ContentType|ContentTag|URLScheme)</key>\\n\\t\\t\\t<string>(.*)</string>$");
  private final Path folder;
  MacUndo(Path folder){ this.folder = folder; }
  List<String> kept(){ return listed(folder).map(p -> p.getFileName().toString()).filter(n -> n.matches("[0-9]{6}") && Files.exists(was(n))).sorted().toList(); }
  private Path was(String name){ return folder.resolve(name).resolve("was"); }
  private Path now(String name){ return folder.resolve(name).resolve("now"); }
  List<String> keep(Draft d, List<IconAssociation> all){
    settled(kept());
    var name= "%06d".formatted(1 + kept().stream().mapToInt(Integer::parseInt).max().orElse(0));
    var held= all.stream().filter(a -> Stream.of(a.familyId(), a.owner()).anyMatch(f -> f.name().equals(d.family()))).map(a -> a.extension().name()).distinct().toList();
    var extensions= d.verb() == Draft.Verb.eradicate ? held : d.extensions();
    saved(was(name), extensions, places(d.family(), extensions).stream().map(p -> p.toUri().toString()).toList());
    return List.of(name);
  }
  void settled(List<String> names){ names.stream().filter(n -> !Files.exists(now(n))).forEach(n -> saved(now(n), Demo.read(was(n).resolve("extensions")), Demo.read(was(n).resolve("places")))); }
  void undo(){ back(kept(), true); }
  void back(List<String> names){ back(names, false); }
  private void back(List<String> names, boolean isAll){
    settled(names);
    if (names.reversed().stream().map(this::reverted).toList().contains(true) | chosen(names) | isAll){ told(); }
    names.forEach(n -> moved(folder.resolve(n), part()));
    Demo.gone(part());
  }
  private static Path own(String family){ return support.resolve("BundlesFor_"+HexFormat.of().withUpperCase().formatHex(family.getBytes(java.nio.charset.StandardCharsets.UTF_8))+".noindex"); }
  private static Path real(Path p){
    try{ return p.toRealPath(); }
    catch (IOException _){ return p; }
  }
  private static boolean isOwn(Path place){ return support.equals(place.getParent()) && place.getFileName().toString().matches("BundlesFor_[0-9A-F]+[.]noindex"); }
  private static Path plist(Path app){ return app.resolve("Contents").resolve("Info.plist"); }
  private static List<Path> places(String family, List<String> extensions){
    var declaring= extensions.stream().flatMap(e -> Mac.declaring(e).stream()).distinct().toList();
    var named= Stream.concat(Stream.of(family), declaring.stream().flatMap(b -> Mac.identifier(b).stream())).distinct().flatMap(i -> Mac.apps(i).stream());
    var all= Stream.concat(named, declaring.stream()).filter(b -> Files.isWritable(plist(b))).map(b -> Stream.iterate(b, p -> p != null, Path::getParent).filter(MacUndo::isOwn).findFirst().orElse(b));
    return Stream.concat(Stream.of(own(family)), all).distinct().toList();
  }
  private static List<Path> parts(Path place){ return isOwn(place) ? List.of(place) : Stream.concat(Stream.of(plist(place), place.resolve("Contents").resolve("_CodeSignature")), Mac.executable(place).stream()).toList(); }
  private static List<Path> apps(Path place){ return isOwn(place) ? listed(place).flatMap(MacUndo::listed).filter(p -> Types.extension(p).equals("app")).toList() : List.of(place); }
  private static Path inside(Path saved, Path real){ return saved.resolve("files").resolve(real.getRoot().relativize(real)); }
  private Path part(){ return folder.resolve("part"); }
  private void saved(Path to, List<String> extensions, List<String> places){
    Demo.gone(part());
    Demo.write(part().resolve("extensions"), extensions);
    Demo.write(part().resolve("places"), places);
    Demo.write(part().resolve("choices"), List.of(stored()));
    read(part()).stream().flatMap(p -> parts(p).stream()).forEach(p -> copied(p, inside(part(), p)));
    moved(part(), to);
  }
  private static List<Path> read(Path saved){ return Demo.read(saved.resolve("places")).stream().map(p -> Path.of(URI.create(p))).toList(); }
  private static void moved(Path from, Path to){
    Demo.gone(to);
    try{ Files.move(from, Files.createDirectories(to.getParent()).resolve(to.getFileName()), StandardCopyOption.ATOMIC_MOVE); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static Stream<Path> listed(Path folder){
    try (var s= Files.list(folder)){ return s.sorted().toList().stream(); }
    catch (IOException _){ return Stream.of(); }
  }
  private static List<Path> tree(Path top){
    if (!Files.exists(top, LinkOption.NOFOLLOW_LINKS)){ return List.of(); }
    try (var s= Files.walk(top)){ return s.map(top::relativize).sorted().toList(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void copied(Path from, Path to){
    try{
      for (var p : tree(from)){
        Files.createDirectories(to.resolve(p).getParent());
        Files.copy(from.resolve(p), to.resolve(p), LinkOption.NOFOLLOW_LINKS, StandardCopyOption.COPY_ATTRIBUTES);
      }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static boolean isSame(Path a, Path b){
    var all= tree(a);
    return all.equals(tree(b)) && all.stream().allMatch(p -> isSameFile(a.resolve(p), b.resolve(p)));
  }
  private static boolean isSameFile(Path a, Path b){
    try{ return Files.isDirectory(a) ? Files.isDirectory(b) : Files.isRegularFile(b) && Files.mismatch(a, b) == -1; }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private boolean reverted(String name){
    var was= was(name);
    var now= now(name);
    var changed= read(was).stream().filter(p -> !parts(p).stream().allMatch(q -> isSame(inside(was, q), inside(now, q)))).filter(p -> isOwn(p) || parts(p).stream().allMatch(q -> isSame(inside(now, q), q))).toList();
    changed.forEach(p -> placed(p, was));
    return !changed.isEmpty();
  }
  private static void placed(Path place, Path was){
    var old= apps(place);
    old.stream().filter(a -> !Files.exists(inside(was, plist(a)))).forEach(a -> Mac.identifier(a).ifPresent(i -> MacDesk.answer("/usr/bin/tccutil", "reset", "All", i)));
    parts(place).forEach(p -> {
      Demo.gone(p);
      copied(inside(was, p), p);
    });
    Stream.concat(old.stream(), apps(place).stream()).distinct().forEach(MacUndo::registered);
  }
  private static void registered(Path app){
    var isThere= Files.exists(plist(app));
    try{ if (isThere){ Files.setLastModifiedTime(plist(app), FileTime.from(Instant.now())); } }
    catch (IOException e){ throw new UncheckedIOException(e); }
    MacDesk.answer(lsregister, isThere ? "-f" : "-u", app.toString());
  }
  private static String stored(){
    Library.asking(_ -> false).releaseExtensions(FileAssociations.familyId(trace), List.of(FileAssociations.extension(trace)));
    return MacDesk.answer("/usr/bin/defaults", "export", domain, "-");
  }
  private static LinkedHashMap<String,List<String>> choices(String stored){ return choice.matcher(stored).results().map(r -> r.group()).collect(Collectors.groupingBy(MacUndo::about, LinkedHashMap::new, Collectors.toList())); }
  private static String about(String choice){
    var m= about.matcher(choice);
    return m.find() ? (m.group(1).equals("ContentTag") ? "." : "")+m.group(2).toLowerCase(Locale.ROOT) : "";
  }
  private static LinkedHashMap<String,List<String>> choices(Path saved){ return choices(String.join("\n", Demo.read(saved.resolve("choices")))+"\n"); }
  private boolean chosen(List<String> names){
    var here= choices(stored());
    var wanted= new LinkedHashMap<String,List<String>>();
    for (var n : names.reversed()){
      var before= choices(was(n));
      var after= choices(now(n));
      var named= Demo.read(was(n).resolve("extensions")).stream().map("."::concat).toList();
      Stream.of(before, after, here).flatMap(c -> c.keySet().stream()).filter(k -> named.contains(k) || !Objects.equals(before.get(k), after.get(k))).forEach(k -> wanted.put(k, before.getOrDefault(k, List.of())));
    }
    wanted.entrySet().removeIf(w -> w.getValue().equals(here.getOrDefault(w.getKey(), List.of())));
    if (wanted.isEmpty()){ return false; }
    here.putAll(wanted);
    MacDesk.answer("/usr/bin/defaults", "write", domain, "LSHandlers", here.values().stream().flatMap(List::stream).collect(Collectors.joining("", "<array>", "</array>")));
    return true;
  }
  private static void told(){
    var made= own(trace);
    try{
      Files.createDirectories(made);
      Library.asking(_ -> false).eradicateAll(FileAssociations.familyId(trace));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
    catch (Failed e){
      Demo.gone(made);
      if (!e.error.equals("NoOpener")){ throw e; }
    }
  }
}

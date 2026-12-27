package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import fileassociations.FileAssociations;

final class LinuxUndo{
  private static final String trace= "fileassociationmanagerundo";
  private static final Pattern drawn= Pattern.compile(".+_[^_]+_[0-9a-f]{16}[.]png");
  private final Path folder;
  private final List<Path> roots;
  private final List<Path> configs;
  LinuxUndo(Path folder, List<Path> roots, List<Path> configs){
    this.folder = folder;
    this.roots = roots;
    this.configs = configs;
  }
  List<String> kept(){ return listed(folder).map(p -> p.getFileName().toString()).filter(n -> n.matches("[0-9]{6}") && Files.exists(was(n))).sorted().toList(); }
  private Path was(String name){ return folder.resolve(name).resolve("was"); }
  private Path now(String name){ return folder.resolve(name).resolve("now"); }
  List<String> keep(){
    settled(kept());
    var name= "%06d".formatted(1 + kept().stream().mapToInt(Integer::parseInt).max().orElse(0));
    saved(was(name));
    return List.of(name);
  }
  void settled(List<String> names){ names.stream().map(this::now).filter(n -> !Files.exists(n)).forEach(this::saved); }
  void back(List<String> names){
    settled(names);
    var changed= new LinkedHashSet<Path>();
    names.reversed().forEach(n -> changed.addAll(reverted(was(n), now(n))));
    if (!changed.isEmpty()){ told(changed); }
    names.reversed().forEach(n -> emptied(was(n), now(n)));
    names.forEach(n -> moved(folder.resolve(n), part()));
    Demo.gone(part());
  }
  private Path part(){ return folder.resolve("part"); }
  private void saved(Path to){
    Demo.gone(part());
    try{
      Files.createDirectories(part());
      for (var p : there()){ copied(p, part().resolve(p.getRoot().relativize(p))); }
      Files.createDirectories(to.getParent());
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
    moved(part(), to);
  }
  private static void moved(Path from, Path to){
    Demo.gone(to);
    try{ Files.move(from, to, StandardCopyOption.ATOMIC_MOVE); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void copied(Path from, Path to) throws IOException{
    if (isFolder(from)){ Files.createDirectories(to); return; }
    Files.createDirectories(to.getParent());
    Files.copy(from, to, LinkOption.NOFOLLOW_LINKS, StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING);
  }
  private static boolean isFolder(Path p){ return Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS); }
  private static boolean isThere(Path p){ return Files.exists(p, LinkOption.NOFOLLOW_LINKS); }
  private static Stream<Path> listed(Path folder){
    try (var s= Files.list(folder)){ return s.sorted().toList().stream(); }
    catch (IOException _){ return Stream.of(); }
  }
  private static Stream<Path> tree(Path p){ return isFolder(p) ? Stream.concat(Stream.of(p), listed(p).flatMap(LinuxUndo::tree)) : Stream.of(p); }
  private static Stream<Path> real(Path p){
    try{ return tree(p.toRealPath()); }
    catch (IOException _){ return Stream.of(); }
  }
  private Set<Path> there(){
    var open= roots.stream().flatMap(r -> Stream.of("applications", "mime/packages", "icons").map(r::resolve)).filter(Files::isWritable).toList();
    var texts= open.stream().filter(d -> !d.endsWith("icons")).flatMap(LinuxUndo::real);
    var icons= open.stream().filter(d -> d.endsWith("icons")).flatMap(d -> Stream.concat(Stream.of(d), listed(d).flatMap(LinuxUndo::real))).filter(p -> isFolder(p) || drawn.matcher(p.getFileName().toString()).matches());
    var lists= configs.stream().flatMap(LinuxUndo::listed).filter(p -> p.getFileName().toString().endsWith("mimeapps.list"));
    var all= Stream.of(roots.stream().map(r -> r.resolve("mime")), texts, icons, lists).flatMap(s -> s).flatMap(p -> Files.isSymbolicLink(p) ? Stream.concat(Stream.of(p), real(p)) : Stream.of(p));
    return all.filter(p -> isThere(p) && Files.isWritable(p.getParent()) && (Files.isSymbolicLink(p) || Files.isReadable(p))).collect(Collectors.toCollection(LinkedHashSet::new));
  }
  private static Stream<Path> inside(Path saved){ return tree(saved).skip(1).map(saved::relativize); }
  private static Path outside(Path inside){ return Path.of("/").resolve(inside); }
  private static List<Path> reverted(Path was, Path now){
    var changed= Stream.of(was, now).flatMap(s -> inside(s).filter(p -> !isFolder(s.resolve(p)))).distinct().filter(p -> !same(was.resolve(p), now.resolve(p))).toList();
    changed.forEach(p -> back(outside(p), was.resolve(p), now.resolve(p)));
    return changed.stream().map(LinuxUndo::outside).toList();
  }
  private static boolean same(Path a, Path b){
    try{
      if (Files.isSymbolicLink(a) && Files.isSymbolicLink(b)){ return Files.readSymbolicLink(a).equals(Files.readSymbolicLink(b)); }
      if (!isThere(a) || !isThere(b) || Files.isSymbolicLink(a) || Files.isSymbolicLink(b)){ return isThere(a) == isThere(b) && !isThere(a); }
      return Files.mismatch(a, b) == -1;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void back(Path here, Path was, Path now){
    if (same(here, was)){ return; }
    var isShared= here.toString().matches(".*[.](list|cache)");
    try{
      if (!same(here, now)){
        if (isShared){
          var left= merged(lines(was), lines(now), lines(here));
          if (left.isEmpty()){ Files.deleteIfExists(here); }
          else{ Files.write(here, left, StandardCharsets.ISO_8859_1); }
          return;
        }
        if (isThere(was)){ return; }
      }
      if (isThere(was)){ copied(was, here); }
      else{ Files.deleteIfExists(here); }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private record Line(String section, String text){
    boolean isTitle(){ return text.equals(section); }
    boolean isLike(Line o){ return section.equals(o.section) && text.replaceFirst("=.*", "").equals(o.text.replaceFirst("=.*", "")); }
  }
  private static List<Line> lines(Path file) throws IOException{
    var res= new ArrayList<Line>();
    if (!Files.exists(file)){ return res; }
    var section= "";
    for (var l : Files.readAllLines(file, StandardCharsets.ISO_8859_1)){
      if (l.startsWith("[")){ section = l; }
      res.add(new Line(section, l));
    }
    return res;
  }
  private static List<String> merged(List<Line> was, List<Line> now, List<Line> here){
    var res= new ArrayList<>(here);
    res.removeIf(l -> !l.isTitle() && now.contains(l) && !was.contains(l));
    was.stream().filter(l -> !now.contains(l) && res.stream().noneMatch(l::isLike)).forEach(l -> {
      var title= new Line(l.section(), l.section());
      if (!res.contains(title)){ res.add(title); }
      if (!l.isTitle()){ res.add(res.indexOf(title) + 1, l); }
    });
    return res.stream().map(Line::text).toList();
  }
  private void told(Set<Path> changed){
    changed.stream().map(Path::getParent).filter(d -> d.endsWith("mime/packages") && Files.exists(d)).map(d -> d.getParent().toString()).distinct().forEach(m -> LinuxDesk.answer("update-mime-database", m));
    var made= roots.getFirst().resolve("mime").resolve("packages").resolve(trace+".xml");
    Demo.write(made, List.of("<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"/>"));
    try{ Library.asking(_ -> false).eradicateAll(FileAssociations.familyId(trace)); }
    catch (Failed e){
      Demo.gone(made);
      if (!e.error.equals("NoOpener")){ throw e; }
    }
  }
  private void emptied(Path was, Path now){
    for (var p : inside(now).filter(p -> isFolder(now.resolve(p)) && !isThere(was.resolve(p))).toList().reversed()){
      var here= outside(p);
      var isBare= roots.contains(here.getParent()) && here.endsWith("mime") && !Files.exists(here.resolve("packages"));
      if (isBare || listed(here).findAny().isEmpty()){ Demo.gone(here); }
    }
  }
}

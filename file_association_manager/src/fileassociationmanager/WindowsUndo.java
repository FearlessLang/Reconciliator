package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import fileassociations.IconAssociation;

final class WindowsUndo{
  private enum How{ aside, absent, copied, merged, folder }
  private static final String home= Windows.user+"Software\\FileAssociationManager";
  private static final String classes= "Software\\Classes\\";
  private static final String fileExts= Windows.user+"Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  private static final String toasts= Windows.user+"Software\\Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  private static final String packages= "Local Settings\\Software\\Microsoft\\Windows\\CurrentVersion\\AppModel\\PackageRepository\\Extensions\\windows.fileTypeAssociation\\";
  private static final String aside= "FileAssociationManager ";
  private final Path folders;
  private final Path icons;
  private final List<String> fresh= new ArrayList<>();
  private final Set<String> known;
  WindowsUndo(Path folders, Path icons){
    this.folders = folders;
    this.icons = icons;
    known = entries().stream().map(e -> Windows.text(home+"\\"+e, "place").orElseThrow()).collect(Collectors.toSet());
  }
  static boolean isKept(){ return !entries().isEmpty(); }
  private static List<String> entries(){ return Windows.keys(home).stream().filter(k -> Windows.text(home+"\\"+k, "how").isPresent()).sorted().toList(); }
  static String familyOf(String progId){ return progId.replaceFirst("(?s)^([.]*[^.]*).*", "$1").toLowerCase(java.util.Locale.ROOT); }
  List<String> keep(Draft d, List<IconAssociation> all){
    var extensions= new LinkedHashSet<>(d.extensions());
    if (d.verb() == Draft.Verb.eradicate){ all.stream().filter(a -> a.familyId().name().equals(d.family())).forEach(a -> extensions.add(a.extension().name())); }
    var families= all.stream().filter(a -> extensions.contains(a.extension().name())).flatMap(a -> Stream.of(a.familyId().name(), a.owner().name())).collect(Collectors.toCollection(LinkedHashSet::new));
    families.add(d.family());
    var mentioned= Stream.concat(Windows.keys(Windows.user+classes).stream(), Windows.keys(fileExts).stream()).filter(k -> k.startsWith(".")).distinct().filter(k -> mentions(k, d.family())).map(k -> k.substring(1));
    var places= Stream.concat(extensions.stream(), mentioned).distinct().toList();
    var roots= Stream.of(Windows.user, Windows.machine).filter(r -> Windows.isWritable(r+classes)).toList();
    for (var r : roots){
      places.forEach(e -> copied(r+classes+"."+e));
      extensions.forEach(e -> copied(r+classes+"SystemFileAssociations\\."+e));
      extensions.forEach(e -> copied(r+classes+d.family()+"."+e));
      Windows.keys(r+classes).stream().filter(k -> !k.startsWith(".") && families.contains(familyOf(k))).forEach(k -> copied(r+classes+k));
    }
    extensions.stream().flatMap(e -> Stream.concat(Windows.names(Windows.machine+classes+"."+e+"\\OpenWithProgids").stream(), Windows.keys(Windows.machine+classes+packages+"."+e).stream())).filter(p -> !p.isEmpty()).forEach(p -> copied(Windows.user+classes+p));
    places.forEach(e -> Stream.of("\\OpenWithProgids", "\\OpenWithList").forEach(k -> copied(fileExts+"."+e+k)));
    extensions.stream().filter(e -> d.verb() == Draft.Verb.set || choice(e).filter(p -> familyOf(p).equals(d.family())).isPresent()).forEach(this::aside);
    kept(toasts, How.merged, () -> Windows.add(toasts, entry()+"\\tree"));
    families.forEach(this::folder);
    return fresh;
  }
  private static boolean mentions(String ext, String family){
    var names= Stream.of(Windows.user+classes+ext, fileExts+ext).flatMap(k -> Windows.names(k+"\\OpenWithProgids").stream());
    return Stream.of(names, Windows.text(Windows.user+classes+ext, "").stream(), choice(ext.substring(1)).stream()).flatMap(s -> s).anyMatch(p -> familyOf(p).equals(family));
  }
  static boolean isChosen(String e){ return Stream.of("", aside).anyMatch(a -> Windows.has(fileExts+a+"."+e+"\\UserChoice")); }
  private static Optional<String> choice(String e){ return Stream.of("\\UserChoiceLatest\\ProgId", "\\UserChoiceLatest", "\\UserChoice").flatMap(k -> Windows.text(fileExts+"."+e+k, "ProgId").stream()).findFirst(); }
  private String entry(){ return home+"\\"+fresh.getLast(); }
  private void kept(String place, How how, Runnable save){
    if (!known.add(place)){ return; }
    fresh.add("%06d".formatted(known.size()));
    save.run();
    Windows.write(entry(), "place", place);
    Windows.write(entry(), "how", how.name());
  }
  private void copied(String place){
    if (Windows.has(place)){ kept(place, How.copied, () -> saved(place, entry()+"\\tree")); }
    else{ kept(place, How.absent, () -> {}); }
  }
  private static void saved(String from, String to){
    Windows.add(from, to);
    if (!Windows.dump(from).equals(Windows.dump(to))){ throw new Error("Broken Environment"); }
  }
  private void aside(String e){
    var place= fileExts+"."+e;
    if (!Windows.has(place)){ kept(place, How.absent, () -> {}); return; }
    if (known.contains(place)){ return; }
    kept(place, How.aside, () -> {});
    if (!Windows.renamed(place, aside+"."+e)){
      Windows.removeTree(entry());
      fresh.removeLast();
      return;
    }
    Stream.of("\\OpenWithList", "\\OpenWithProgids").filter(k -> Windows.has(fileExts+aside+"."+e+k)).forEach(k -> Windows.add(fileExts+aside+"."+e+k, place+k));
  }
  private void folder(String family){
    var name= "IconsFor_"+family.chars().mapToObj("%04X"::formatted).collect(Collectors.joining());
    kept(icons.resolve(name).toString(), How.folder, () -> copied(icons.resolve(name), folders.resolve(name)));
  }
  private static void copied(Path from, Path to){
    if (!Files.isDirectory(from)){ return; }
    try (var all= Files.list(from)){
      Files.createDirectories(to);
      for (var f : all.toList()){ Files.copy(f, to.resolve(f.getFileName())); }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  void undo(){ back(entries()); }
  void back(List<String> some){
    var touched= some.stream().map(WindowsUndo::place).filter(p -> p.startsWith(fileExts)).map(p -> p.substring(fileExts.length()).replaceFirst("\\\\.*", "")).collect(Collectors.toSet());
    some.stream().sorted(Comparator.comparing(e -> place(e).equals(toasts) ? 2 : place(e).matches(".*\\\\FileExts\\\\[.][^\\\\]*") ? 0 : 1)).toList().forEach(e -> back(e, touched));
    if (entries().isEmpty()){ Windows.removeTree(home); }
    Windows.typesChanged();
  }
  private static String place(String entry){ return Windows.text(home+"\\"+entry, "place").orElseThrow(); }
  private void back(String entry, Set<String> touched){
    var place= place(entry);
    var tree= home+"\\"+entry+"\\tree";
    switch(How.valueOf(Windows.text(home+"\\"+entry, "how").orElseThrow())){
      case absent -> Windows.removeTree(place);
      case merged -> {
        var there= Windows.names(tree);
        Windows.names(place).stream().filter(n -> !there.contains(n) && touched.contains(n.substring(n.lastIndexOf('_') + 1))).forEach(n -> Windows.remove(place, n));
        Windows.add(tree, place);
      }
      case copied -> {
        Windows.clean(tree, place);
        saved(tree, place);
      }
      case aside -> {
        var name= aside+place.substring(fileExts.length());
        if (Windows.has(fileExts+name)){
          Windows.removeTree(place);
          Windows.renamed(fileExts+name, place.substring(fileExts.length()));
        }
      }
      case folder -> {
        var name= Path.of(place).getFileName();
        Demo.gone(Path.of(place));
        copied(folders.resolve(name), Path.of(place));
        Demo.gone(folders.resolve(name));
      }
    }
    Windows.removeTree(home+"\\"+entry);
  }
}

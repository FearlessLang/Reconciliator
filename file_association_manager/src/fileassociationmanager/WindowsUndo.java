package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import fileassociations.IconAssociation;

final class WindowsUndo{
  private enum How{ aside, absent, copied, hidden, merged, folder }
  private static final String home= Windows.user+"Software\\FileAssociationManager";
  private static final String classes= "Software\\Classes\\";
  private static final String fileExts= Windows.user+"Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  private static final String toasts= Windows.user+"Software\\Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  private static final String packages= "Local Settings\\Software\\Microsoft\\Windows\\CurrentVersion\\AppModel\\PackageRepository\\Extensions\\windows.fileTypeAssociation\\";
  private static final String aside= "FileAssociationManager ";
  private static final String hides= "NoOpenWith";
  private final Path folders;
  private final Path icons;
  private final List<String> fresh= new ArrayList<>();
  private final Set<String> known;
  WindowsUndo(Path folders, Path icons){
    this.folders = folders;
    this.icons = icons;
    known = entries().stream().filter(e -> how(e) != How.aside || Windows.has(besides(place(e)))).map(e -> low(place(e))).collect(Collectors.toSet());
  }
  static boolean isKept(){ return !entries().isEmpty(); }
  private static List<String> entries(){ return Windows.keys(home).stream().filter(k -> Windows.text(home+"\\"+k, "how").isPresent()).sorted().toList(); }
  private static String place(String entry){ return Windows.text(home+"\\"+entry, "place").orElseThrow(); }
  private static How how(String entry){ return How.valueOf(Windows.text(home+"\\"+entry, "how").orElseThrow()); }
  private static String besides(String place){ return fileExts+aside+place.substring(fileExts.length()); }
  private static String low(String text){ return text.toLowerCase(Locale.ROOT); }
  static String familyOf(String progId){ return low(progId.replaceFirst("(?s)^([.]*[^.]*).*", "$1")); }
  List<String> keep(Draft d, List<IconAssociation> all){
    var family= d.family();
    var extensions= new LinkedHashSet<>(d.extensions());
    if (d.verb() == Draft.Verb.eradicate){ all.stream().filter(a -> a.familyId().name().equals(family)).forEach(a -> extensions.add(a.extension().name())); }
    var mentioned= Stream.of(Windows.user+classes, Windows.machine+classes, fileExts).flatMap(k -> Windows.keys(k).stream()).filter(k -> k.startsWith(".")).map(WindowsUndo::low).distinct().filter(k -> mentions(k, family)).map(k -> k.substring(1));
    var places= Stream.concat(extensions.stream(), mentioned).distinct().toList();
    var roots= Stream.of(Windows.user, Windows.machine).filter(r -> Windows.isWritable(r+classes)).toList();
    for (var r : roots){
      places.forEach(e -> copied(r+classes+"."+e));
      extensions.forEach(e -> copied(r+classes+"SystemFileAssociations\\."+e));
      extensions.forEach(e -> copied(r+classes+family+"."+e));
      Stream.of("", "Applications\\", "SystemFileAssociations\\").flatMap(p -> Windows.keys(r+classes+p).stream().map(k -> p+k)).filter(k -> !k.startsWith(".") && familyOf(k).equals(family)).forEach(k -> copied(r+classes+k));
    }
    places.stream().flatMap(e -> Stream.concat(Windows.names(Windows.machine+classes+"."+e+"\\OpenWithProgids").stream(), Windows.keys(Windows.machine+classes+packages+"."+e).stream())).filter(p -> !p.isEmpty()).forEach(p -> hidden(Windows.user+classes+p));
    places.forEach(e -> Stream.of("\\OpenWithProgids", "\\OpenWithList").forEach(k -> copied(fileExts+"."+e+k)));
    places.stream().filter(e -> d.verb() == Draft.Verb.set && extensions.contains(e) || choice(e).filter(p -> familyOf(p).equals(family) && (extensions.contains(e) || extensions.contains(typeOf(p)))).isPresent()).forEach(this::aside);
    kept(toasts, How.merged, () -> Windows.add(toasts, entry()+"\\tree"));
    folder(family);
    Windows.saved(home);
    return fresh;
  }
  private static String typeOf(String progId){ return low(progId.substring(familyOf(progId).length()).replaceFirst("^[.]", "")); }
  private static boolean mentions(String ext, String family){
    var names= Stream.of(Windows.user+classes+ext, Windows.machine+classes+ext, fileExts+ext).flatMap(k -> Windows.names(k+"\\OpenWithProgids").stream());
    var first= Stream.of(Windows.user, Windows.machine).flatMap(r -> Windows.text(r+classes+ext, "").stream());
    return Stream.of(names, first, choice(ext.substring(1)).stream()).flatMap(s -> s).anyMatch(p -> familyOf(p).equals(family));
  }
  static boolean isChosen(String e){ return Stream.of("", aside).anyMatch(a -> Windows.has(fileExts+a+"."+e+"\\UserChoice")); }
  private static Optional<String> choice(String e){ return Stream.of("\\UserChoiceLatest\\ProgId", "\\UserChoiceLatest", "\\UserChoice").flatMap(k -> Windows.text(fileExts+"."+e+k, "ProgId").stream()).findFirst(); }
  private String entry(){ return home+"\\"+fresh.getLast(); }
  private void kept(String place, How how, Runnable save){
    if (!known.add(low(place))){ return; }
    fresh.add("%06d".formatted(1 + Windows.keys(home).stream().mapToInt(Integer::parseInt).max().orElse(0)));
    save.run();
    Windows.write(entry(), "place", place);
    Windows.write(entry(), "how", how.name());
  }
  private void copied(String place){
    if (Windows.has(place)){ kept(place, How.copied, () -> saved(place, entry()+"\\tree")); }
    else{ kept(place, How.absent, () -> {}); }
  }
  private void hidden(String key){
    if (known.contains(low(key))){ return; }
    kept(key+"\\"+hides, How.hidden, () -> hides(key, entry()+"\\tree"));
  }
  private static void hides(String from, String to){ if (Windows.names(from).contains(hides)){ Windows.add(from, to, hides); } }
  private static void saved(String from, String to){
    Windows.add(from, to);
    if (!Windows.dump(from).equals(Windows.dump(to))){ throw new Error("Broken Environment"); }
  }
  private void aside(String e){
    var place= fileExts+"."+e;
    if (!Windows.has(place)){ kept(place, How.absent, () -> {}); return; }
    if (known.contains(low(place))){ return; }
    kept(place, How.aside, () -> {});
    if (!Windows.renamed(place, aside+"."+e)){
      Windows.removeTree(entry());
      fresh.removeLast();
      return;
    }
    Stream.of("\\OpenWithList", "\\OpenWithProgids").filter(k -> Windows.has(besides(place)+k)).forEach(k -> Windows.add(besides(place)+k, place+k));
  }
  private void folder(String family){
    var name= "IconsFor_"+family.chars().mapToObj("%04X"::formatted).collect(Collectors.joining());
    kept(icons.resolve(name).toString(), How.folder, () -> copied(icons.resolve(name), folders.resolve(name)));
  }
  private static void copied(Path from, Path to){
    Demo.gone(to);
    if (!Files.isDirectory(from)){ return; }
    try (var all= Files.list(from)){
      Files.createDirectories(to);
      for (var f : all.toList()){ Files.copy(f, to.resolve(f.getFileName())); }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  void undo(){ back(entries()); }
  void back(List<String> some){
    if (some.stream().anyMatch(e -> place(e).startsWith(Windows.machine)) && !Windows.isWritable(Windows.machine+classes)){ throw new Failed("UNDO_ALL needs an administrator", "The last time, an administrator started this demo. So some changes are for all the users of this computer.\nClose the demo. Right click the program file_association_manager, select Run as administrator, and press UNDO_ALL.", List.of()); }
    var touched= some.stream().map(WindowsUndo::place).filter(p -> p.startsWith(fileExts)).map(p -> p.substring(fileExts.length()).replaceFirst("\\\\.*", "")).collect(Collectors.toSet());
    some.stream().sorted(Comparator.comparing(WindowsUndo::turn)).toList().forEach(e -> back(e, touched));
    if (entries().isEmpty()){ Windows.removeTree(home); }
    Windows.typesChanged();
  }
  private static int turn(String entry){
    return switch(how(entry)){
      case merged -> 3;
      case hidden -> 2;
      case copied, folder -> 1;
      case aside -> 0;
      case absent -> place(entry).matches(".*\\\\FileExts\\\\[.][^\\\\]*") ? 0 : 1;
    };
  }
  private void back(String entry, Set<String> touched){
    var place= place(entry);
    var tree= home+"\\"+entry+"\\tree";
    switch(how(entry)){
      case absent -> Windows.removeTree(place);
      case merged -> {
        var there= Windows.names(tree);
        Windows.names(place).stream().filter(n -> !there.contains(n) && touched.contains(low(n.substring(n.lastIndexOf('_') + 1)))).forEach(n -> Windows.remove(place, n));
        Windows.add(tree, place);
      }
      case copied -> {
        Windows.clean(tree, place);
        saved(tree, place);
      }
      case hidden -> {
        var key= place.substring(0, place.length() - hides.length() - 1);
        Windows.remove(key, hides);
        if (Windows.has(key)){ hides(tree, key); }
        if (Windows.names(key).isEmpty() && Windows.keys(key).isEmpty()){ Windows.removeTree(key); }
      }
      case aside -> {
        if (Windows.has(besides(place))){
          Windows.removeTree(place);
          if (!Windows.renamed(besides(place), place.substring(fileExts.length()))){ throw new Error("Windows does not allow to rename "+besides(place)); }
        }
      }
      case folder -> copied(folders.resolve(Path.of(place).getFileName()), Path.of(place));
    }
    Windows.remove(home+"\\"+entry, "how");
    Windows.removeTree(home+"\\"+entry);
  }
}

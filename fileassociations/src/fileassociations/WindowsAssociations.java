package fileassociations;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class WindowsAssociations implements Desk{
  record Item(Kept kept, String progId, String icon){}
  record Ref(String ext, String progId, String key, Optional<String> value){}
  private static final String classes= "HKEY_CURRENT_USER\\Software\\Classes\\";
  static String machineClasses= "HKEY_LOCAL_MACHINE\\Software\\Classes\\";
  private static final String fileExts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  private static final String toasts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  private static final int regSz= 1;
  private static final int text= 0x10000006;
  private static final int keyRead= 0x20019;
  private static final int accessDenied= 5;
  private static final int nameMax= 16384;
  static Runnable notifyShell= () -> called("SHChangeNotify", null, 0x08000000, 0, MemorySegment.NULL, MemorySegment.NULL);
  public Optional<Map<String,String>> opener(){ return Util.mine(i -> Util.named(i, Set.of("explorer.exe"))).findFirst().map(_ -> Map.of()); }
  public List<Shown> inEffect(FamilyId f){ return declared(f).stream().filter(WindowsAssociations::inEffect).map(i -> new Shown(i.kept(), ByteBuffer.wrap(icon(i)))).toList(); }
  public List<IconAssociation> associations(){
    var held= items().stream().collect(Collectors.partitioningBy(WindowsAssociations::inEffect));
    return Stream.concat(held.get(true).stream(), held.get(false).stream()).map(WindowsAssociations::association).toList();
  }
  private static IconAssociation association(Item i){
    var f= new FamilyId(Util.lower(familyOf(i.progId())));
    return i.kept().association(f, i.icon(), f);
  }
  private static boolean inEffect(Item i){
    var chosen= choice("."+i.kept().extension()).flatMap(p -> item(i.kept().extension(), Util.lower(p)));
    var icon= icon(i);
    Predicate<Item> runs= c -> value(classes+c.progId()+"\\shell\\open\\command", "").equals(Optional.of(openCommand(c.kept().program())));
    return chosen.filter(c -> c.kept().equals(i.kept()) && Arrays.equals(icon(c), icon) && runs.test(c)).isPresent() && icon.length > 0;
  }
  static Optional<String> choice(String ext){ return userChoices(ext).flatMap(k -> progIdIn(k).stream()).findFirst().or(() -> value("HKEY_CLASSES_ROOT\\"+ext, "")); }
  private static Optional<String> progIdIn(String userChoice){ return value(userChoice.endsWith("Latest") ? userChoice+"\\ProgId" : userChoice, "ProgId"); }
  private static List<Item> declared(FamilyId f){ return items().stream().filter(i -> of(f, i.progId())).toList(); }
  private static List<Item> items(){ return refs().map(r -> Map.entry(r.ext(), Util.lower(r.progId()))).distinct().flatMap(e -> item(e.getKey(), e.getValue()).stream()).toList(); }
  private static Optional<Item> item(String ext, String progId){
    var program= Stream.of(classes, machineClasses).flatMap(c -> runs(c+progId).stream()).findFirst();
    var icon= Stream.of(classes, machineClasses).flatMap(c -> value(c+progId+"\\DefaultIcon", "").stream()).findFirst().orElse("");
    return program.map(p -> new Item(new Kept(ext, p), progId, icon));
  }
  private static Stream<Ref> refs(){
    var listed= Stream.of(classes, machineClasses, fileExts).flatMap(r -> extensions(r).flatMap(e -> valueNames(r+e+"\\OpenWithProgids").stream().map(n -> ref(e, n, r+e+"\\OpenWithProgids", Optional.of(n)))));
    var defaults= Stream.of(classes, machineClasses).flatMap(r -> extensions(r).flatMap(e -> value(r+e, "").stream().map(p -> ref(e, p, r+e, Optional.of("")))));
    var chosen= extensions(fileExts).flatMap(e -> userChoices(e).flatMap(k -> progIdIn(k).stream().map(p -> ref(e, p, k, Optional.empty()))));
    var toasted= valueNames(toasts).stream().filter(n -> n.contains("_.")).map(n -> ref(n.substring(n.lastIndexOf("_.") + 1), n.substring(0, n.lastIndexOf("_.")), toasts, Optional.of(n)));
    return Stream.of(listed, defaults, chosen, toasted).flatMap(r -> r).filter(r -> !r.progId().isEmpty());
  }
  private static Stream<Ref> keys(){ return Stream.of(classes, machineClasses).flatMap(r -> children(r).stream().filter(k -> !k.startsWith(".")).map(k -> ref(extensionOf(k), k, r+k, Optional.empty()))); }
  private static Ref ref(String ext, String progId, String key, Optional<String> value){ return new Ref(Util.lower(ext.replaceFirst("^[.]", "")), progId, key, value); }
  private static Stream<String> extensions(String root){ return children(root).stream().filter(k -> k.startsWith(".")); }
  private static List<String> children(String root){ return subkeys(root.substring(0, root.length() - 1)); }
  private static byte[] icon(Item i){ return Optional.of(i.icon()).filter(v -> v.endsWith(",0")).flatMap(v -> Util.path(v.substring(0, v.length() - 2))).map(Util::content).orElse(new byte[0]); }
  private static String familyOf(String progId){
    var name= progId.replaceFirst("^[.]+", "");
    return name.isEmpty() ? "prog_id_is_empty" : name.split("[.]", 2)[0];
  }
  private static String extensionOf(String key){ return key.contains(".") ? key.substring(key.indexOf('.') + 1) : ""; }
  private static boolean of(FamilyId f, String progId){ return Util.lower(familyOf(progId)).equals(Util.lower(f.name())); }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.ico(fa, picture).map(List::of); }
  public List<Kept> stored(FamilyId f){ return declared(f).stream().map(Item::kept).toList(); }
  static Optional<FilePath> runs(String key){ return value(key+"\\shell\\open\\command", "").map(Pattern.compile("\"([^\"<>|?*]*)\".*|([^ \"<>|?*]+)(?: .*)?")::matcher).filter(Matcher::matches).flatMap(m -> Util.path(m.group(1) != null ? m.group(1) : m.group(2))).map(FileAssociations::path); }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){
    var blocked= icons.keySet().stream().map(o -> o.extension().name()).filter(e -> !ableToChange(f, e)).toList();
    return new Obstacles(ownNotWritable(f), blocked);
  }
  private static boolean ableToChange(FamilyId f, String e){
    var ext= "."+e;
    var keys= Stream.of(classes+ext, classes+ext+"\\OpenWithProgids", fileExts+ext+"\\OpenWithProgids", toasts).allMatch(WindowsAssociations::writable);
    var trees= Stream.concat(Stream.of(classes+progId(f, e)), userChoices(ext)).flatMap(k -> tree(k).stream()).allMatch(WindowsAssociations::deletable);
    var machine= valueNames(machineClasses+ext+"\\OpenWithProgids").stream().filter(n -> !n.isEmpty() && !n.equalsIgnoreCase(progId(f, e))).noneMatch(WindowsAssociations::exists);
    return keys && trees && machine && type(classes+ext, "").filter(t -> t != regSz).isEmpty();
  }
  private static boolean exists(String progId){ return Stream.of(classes, machineClasses).anyMatch(c -> status(c+progId, keyRead) == 0); }
  private static List<Path> ownNotWritable(FamilyId f){ return Stream.concat(Stream.of(own(f)), icons(f).stream()).filter(p -> !Util.changeable(p)).toList(); }
  private static List<Path> icons(FamilyId f){ return Util.entries(own(f)).stream().filter(p -> p.getFileName().toString().matches(f.name()+"_[0-9a-f]{16}[.]ico")).toList(); }
  private static List<Path> unused(FamilyId f){
    var used= children(classes).stream().filter(k -> !k.startsWith(".")).flatMap(p -> value(classes+p+"\\DefaultIcon", "").stream()).toList();
    return icons(f).stream().filter(p -> !used.contains(p+",0")).toList();
  }
  public Obstacles commit(FamilyId f, Map<Objective,List<byte[]>> icons){
    var res= obstacles(f, icons);
    if (res.none()){ committed(f, icons); }
    return res;
  }
  public Obstacles release(FamilyId f, Predicate<String> gone){ return release(f, gone, false); }
  public Obstacles eradicate(FamilyId f){ return release(f, _ -> true, true); }
  private Obstacles release(FamilyId f, Predicate<String> gone, boolean everything){
    var leaving= Stream.concat(refs(), keys()).filter(r -> of(f, r.progId()) && gone.test(r.ext())).toList();
    if (leaving.isEmpty() && (!everything || unused(f).isEmpty())){ return new Obstacles(List.of(), List.of()); }
    var res= new Obstacles(ownNotWritable(f), leaving.stream().filter(r -> !ableToRelease(r)).map(Ref::ext).distinct().toList());
    if (res.none()){ released(f, leaving, everything); }
    return res;
  }
  private static boolean ableToRelease(Ref r){
    if (r.key().startsWith(machineClasses)){ return false; }
    if (r.value().isEmpty()){ return tree(r.key()).stream().allMatch(WindowsAssociations::deletable); }
    return writable(r.key()) && (r.key().equals(toasts) || deletable(r.key()));
  }
  private void committed(FamilyId f, Map<Objective,List<byte[]>> icons){
    for (var o : icons.keySet()){
      var e= "."+o.extension().name();
      var progId= progId(f, o.extension().name());
      userChoices(e).forEach(WindowsAssociations::deleteKey);
      var ico= icons.get(o).getFirst();
      var file= own(f).resolve(f.name()+"_"+Util.hash(ico)+".ico");
      Util.write(file, ico);
      deleteKey(classes+progId);
      set(classes+progId+"\\DefaultIcon", "", file+",0");
      set(classes+progId+"\\shell\\open\\command", "", openCommand(o.program()));
      set(classes+e, "", progId);
      Stream.of(classes+e+"\\OpenWithProgids", fileExts+e+"\\OpenWithProgids").forEach(k -> valueNames(k).stream().filter(n -> !n.equalsIgnoreCase(progId)).forEach(n -> deleteValue(k, n)));
      set(classes+e+"\\OpenWithProgids", progId, "");
      succeeded(reg("RegSetKeyValueW", toasts, wide(progId+"_"+e), 4, Arena.ofAuto().allocate(ValueLayout.JAVA_INT), 4));
    }
    tidyIcons(f, unused(f));
    notifyShell.run();
  }
  private void released(FamilyId f, List<Ref> leaving, boolean everything){
    var orphans= unused(f);
    leaving.forEach(r -> r.value().ifPresentOrElse(v -> deleteValue(r.key(), v), () -> deleteKey(r.key())));
    leaving.stream().map(Ref::key).filter(k -> !k.equals(toasts)).distinct().forEach(WindowsAssociations::emptied);
    tidyIcons(f, unused(f).stream().filter(p -> everything || !orphans.contains(p)).toList());
    notifyShell.run();
  }
  private static void emptied(String key){
    if (!subkeys(key).isEmpty() || !valueNames(key).isEmpty()){ return; }
    deleteKey(key);
    if (key.endsWith("\\OpenWithProgids")){ emptied(key.substring(0, key.lastIndexOf('\\'))); }
  }
  private static void tidyIcons(FamilyId f, List<Path> icons){
    icons.forEach(p -> Util.ofV(() -> Files.delete(p)));
    if (Files.isDirectory(own(f)) && Util.entries(own(f)).isEmpty()){ Util.ofV(() -> Files.delete(own(f))); }
  }
  private static Stream<String> userChoices(String ext){ return Stream.of(fileExts+ext+"\\UserChoiceLatest", fileExts+ext+"\\UserChoice"); }
  private static List<String> tree(String key){ return Stream.concat(Stream.of(key), subkeys(key).stream().flatMap(s -> tree(key+"\\"+s).stream())).toList(); }
  private static boolean deletable(String key){ return status(key, 0x00010000) != accessDenied; }
  private static boolean writable(String key){ return status(key, 0x2001f) != accessDenied; }
  private static int status(String key, int access){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    var status= reg("RegOpenKeyExW", key, 0, access, result);
    if (status == 0){ call("RegCloseKey", result.get(ValueLayout.ADDRESS, 0)); }
    return status;
  }
  @SuppressWarnings("restricted")
  private static Path own(FamilyId f){
    var folder= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    succeeded(call("SHGetKnownFolderPath", Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, HexFormat.of().parseHex("8527b3f1ba6fcf4f9d557b8e7f157091")), 0, MemorySegment.NULL, folder));
    var text= folder.get(ValueLayout.ADDRESS, 0);
    var res= Path.of(text.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE), f.name());
    called("CoTaskMemFree", null, text);
    return res;
  }
  private static String openCommand(FilePath program){ return "\""+program.javaPath()+"\" \"%1\""; }
  private static String progId(FamilyId f, String e){ return f.name()+"."+e; }
  static Optional<String> value(String key, String name){
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    size.set(ValueLayout.JAVA_INT, 0, 1024);
    var data= Arena.ofAuto().allocate(1024);
    var status= reg("RegGetValueW", key, wide(name), text, MemorySegment.NULL, data, size);
    if (status == 234){ data = Arena.ofAuto().allocate(size.get(ValueLayout.JAVA_INT, 0)); status = reg("RegGetValueW", key, wide(name), text, MemorySegment.NULL, data, size); }
    return status == 0 ? Optional.of(string(data)) : Optional.empty();
  }
  private static Optional<Integer> type(String key, String name){
    var type= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    var status= reg("RegGetValueW", key, wide(name), 0x1000ffff, type, MemorySegment.NULL, MemorySegment.NULL);
    return status == 0 ? Optional.of(type.get(ValueLayout.JAVA_INT, 0)) : Optional.empty();
  }
  private static List<String> valueNames(String key){ return enumerated("RegEnumValueW", key); }
  private static List<String> subkeys(String key){ return enumerated("RegEnumKeyExW", key); }
  private static List<String> enumerated(String enumerate, String key){
    var result= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    if (reg("RegOpenKeyExW", key, 0, keyRead, result) != 0){ return List.of(); }
    var handle= result.get(ValueLayout.ADDRESS, 0);
    var name= Arena.ofAuto().allocate(2L * nameMax + 2);
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    var res= new ArrayList<String>();
    var status= 0;
    for (int i= 0; status == 0; i += 1){
      size.set(ValueLayout.JAVA_INT, 0, nameMax);
      status= call(enumerate, handle, i, name, size, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL);
      if (status == 0){ res.add(Util.windowsString(name.asSlice(0, 2L*size.get(ValueLayout.JAVA_INT, 0)).toArray(ValueLayout.JAVA_BYTE))); }
    }
    assert status == 259;
    call("RegCloseKey", handle);
    return List.copyOf(res);
  }
  private static void set(String key, String name, String value){
    var data= wide(value);
    succeeded(reg("RegSetKeyValueW", key, wide(name), regSz, data, (int)data.byteSize()));
  }
  private static void deleteKey(String key){ succeeded(reg("RegDeleteTreeW", key)); }
  private static void deleteValue(String key, String name){ succeeded(reg("RegDeleteKeyValueW", key, wide(name))); }
  private static void succeeded(int status){ if (status != 0 && status != 2){ throw new Error("Broken Environment"); } }
  private static MemorySegment wide(String s){ return Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, Util.windowsBytes(s+"\0")); }
  private static String string(MemorySegment wide){
    var all= Util.windowsString(wide.toArray(ValueLayout.JAVA_BYTE));
    return all.substring(0, all.indexOf('\0'));
  }
  private static int reg(String function, String key, Object... rest){
    var root= MemorySegment.ofAddress(key.startsWith("HKEY_CLASSES_ROOT\\") ? 0x80000000 : key.startsWith("HKEY_LOCAL_MACHINE\\") ? 0x80000002 : 0x80000001);
    var sub= wide(key.substring(key.indexOf('\\') + 1));
    return call(function, Stream.concat(Stream.of(root, sub), Stream.of(rest)).toArray());
  }
  private static final class Native{ static final SymbolLookup lib= Stream.of("advapi32.dll", "shell32.dll", "ole32.dll").map(Util::library).reduce(SymbolLookup::or).orElseThrow(); }
  private static Object called(String function, MemoryLayout res, Object... args){
    var layouts= Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new);
    return Util.call(Native.lib, function, res, layouts, args);
  }
  private static int call(String function, Object... args){ return (int)called(function, ValueLayout.JAVA_INT, args); }
}

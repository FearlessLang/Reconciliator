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
  record Item(Kept kept, String progId, Path iconFile){}
  private static final String classes= "HKEY_CURRENT_USER\\Software\\Classes\\";
  private static final String machineClasses= "HKEY_LOCAL_MACHINE\\Software\\Classes\\";
  private static final String fileExts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  private static final String toasts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  private static final int regSz= 1;
  private static final int text= 0x10000006;
  private static final int keyRead= 0x20019;
  private static final int accessDenied= 5;
  private static final int nameMax= 16384;
  static Runnable notifyShell= () -> called("SHChangeNotify", null, 0x08000000, 0, MemorySegment.NULL, MemorySegment.NULL);
  public Optional<Map<String,String>> opener(){ return Util.mine(i -> Util.named(i, Set.of("explorer.exe"))).findFirst().map(_ -> Map.of()); }
  public List<Shown> inEffect(FamilyId f){ return declared(f).stream().filter(WindowsAssociations::inEffect).map(i -> new Shown(i.kept(), ByteBuffer.wrap(Util.content(i.iconFile())))).toList(); }
  public List<IconAssociation> associations(){
    var held= families().stream().flatMap(f -> declared(f).stream().map(i -> Map.entry(f, i))).collect(Collectors.partitioningBy(e -> inEffect(e.getValue())));
    return Stream.concat(held.get(true).stream(), held.get(false).stream()).map(e -> e.getValue().kept().association(e.getKey(), e.getValue().iconFile().toString(), e.getKey())).toList();
  }
  private static boolean inEffect(Item i){
    var chosen= choice("."+i.kept().extension()).flatMap(WindowsAssociations::item);
    var icon= Util.content(i.iconFile());
    Predicate<Item> runs= c -> value(classes+c.progId()+"\\shell\\open\\command", "").equals(Optional.of(openCommand(c.kept().program())));
    return chosen.filter(c -> c.kept().equals(i.kept()) && Arrays.equals(Util.content(c.iconFile()), icon) && runs.test(c)).isPresent() && icon.length > 0;
  }
  static Optional<String> choice(String ext){ return userChoices(ext).flatMap(k -> progIdIn(k).stream()).findFirst().or(() -> value("HKEY_CLASSES_ROOT\\"+ext, "")); }
  private static Optional<String> progIdIn(String userChoice){ return value(userChoice.endsWith("Latest") ? userChoice+"\\ProgId" : userChoice, "ProgId"); }
  private static List<Item> declared(FamilyId f){ return progIds(f).stream().map(WindowsAssociations::item).flatMap(Optional::stream).toList(); }
  private static Optional<Item> item(String progId){
    var program= runs(classes+progId);
    var icon= value(classes+progId+"\\DefaultIcon", "").filter(v -> v.endsWith(",0")).flatMap(v -> Util.path(v.substring(0, v.length() - 2)));
    if (program.isEmpty() || icon.isEmpty()){ return Optional.empty(); }
    return Optional.of(new Item(new Kept(extensionOf(progId), program.get()), progId, icon.get()));
  }
  private static List<String> libraryProgIds(){ return subkeys(classes.substring(0, classes.length() - 1)).stream().map(Util::lower).filter(k -> k.matches("[a-z]+[.].+")).toList(); }
  private static List<String> progIds(FamilyId f){
    var keys= subkeys(classes.substring(0, classes.length() - 1));
    var exts= keys.stream().filter(k -> k.startsWith(".")).toList();
    var defaults= exts.stream().flatMap(e -> value(classes+e, "").stream());
    var opened= exts.stream().flatMap(e -> valueNames(classes+e+"\\OpenWithProgids").stream());
    var toasted= valueNames(toasts).stream().map(n -> n.replaceFirst("_[.].*", ""));
    var explorer= subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().flatMap(e -> valueNames(fileExts+e+"\\OpenWithProgids").stream());
    var names= Stream.of(keys.stream(), defaults, opened, toasted, explorer).flatMap(n -> n).map(Util::lower);
    return names.filter(n -> of(f, n)).distinct().toList();
  }
  private static boolean of(FamilyId f, String progId){ return Util.lower(progId).startsWith(f.name()+"."); }
  private static String extensionOf(String progId){ return Util.lower(progId.substring(progId.indexOf('.') + 1)); }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.ico(fa, picture).map(List::of); }
  public List<Kept> stored(FamilyId f){ return declared(f).stream().map(Item::kept).toList(); }
  private static List<FamilyId> families(){ return libraryProgIds().stream().map(k -> new FamilyId(k.substring(0, k.indexOf('.')))).distinct().toList(); }
  static Optional<FilePath> runs(String key){ return value(key+"\\shell\\open\\command", "").map(Pattern.compile("\"([^\"<>|?*]*)\".*|([^ \"<>|?*]+)(?: .*)?")::matcher).filter(Matcher::matches).flatMap(m -> Util.path(m.group(1) != null ? m.group(1) : m.group(2))).map(FileAssociations::path); }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){
    var blocked= icons.keySet().stream().map(o -> o.extension().name()).filter(e -> !ableToChange(f, e)).toList();
    return new Obstacles(ownNotWritable(f), blocked);
  }
  private static boolean ableToChange(FamilyId f, String e){
    var ext= "."+e;
    var keys= Stream.of(classes+ext, classes+ext+"\\OpenWithProgids", toasts).allMatch(WindowsAssociations::writable);
    var trees= Stream.concat(Stream.of(classes+progId(f, e)), userChoices(ext)).flatMap(k -> tree(k).stream()).allMatch(WindowsAssociations::deletable);
    return keys && trees && type(classes+ext, "").filter(t -> t != regSz).isEmpty();
  }
  private static List<Path> ownNotWritable(FamilyId f){ return Stream.concat(Stream.of(own()), icons(f).stream()).filter(p -> !Util.changeable(p)).toList(); }
  private static List<Path> icons(FamilyId f){ return Util.entries(own()).stream().filter(p -> p.getFileName().toString().matches(f.name()+"_[0-9a-f]{16}[.]ico")).toList(); }
  private static List<Path> unused(FamilyId f){
    var used= libraryProgIds().stream().flatMap(p -> value(classes+p+"\\DefaultIcon", "").stream()).toList();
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
    var leavingProgIds= progIds(f).stream().filter(p -> gone.test(extensionOf(p))).toList();
    var userChoiceKeys= subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().filter(k -> k.startsWith(".") && gone.test(Util.lower(k.substring(1)))).flatMap(WindowsAssociations::userChoices).filter(k -> progIdIn(k).filter(p -> of(f, p)).isPresent()).toList();
    var machineKeys= subkeys(machineClasses.substring(0, machineClasses.length() - 1));
    var machineExts= machineKeys.stream().filter(k -> k.startsWith(".")).toList();
    var machineNames= Stream.of(machineKeys.stream(), machineExts.stream().flatMap(e -> value(machineClasses+e, "").stream()), machineExts.stream().flatMap(e -> valueNames(machineClasses+e+"\\OpenWithProgids").stream()));
    var machine= machineNames.flatMap(n -> n).filter(n -> of(f, n)).map(WindowsAssociations::extensionOf).filter(gone).toList();
    if (leavingProgIds.isEmpty() && userChoiceKeys.isEmpty() && (!everything || unused(f).isEmpty()) && machine.isEmpty()){ return new Obstacles(List.of(), List.of()); }
    var exts= Stream.concat(leavingProgIds.stream().map(WindowsAssociations::extensionOf), userChoiceKeys.stream().map(k -> Util.lower(k.substring(fileExts.length() + 1, k.indexOf('\\', fileExts.length())))));
    var blocked= Stream.concat(exts.filter(e -> !ableToRelease(e, leavingProgIds, userChoiceKeys)), machine.stream()).distinct().toList();
    var res= new Obstacles(ownNotWritable(f), blocked);
    if (res.none()){ released(f, leavingProgIds, userChoiceKeys, everything); }
    return res;
  }
  private void committed(FamilyId f, Map<Objective,List<byte[]>> icons){
    for (var o : icons.keySet()){
      var e= "."+o.extension().name();
      var progId= progId(f, o.extension().name());
      userChoices(e).forEach(WindowsAssociations::deleteKey);
      var ico= icons.get(o).getFirst();
      var file= own().resolve(f.name()+"_"+Util.hash(ico)+".ico");
      Util.write(file, ico);
      deleteKey(classes+progId);
      set(classes+progId+"\\DefaultIcon", "", file+",0");
      set(classes+progId+"\\shell\\open\\command", "", openCommand(o.program()));
      set(classes+e, "", progId);
      set(classes+e+"\\OpenWithProgids", progId, "");
      succeeded(reg("RegSetKeyValueW", toasts, wide(progId+"_"+e), 4, Arena.ofAuto().allocate(ValueLayout.JAVA_INT), 4));
    }
    tidyIcons(unused(f));
    notifyShell.run();
  }
  private static boolean ableToRelease(String e, List<String> leavingProgIds, List<String> userChoiceKeys){
    var progIds= leavingProgIds.stream().filter(p -> extensionOf(p).equals(e)).toList();
    var keys= progIds.stream().flatMap(p -> touched(p).stream()).allMatch(k -> writable(k) && deletable(k)) && writable(toasts);
    var choices= userChoiceKeys.stream().filter(k -> Util.lower(k).startsWith(Util.lower(fileExts+"."+e+"\\")));
    return keys && Stream.concat(progIds.stream().map(p -> classes+p), choices).flatMap(k -> tree(k).stream()).allMatch(WindowsAssociations::deletable);
  }
  private static List<String> touched(String progId){
    var low= Util.lower(progId);
    var exts= subkeys(classes.substring(0, classes.length() - 1)).stream().filter(k -> k.startsWith(".")).map(k -> classes+k);
    var named= exts.filter(k -> value(k, "").map(Util::lower).equals(Optional.of(low)) || valueNames(k+"\\OpenWithProgids").stream().anyMatch(n -> Util.lower(n).equals(low)));
    var explorer= subkeys(fileExts.substring(0, fileExts.length() - 1)).stream().map(k -> fileExts+k+"\\OpenWithProgids").filter(k -> valueNames(k).stream().anyMatch(n -> Util.lower(n).equals(low)));
    return Stream.concat(named.flatMap(k -> Stream.of(k, k+"\\OpenWithProgids")), explorer).toList();
  }
  private void released(FamilyId f, List<String> leavingProgIds, List<String> userChoiceKeys, boolean everything){
    var orphans= unused(f);
    userChoiceKeys.forEach(WindowsAssociations::deleteKey);
    leavingProgIds.forEach(WindowsAssociations::dropped);
    tidyIcons(unused(f).stream().filter(p -> everything || !orphans.contains(p)).toList());
    notifyShell.run();
  }
  private static void dropped(String progId){
    var low= Util.lower(progId);
    var keys= touched(progId);
    var opened= keys.stream().filter(k -> k.endsWith("\\OpenWithProgids") && valueNames(k).stream().anyMatch(n -> Util.lower(n).equals(low))).toList();
    opened.forEach(k -> valueNames(k).stream().filter(n -> Util.lower(n).equals(low)).forEach(n -> deleteValue(k, n)));
    for (var k : keys.stream().filter(k -> !k.endsWith("\\OpenWithProgids")).toList()){
      if (value(k, "").map(Util::lower).equals(Optional.of(low))){ deleteValue(k, ""); }
      if (opened.contains(k+"\\OpenWithProgids") && valueNames(k+"\\OpenWithProgids").isEmpty() && subkeys(k+"\\OpenWithProgids").isEmpty()){ deleteKey(k+"\\OpenWithProgids"); }
      if (subkeys(k).isEmpty() && valueNames(k).isEmpty()){ deleteKey(k); }
    }
    deleteKey(classes+progId);
    valueNames(toasts).stream().filter(n -> Util.lower(n).startsWith(low+"_.")).forEach(n -> deleteValue(toasts, n));
  }
  private static void tidyIcons(List<Path> icons){
    icons.forEach(p -> Util.ofV(() -> Files.delete(p)));
    if (Files.isDirectory(own()) && Util.entries(own()).isEmpty()){ Util.ofV(() -> Files.delete(own())); }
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
  private static Path own(){
    var folder= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    succeeded(call("SHGetKnownFolderPath", Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, HexFormat.of().parseHex("8527b3f1ba6fcf4f9d557b8e7f157091")), 0, MemorySegment.NULL, folder));
    var text= folder.get(ValueLayout.ADDRESS, 0);
    var res= Path.of(text.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE), "fileassociations");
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
      name.fill((byte)0);
      status= call(enumerate, handle, i, name, size, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL);
      if (status == 0){ res.add(string(name)); }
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

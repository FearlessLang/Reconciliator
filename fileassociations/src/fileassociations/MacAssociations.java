package fileassociations;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

final class MacAssociations implements Desk{
  record SystemType(String type, Path bundle){}
  record Item(Objective objective, String type, String iconName){}
  static Function<String,List<SystemType>> systemTypes= MacAssociations::systemTypesNatively;
  static Function<String,List<String>> tags= MacAssociations::tagsNatively;
  static ToIntFunction<Path> register= MacAssociations::registerNatively;
  static Function<String,Optional<Path>> holder= MacAssociations::holderNatively;
  static List<String> reload= List.of("killall", "lsd");
  static String launchServices= "com.apple.LaunchServices/com.apple.launchservices.secure";
  private static final String library= "fileassociations";
  private static final Pattern bundleName= Pattern.compile("([a-z]+)_[0-9a-f]{16}[.]app");
  private static final Pattern programLine= Pattern.compile("program ((?:[0-9a-f]{2})+)");
  private static final Pattern itemLine= Pattern.compile("(\\S+) (\\S+) ([0-9a-f]{16}[.]icns) ((?:[0-9a-f]{2})+)");
  private static final int cfUtf8= 0x08000100;
  private static final Path nowhere= Path.of("/");
  public List<Kept> inEffect(FamilyId f){ return held(f).values().stream().filter(e -> e.getKey().equals(bundle(f, e.getValue().objective().program())) && holds(e.getValue())).map(e -> Kept.of(e.getValue().objective())).toList(); }
  private static boolean holds(Item i){ return holder.apply(i.objective().extension().name()).stream().flatMap(h -> items(h).stream()).anyMatch(x -> x.type().equalsIgnoreCase(i.type()) && x.objective().program().equals(i.objective().program()) && x.objective().picture().equals(i.objective().picture())); }
  public byte[] icon(FamilyId f, Kept k){
    var e= Util.one(held(f).values().stream().filter(x -> Kept.of(x.getValue().objective()).equals(k)));
    return Util.content(e.getKey().resolve("Contents/Resources").resolve(e.getValue().iconName()));
  }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.icns(fa, picture).map(List::of); }
  public List<Kept> stored(FamilyId f){ return declared(f).stream().map(i -> Kept.of(i.objective())).toList(); }
  public List<FamilyId> families(){ return bundles().stream().map(MacAssociations::familyOf).distinct().toList(); }
  static Path own(){ return Path.of(System.getProperty("user.home"), "Library", "Application Support", library); }
  private static List<Path> bundles(){ return Util.entries(own()).stream().filter(p -> familyIn(p).isPresent()).toList(); }
  private static Optional<FamilyId> familyIn(Path bundle){
    var m= bundleName.matcher(bundle.getFileName().toString());
    return m.matches() ? Optional.of(new FamilyId(m.group(1))) : Optional.empty();
  }
  private static List<Path> bundles(FamilyId f){ return bundles().stream().filter(b -> familyOf(b).equals(f)).toList(); }
  private static FamilyId familyOf(Path bundle){ return familyIn(bundle).orElseThrow(); }
  private static Path objectivesFile(Path bundle){ return bundle.resolve("Contents/Resources/objectives.txt"); }
  static List<String> objectiveLines(Path bundle){ return Util.lines(objectivesFile(bundle)); }
  private static Path bundle(FamilyId f, Path program){ return own().resolve(f.name()+"_"+Util.hash(Util.bytes(program))+".app"); }
  private static String identifier(Path bundle){ return familyOf(bundle).name()+"."+bundle.getFileName().toString().replaceFirst("[.]app$", "").replaceFirst(".*_", ""); }
  private static String identifiers(FamilyId f){ return f.name()+"."; }
  static Optional<Path> programIn(List<String> lines){ return lines.stream().map(programLine::matcher).filter(Matcher::matches).findFirst().flatMap(m -> Util.unhex(m.group(1))); }
  private static List<Item> items(Path bundle){
    var lines= objectiveLines(bundle);
    var program= programIn(lines);
    if (program.isEmpty()){ return List.of(); }
    return lines.stream().map(itemLine::matcher).filter(Matcher::matches).flatMap(m -> item(program.get(), m).stream()).toList();
  }
  private static Optional<Item> item(Path program, Matcher m){
    var e= Extension.read(m.group(1));
    var picture= Util.unhex(m.group(4));
    if (e.isEmpty() || picture.isEmpty()){ return Optional.empty(); }
    return Optional.of(new Item(new Objective(e.get(), program, picture.get()), m.group(2), m.group(3)));
  }
  private static List<Item> declared(FamilyId f){ return held(f).values().stream().map(Map.Entry::getValue).toList(); }
  private static Map<Extension,Map.Entry<Path,Item>> held(FamilyId f){
    var res= new LinkedHashMap<Extension,Map.Entry<Path,Item>>();
    for (var b : bundles(f)){ items(b).forEach(i -> res.put(i.objective().extension(), Map.entry(b, i))); }
    return res;
  }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){
    var objectives= List.copyOf(icons.keySet());
    var inEffect= Stream.concat(objectives.stream().map(Kept::of), families().stream().flatMap(g -> inEffect(g).stream())).toList();
    var shaped= handlersShaped(storedHandlers());
    var blocked= objectives.stream().filter(o -> !shaped || covered(o, inEffect)).map(o -> o.extension().name()).toList();
    return new Obstacles(notWritable(f), blocked);
  }
  private static boolean covered(Objective o, List<Kept> held){
    var type= systemType(o.extension()).map(SystemType::type);
    var set= held.stream().filter(x -> x.program().equals(o.program()) && x.picture().equals(o.picture())).map(Kept::extension).toList();
    return type.map(t -> otherTags(t, o.extension())).orElse(List.of()).stream().anyMatch(t -> !set.contains(t));
  }
  private static List<String> otherTags(String type, Extension e){ return tags.apply(type).stream().map(Util::lower).filter(t -> !t.equals(e.name())).toList(); }
  private static Obstacles releaseObstacles(FamilyId f, List<Item> leaving){
    var kept= declared(f).stream().filter(i -> !leaving.contains(i)).map(i -> Util.lower(i.type())).toList();
    var blocked= leaving.stream().filter(i -> kept.contains(Util.lower(i.type()))).map(i -> i.objective().extension().name()).distinct().toList();
    return new Obstacles(notWritable(f), blocked);
  }
  private static LinkedHashMap<Path,List<Item>> remaining(FamilyId f, Predicate<Extension> gone){
    var res= new LinkedHashMap<Path,List<Item>>();
    var whole= whole(f, gone);
    for (var b : bundles(f)){
      var rest= items(b).stream().filter(i -> !gone.test(i.objective().extension())).toList();
      if (whole || named(b).anyMatch(gone)){ res.put(b, rest); }
    }
    return res;
  }
  private static Stream<Extension> named(Path bundle){ return objectiveLines(bundle).stream().map(itemLine::matcher).filter(Matcher::matches).flatMap(m -> Extension.read(m.group(1)).stream()); }
  private static boolean whole(FamilyId f, Predicate<Extension> gone){ return bundles(f).stream().flatMap(MacAssociations::named).allMatch(gone); }
  private static List<Item> leaving(Map<Path,List<Item>> remaining){ return remaining.entrySet().stream().flatMap(MacAssociations::goneItems).toList(); }
  private static Stream<Item> goneItems(Map.Entry<Path,List<Item>> rest){ return items(rest.getKey()).stream().filter(i -> !rest.getValue().contains(i)); }
  private static List<Path> notWritable(FamilyId f){
    var bundles= bundles(f).stream().flatMap(b -> Util.tree(b).stream().filter(Files::isDirectory));
    return Stream.concat(Stream.of(own(), previous(f)), bundles).filter(p -> !Util.changeable(p)).distinct().toList();
  }
  private static Optional<SystemType> systemType(Extension e){ return systemTypes.apply(e.name()).stream().filter(d -> !d.bundle().startsWith(own())).findFirst(); }
  public Obstacles commit(FamilyId f, Map<Objective,List<byte[]>> icons){
    var res= obstacles(f, icons);
    if (res.none()){ committed(f, icons); }
    return res;
  }
  public Obstacles release(FamilyId f, Predicate<String> gone){ return release(f, e -> gone.test(e.name()), false); }
  public Obstacles eradicate(FamilyId f){ return release(f, _ -> true, true); }
  private Obstacles release(FamilyId f, Predicate<Extension> gone, boolean everything){
    var remaining= remaining(f, gone);
    if (!handlersShaped(storedHandlers())){ return new Obstacles(remaining.isEmpty() && !(everything && Files.exists(previous(f))) ? List.of() : List.of(preferences()), List.of()); }
    Predicate<String> released= t -> everything || releasedType(f, gone, Util.lower(t));
    var all= handlersCopy();
    var saved= handlers(read(previous(f)));
    var handled= LongStream.range(0, count(all)).anyMatch(i -> ofRelease(f, gone, everything, all, i)) || LongStream.range(0, count(saved)).anyMatch(i -> type(saved, i).filter(released).isPresent()) || everything && Files.exists(previous(f));
    if (remaining.isEmpty() && !handled){ return new Obstacles(List.of(), List.of()); }
    var leaving= leaving(remaining);
    var res= releaseObstacles(f, leaving);
    if (res.none()){ released(f, remaining, leaving, gone, everything); }
    return res;
  }
  private static boolean ofRelease(FamilyId f, Predicate<Extension> gone, boolean everything, MemorySegment all, long i){
    if (roles(all, i).noneMatch(r -> roleOf(f, r))){ return false; }
    var tagged= field(all, i, "LSHandlerContentTagClass").equals(Optional.of("public.filename-extension")) && field(all, i, "LSHandlerContentTag").flatMap(Extension::read).filter(gone).isPresent();
    return everything || tagged || type(all, i).filter(t -> releasedType(f, gone, Util.lower(t))).isPresent();
  }
  private static Item fresh(FamilyId f, Objective o, byte[] icns){ return new Item(o, systemType(o.extension()).map(SystemType::type).orElse(identifiers(f)+o.extension().name()), Util.hash(icns)+".icns"); }
  private static List<Item> itemsOf(FamilyId f, Path bundle, List<Item> items){ return items.stream().filter(i -> bundle(f, i.objective().program()).equals(bundle)).toList(); }
  private void committed(FamilyId f, Map<Objective,List<byte[]>> icons){
    var objectives= List.copyOf(icons.keySet());
    var exts= objectives.stream().map(Objective::extension).toList();
    var fresh= objectives.stream().map(o -> fresh(f, o, icons.get(o).getFirst())).toList();
    var current= declared(f);
    var next= Stream.concat(current.stream().filter(i -> !exts.contains(i.objective().extension())), fresh.stream()).toList();
    var touched= Stream.concat(objectives.stream(), current.stream().map(Item::objective).filter(o -> exts.contains(o.extension()))).map(o -> bundle(f, o.program())).distinct().toList();
    touched.forEach(b -> bundled(f, b, itemsOf(f, b, next), icons));
    var handlers= new LinkedHashMap<String,String>();
    fresh.forEach(i -> handlers.put(i.type(), identifier(bundle(f, i.objective().program()))));
    choose(f, handlers);
  }
  private void released(FamilyId f, Map<Path,List<Item>> remaining, List<Item> leaving, Predicate<Extension> gone, boolean everything){
    var saved= handlers(read(previous(f)));
    var savedTypes= LongStream.range(0, count(saved)).boxed().flatMap(i -> type(saved, i).stream()).filter(t -> everything || releasedType(f, gone, Util.lower(t)));
    var types= Stream.concat(leaving.stream().map(Item::type), savedTypes).map(Util::lower).collect(Collectors.toUnmodifiableSet());
    var roles= remaining.keySet().stream().map(MacAssociations::identifier).collect(Collectors.toUnmodifiableSet());
    var emptied= remaining.keySet().stream().filter(b -> named(b).allMatch(gone)).map(MacAssociations::identifier).collect(Collectors.toUnmodifiableSet());
    remaining.forEach((b, rest) -> left(f, b, rest, gone));
    restored(f, types, roles, emptied, gone, everything);
    if (Files.isDirectory(own()) && Util.entries(own()).isEmpty()){ Util.ofV(() -> Files.delete(own())); }
    Util.req(reload);
  }
  private static void left(FamilyId f, Path bundle, List<Item> rest, Predicate<Extension> gone){
    if (!items(bundle).isEmpty()){ bundled(f, bundle, rest, Map.of()); return; }
    var lines= objectiveLines(bundle).stream().filter(l -> !itemLine.matcher(l).matches() || Extension.read(l.substring(0, l.indexOf(' '))).filter(gone).isEmpty()).toList();
    if (lines.stream().noneMatch(l -> itemLine.matcher(l).matches())){ removed(f, bundle); return; }
    declared(f, bundle, lines);
    registered(bundle);
  }
  private static void bundled(FamilyId f, Path bundle, List<Item> items, Map<Objective,List<byte[]>> icns){
    if (items.isEmpty()){ removed(f, bundle); return; }
    var contents= bundle.resolve("Contents");
    var program= items.getFirst().objective().program();
    items.stream().filter(i -> icns.containsKey(i.objective())).forEach(i -> Util.write(contents.resolve("Resources").resolve(i.iconName()), icns.get(i.objective()).getFirst()));
    declared(f, bundle, Stream.concat(Stream.of("program "+Util.hex(program)), items.stream().map(i -> i.objective().extension().name()+" "+i.type()+" "+i.iconName()+" "+Util.hex(i.objective().picture()))).toList());
    var script= contents.resolve("MacOS").resolve(f.name());
    Util.write(script, Util.launcher(program, FileAssociations.openedByDesk));
    Util.ofV(() -> Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------")));
    registered(bundle);
  }
  private static void declared(FamilyId f, Path bundle, List<String> lines){
    var resources= bundle.resolve("Contents/Resources");
    var items= lines.stream().map(itemLine::matcher).filter(Matcher::matches).toList();
    var documents= Util.join(items.stream().map(m -> document(m.group(3), m.group(2), exports(f, m) ? "Owner" : "Alternate")), "", "");
    var exported= Util.join(items.stream().filter(m -> exports(f, m)).map(m -> exported(m.group(2), m.group(1), m.group(3))), "", "");
    var icons= items.stream().map(m -> m.group(3)).toList();
    Util.entries(resources).stream().filter(p -> p.getFileName().toString().endsWith(".icns") && !icons.contains(p.getFileName().toString())).forEach(p -> Util.ofV(() -> Files.delete(p)));
    Util.write(resources.resolve("objectives.txt"), Util.join(lines, "\n", "\n"));
    Util.write(bundle.resolve("Contents/Info.plist"), plist(f, identifier(bundle), documents, exported));
  }
  private static boolean exports(FamilyId f, Matcher m){ return m.group(2).equals(identifiers(f)+m.group(1)); }
  private static void removed(FamilyId f, Path bundle){
    if (!Files.exists(bundle)){ return; }
    Util.rmTree(bundle);
    Util.write(bundle.resolve("Contents/Info.plist"), plist(f, identifier(bundle), "", ""));
    registered(bundle);
    Util.rmTree(bundle);
  }
  private static void registered(Path bundle){ if (register.applyAsInt(bundle) != 0){ throw new Error("Broken Environment"); } }
  private static Path previous(FamilyId f){ return own().resolve(f.name()+"_previous.plist"); }
  private static Path preferences(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences").resolve(launchServices+".plist"); }
  private static boolean handlersShaped(MemorySegment all){
    return all.equals(MemorySegment.NULL) || typed(all, "CFArrayGetTypeID") && LongStream.range(0, count(all)).mapToObj(i -> ptr("CFArrayGetValueAtIndex", all, i)).allMatch(MacAssociations::handlerShaped);
  }
  private static boolean handlerShaped(MemorySegment handler){
    if (!typed(handler, "CFDictionaryGetTypeID")){ return false; }
    return Stream.of("LSHandlerContentType", "LSHandlerRoleAll").map(k -> ptr("CFDictionaryGetValue", handler, cfString(k))).allMatch(v -> v.equals(MemorySegment.NULL) || typed(v, "CFStringGetTypeID"));
  }
  private static boolean typed(MemorySegment cf, String typeId){ return (long)call("CFGetTypeID", ValueLayout.JAVA_LONG, cf) == (long)call(typeId, ValueLayout.JAVA_LONG); }
  private static MemorySegment parsed(Path file){
    var bytes= Util.content(file);
    return ptr("CFPropertyListCreateWithData", MemorySegment.NULL, ptr("CFDataCreate", MemorySegment.NULL, Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length), 1L, MemorySegment.NULL, MemorySegment.NULL);
  }
  private static MemorySegment read(Path file){
    var map= Files.exists(file) ? parsed(file) : MemorySegment.NULL;
    if (!map.equals(MemorySegment.NULL) && typed(map, "CFDictionaryGetTypeID") && handlersShaped(ptr("CFDictionaryGetValue", map, cfString("LSHandlers")))){ return map; }
    return ptr("CFDictionaryCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeDictionaryKeyCallBacks"), symbol("kCFTypeDictionaryValueCallBacks"));
  }
  @SuppressWarnings("restricted")
  private static void write(Path file, MemorySegment map){
    var written= ptr("CFPropertyListCreateData", MemorySegment.NULL, map, 200L, 0L, MemorySegment.NULL);
    long size= call("CFDataGetLength", ValueLayout.JAVA_LONG, written);
    Util.write(file, ptr("CFDataGetBytePtr", written).reinterpret(size).toArray(ValueLayout.JAVA_BYTE));
  }
  private static MemorySegment handlers(MemorySegment map){
    var old= ptr("CFDictionaryGetValue", map, cfString("LSHandlers"));
    if (!old.equals(MemorySegment.NULL)){ return old; }
    var res= ptr("CFArrayCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeArrayCallBacks"));
    call("CFDictionarySetValue", null, map, cfString("LSHandlers"), res);
    return res;
  }
  private static boolean absent(MemorySegment map){ return !ptr("CFDictionaryGetValue", map, cfString("Absent")).equals(MemorySegment.NULL); }
  private static void markAbsent(MemorySegment map){ call("CFDictionarySetValue", null, map, cfString("Absent"), cfString("yes")); }
  private static MemorySegment storedHandlers(){ return ptr("CFPreferencesCopyAppValue", cfString("LSHandlers"), cfString(launchServices)); }
  private static MemorySegment handlersCopy(){
    var all= storedHandlers();
    if (all.equals(MemorySegment.NULL)){ return ptr("CFArrayCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeArrayCallBacks")); }
    return ptr("CFArrayCreateMutableCopy", MemorySegment.NULL, 0L, all);
  }
  private static void store(MemorySegment handlers){
    call("CFPreferencesSetAppValue", null, cfString("LSHandlers"), handlers, cfString(launchServices));
    boolean stored= call("CFPreferencesAppSynchronize", ValueLayout.JAVA_BOOLEAN, cfString(launchServices));
    assert stored;
  }
  private static boolean typeIn(MemorySegment array, long i, Set<String> types){ return type(array, i).map(Util::lower).filter(types::contains).isPresent(); }
  private static void choose(FamilyId f, Map<String,String> chosen){
    var absentBefore= storedHandlers().equals(MemorySegment.NULL);
    var all= handlersCopy();
    var types= chosen.keySet().stream().map(Util::lower).collect(Collectors.toUnmodifiableSet());
    var present= LongStream.range(0, count(all)).filter(i -> typeIn(all, i, types)).boxed().toList();
    var saved= read(previous(f));
    var savedAll= handlers(saved);
    if (absentBefore && !Files.exists(previous(f))){ markAbsent(saved); }
    for (var i : present.reversed()){
      var type= Util.lower(type(all, i).orElseThrow());
      var earlier= LongStream.range(0, count(savedAll)).anyMatch(j -> typeIn(savedAll, j, Set.of(type)));
      if (!earlier && roles(all, i).noneMatch(r -> roleOf(f, r))){ call("CFArrayAppendValue", null, savedAll, ptr("CFArrayGetValueAtIndex", all, i)); }
      call("CFArrayRemoveValueAtIndex", null, all, i);
    }
    chosen.forEach((t, id) -> call("CFArrayAppendValue", null, all, handler(t, id)));
    write(previous(f), saved);
    store(all);
    Util.req(reload);
  }
  private static MemorySegment handler(String type, String identifier){
    var res= ptr("CFDictionaryCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeDictionaryKeyCallBacks"), symbol("kCFTypeDictionaryValueCallBacks"));
    call("CFDictionarySetValue", null, res, cfString("LSHandlerContentType"), cfString(type));
    call("CFDictionarySetValue", null, res, cfString("LSHandlerRoleAll"), cfString(identifier));
    return res;
  }
  private static void restored(FamilyId f, Set<String> types, Set<String> roles, Set<String> emptied, Predicate<Extension> gone, boolean everything){
    var all= handlersCopy();
    var named= LongStream.range(0, count(all)).boxed().filter(i -> ofRelease(f, gone, everything, all, i) || leaves(all, i, types, roles, emptied)).toList();
    var removed= named.stream().flatMap(i -> type(all, i).stream()).map(Util::lower).collect(Collectors.toUnmodifiableSet());
    named.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, all, i));
    var saved= read(previous(f));
    var savedAll= handlers(saved);
    var held= LongStream.range(0, count(all)).boxed().flatMap(i -> type(all, i).stream()).map(Util::lower).collect(Collectors.toUnmodifiableSet());
    var spent= LongStream.range(0, count(savedAll)).boxed().filter(i -> everything || typeIn(savedAll, i, removed) || typeIn(savedAll, i, types)).toList();
    var back= spent.stream().filter(i -> typeIn(savedAll, i, removed) || type(savedAll, i).map(Util::lower).filter(held::contains).isEmpty()).toList();
    back.forEach(i -> call("CFArrayAppendValue", null, all, ptr("CFArrayGetValueAtIndex", savedAll, i)));
    spent.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, savedAll, i));
    var finished= everything || count(savedAll) == 0 && LongStream.range(0, count(all)).noneMatch(i -> roles(all, i).anyMatch(r -> roleOf(f, r)));
    if (finished){ Util.ofV(() -> Files.deleteIfExists(previous(f))); }
    else{ write(previous(f), saved); }
    if (named.isEmpty() && back.isEmpty()){ return; }
    store(finished && absent(saved) && count(all) == 0 ? MemorySegment.NULL : all);
  }
  private static boolean leaves(MemorySegment all, long i, Set<String> types, Set<String> roles, Set<String> emptied){
    var named= roles(all, i).filter(roles::contains).toList();
    return !named.isEmpty() && (named.stream().anyMatch(emptied::contains) || typeIn(all, i, types));
  }
  private static boolean releasedType(FamilyId f, Predicate<Extension> gone, String type){
    var own= type.startsWith(identifiers(f)) && Extension.read(type.substring(identifiers(f).length())).filter(gone).isPresent();
    return own || tags.apply(type).stream().flatMap(x -> Extension.read(x).stream()).anyMatch(gone);
  }
  private static boolean roleOf(FamilyId f, String role){ return role.matches(f.name()+"[.][0-9a-f]{16}"); }
  private static long count(MemorySegment array){ return call("CFArrayGetCount", ValueLayout.JAVA_LONG, array); }
  private static Optional<String> type(MemorySegment array, long i){ return field(array, i, "LSHandlerContentType"); }
  private static Stream<String> roles(MemorySegment array, long i){ return Stream.of("LSHandlerRoleAll", "LSHandlerRoleViewer", "LSHandlerRoleEditor", "LSHandlerRoleShell").flatMap(k -> field(array, i, k).stream()); }
  private static Optional<String> field(MemorySegment array, long i, String key){
    var value= ptr("CFDictionaryGetValue", ptr("CFArrayGetValueAtIndex", array, i), cfString(key));
    return value.equals(MemorySegment.NULL) || !typed(value, "CFStringGetTypeID") ? Optional.empty() : Optional.of(text(value));
  }
  private static String text(MemorySegment cf){
    long size= (long)call("CFStringGetMaximumSizeForEncoding", ValueLayout.JAVA_LONG, (long)call("CFStringGetLength", ValueLayout.JAVA_LONG, cf), cfUtf8) + 1;
    var buffer= Arena.ofAuto().allocate(size);
    boolean converted= call("CFStringGetCString", ValueLayout.JAVA_BOOLEAN, cf, buffer, size, cfUtf8);
    assert converted;
    return buffer.getString(0);
  }
  private static String string(String value){ return "<string>"+value+"</string>"; }
  private static String document(String icon, String type, String rank){
    return "<dict><key>CFBundleTypeRole</key>"+string("Viewer")+"<key>CFBundleTypeIconFile</key>"+string(icon)
      +"<key>LSHandlerRank</key>"+string(rank)+"<key>LSItemContentTypes</key><array>"+string(type)+"</array></dict>\n";
  }
  private static String exported(String type, String ext, String icon){
    return "<dict><key>UTTypeIdentifier</key>"+string(type)+"<key>UTTypeIconFile</key>"+string(icon)
      +"<key>UTTypeConformsTo</key><array>"+string("public.data")+"</array>"
      +"<key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array>"+string(ext)+"</array></dict></dict>\n";
  }
  private static String plist(FamilyId f, String identifier, String documents, String exported){
    return """
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>%s</string>
<key>CFBundleIdentifier</key><string>%s</string>
<key>CFBundleName</key><string>%s</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleDocumentTypes</key><array>
%s</array>
<key>UTExportedTypeDeclarations</key><array>
%s</array>
</dict></plist>
""".formatted(f.name(), identifier, f.name(), documents, exported);
  }
  private static final class Native{ static final SymbolLookup lib= Util.library("/System/Library/Frameworks/AppKit.framework/AppKit"); }
  private static MemoryLayout layout(Object arg){
    return switch (arg){
      case MemorySegment _ -> ValueLayout.ADDRESS;
      case Long _ -> ValueLayout.JAVA_LONG;
      case Integer _ -> ValueLayout.JAVA_INT;
      case Boolean _ -> ValueLayout.JAVA_BOOLEAN;
      default -> throw new AssertionError();
    };
  }
  @SuppressWarnings("unchecked")
  private static <T> T call(String name, MemoryLayout res, Object... args){ return (T)Util.call(Native.lib, name, res, Stream.of(args).map(MacAssociations::layout).toArray(MemoryLayout[]::new), args); }
  private static MemorySegment ptr(String name, Object... args){ return call(name, ValueLayout.ADDRESS, args); }
  private static MemorySegment symbol(String name){ return Native.lib.find(name).orElseThrow(); }
  private static MemorySegment cfString(String s){ return ptr("CFStringCreateWithCString", MemorySegment.NULL, Arena.ofAuto().allocateFrom(s), cfUtf8); }
  private static MemorySegment cfUrl(Path p){
    var bytes= Util.bytes(p);
    return ptr("CFURLCreateFromFileSystemRepresentation", MemorySegment.NULL, Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length, true);
  }
  private static Path path(MemorySegment url){
    var buffer= Arena.ofAuto().allocate(4096);
    boolean located= call("CFURLGetFileSystemRepresentation", ValueLayout.JAVA_BOOLEAN, url, true, buffer, 4096L);
    assert located;
    return Path.of(buffer.getString(0));
  }
  private static List<SystemType> systemTypesNatively(String ext){ return systemType(ptr("UTTypeCreatePreferredIdentifierForTag", cfString("public.filename-extension"), cfString(ext), MemorySegment.NULL)).stream().toList(); }
  private static Optional<SystemType> systemType(MemorySegment type){
    var url= ptr("UTTypeCopyDeclaringBundleURL", type);
    var name= text(type);
    if (!url.equals(MemorySegment.NULL)){ return Optional.of(new SystemType(name, path(url))); }
    return Optional.of(new SystemType(name, nowhere)).filter(_ -> !name.startsWith("dyn."));
  }
  private static int registerNatively(Path bundle){ return call("LSRegisterURL", ValueLayout.JAVA_INT, cfUrl(bundle), true); }
  private static List<String> tagsNatively(String type){
    var all= ptr("UTTypeCopyAllTagsWithClass", cfString(type), cfString("public.filename-extension"));
    if (all.equals(MemorySegment.NULL)){ return List.of(); }
    return LongStream.range(0, count(all)).mapToObj(i -> text(ptr("CFArrayGetValueAtIndex", all, i))).toList();
  }
  private static Optional<Path> holderNatively(String ext){
    var type= ptr("UTTypeCreatePreferredIdentifierForTag", cfString("public.filename-extension"), cfString(ext), MemorySegment.NULL);
    var url= ptr("LSCopyDefaultApplicationURLForContentType", type, -1, MemorySegment.NULL);
    return url.equals(MemorySegment.NULL) ? Optional.empty() : Optional.of(path(url));
  }
}

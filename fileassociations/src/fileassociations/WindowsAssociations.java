package fileassociations;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Element;
import org.xml.sax.SAXException;

final class WindowsAssociations implements Desk{
  record Item(String ext, Optional<FilePath> program, String progId, String icon){}
  record Ref(String ext, String progId, String key, Optional<String> value){}
  private static final String classes= "HKEY_CURRENT_USER\\Software\\Classes\\";
  private static final String merged= "HKEY_CLASSES_ROOT\\";
  static String machineClasses= "HKEY_LOCAL_MACHINE\\Software\\Classes\\";
  private static final String fileExts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  private static final String toasts= "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  static final String packages= "Local Settings\\Software\\Microsoft\\Windows\\CurrentVersion\\AppModel\\PackageRepository\\Extensions\\windows.fileTypeAssociation\\";
  private static final String appPaths= "\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\";
  private static final String linked= "systemfileassociations\\";
  private static final String hidden= "NoOpenWith";
  private static final String perceived= "PerceivedType";
  private static final int regSz= 1;
  private static final int text= 0x10000006;
  private static final int keyRead= 0x20019;
  private static final int accessDenied= 5;
  private static final int nameMax= 16384;
  private static final String delegator= "delegator.exe";
  private static final Pattern delegated= Pattern.compile("\"[^\"]*\\\\delegator[.]exe\" \"Base16:((?:[0-9A-F]{4})*)\" \"%1\"");
  private static final Predicate<String> clickedFile= Pattern.compile("(?s)\"?%[1LVlv].*").asMatchPredicate();
  private static final Pattern quoted= Pattern.compile("(?s)\"([^\"]*)\".*");
  static Consumer<String> window= WindowsAssociations::window;
  static Consumer<String> settle= e -> call("AssocQueryStringW", 0, 20, wide(e), MemorySegment.NULL, MemorySegment.NULL, Arena.ofAuto().allocate(ValueLayout.JAVA_INT));
  static Runnable notifyShell= () -> called("SHChangeNotify", null, 0x08000000, 0, MemorySegment.NULL, MemorySegment.NULL);
  public Optional<Map<String,String>> opener(){ return Util.mine(i -> Util.named(i, Set.of("explorer.exe"))).findFirst().map(_ -> Map.of()); }
  public <T> T call(Map<String,String> environment, Supplier<T> body){
    var com= call("CoInitializeEx", MemorySegment.NULL, 0);
    try{ return body.get(); }
    finally{ if (com >= 0){ called("CoUninitialize", null); } }
  }
  public List<Shown> inEffect(FamilyId f){ return items(r -> of(f, r.progId())).stream().filter(i -> i.program().isPresent() && inEffect(i)).map(i -> new Shown(i.ext(), i.program().orElseThrow(), ByteBuffer.wrap(icon(i)))).toList(); }
  public List<IconAssociation> associations(){
    var held= items(_ -> true).stream().filter(i -> !confused(i.ext())).collect(Collectors.partitioningBy(i -> i.progId().startsWith(linked) || choice("."+i.ext()).map(WindowsAssociations::osLower).equals(Optional.of(i.progId())) && !verbs(current(i.progId())).isEmpty()));
    var res= Stream.concat(held.get(true).stream(), held.get(false).stream()).map(WindowsAssociations::association);
    return List.copyOf(res.collect(Collectors.toMap(a -> List.of(a.familyId(), a.extension(), a.program(), a.owner()), a -> a, (a, _) -> a, LinkedHashMap::new)).values());
  }
  private static IconAssociation association(Item i){
    var declares= Optional.of(i.progId()).filter(p -> p.startsWith(linked)).flatMap(_ -> choice("."+i.ext())).orElse(i.progId());
    return new IconAssociation(family(i.progId()), i.ext(), i.program(), new AbstractIcon(declares.equals(i.progId()) ? i.icon() : value(current(declares)+"\\DefaultIcon", "").orElse("")), family(declares));
  }
  private static FamilyId family(String progId){ return new FamilyId(osLower(familyOf(progId))); }
  private static boolean inEffect(Item i){
    if (picked("."+i.ext()).isEmpty()){ settle.accept("."+i.ext()); }
    var chosen= choice("."+i.ext()).flatMap(p -> item(i.ext(), osLower(p)));
    var icon= icon(i);
    return chosen.filter(c -> c.program().equals(i.program()) && Arrays.equals(icon(c), icon) && runs(c) && !asks(c)).isPresent() && icon.length > 0 && !confused(i.ext());
  }
  private static boolean asks(Item i){
    var others= listed("."+i.ext()).filter(n -> !osLower(n).equals(i.progId()) && exists(n));
    return picked("."+i.ext()).isEmpty() && Stream.concat(rivals("."+i.ext(), i.progId()).stream(), others).anyMatch(p -> value(merged+p, hidden).isEmpty());
  }
  private static boolean confused(String ext){ return Stream.concat(choice("."+ext).stream(), Stream.of(linked+"."+ext)).anyMatch(k -> value(merged+k, "IsShortcut").isPresent()); }
  private static boolean runs(Item i){
    var program= i.program().orElseThrow();
    return (!delegates(program) || delegatorKept(family(i.progId()))) && value(command(merged+i.progId()), "").equals(Optional.of(openCommand(family(i.progId()), program)));
  }
  static Optional<String> choice(String ext){ return picked(ext).or(() -> value(merged+ext, "")); }
  private static Optional<String> picked(String ext){ return chosen(ext).flatMap(k -> progIdIn(k).stream()).findFirst(); }
  private static Stream<String> chosen(String ext){ return userChoices(ext).filter(k -> value(k, "Hash").isPresent()); }
  private static Optional<String> progIdIn(String userChoice){ return value(userChoice.endsWith("Latest") ? userChoice+"\\ProgId" : userChoice, "ProgId"); }
  private static List<Item> items(Predicate<Ref> which){
    var read= new HashMap<String,Optional<Item>>();
    var named= refs().filter(r -> !r.ext().isEmpty() && which.test(r)).map(r -> Map.entry(r.ext(), osLower(r.progId()))).distinct();
    return named.flatMap(e -> read.computeIfAbsent(e.getValue(), p -> item(e.getKey(), p)).map(i -> new Item(e.getKey(), i.program(), i.progId(), i.icon())).stream()).toList();
  }
  private static Optional<Item> item(String ext, String progId){
    var key= current(progId);
    var program= runs(key);
    var icon= value(key+"\\DefaultIcon", "").orElse("");
    var command= command(key);
    var unnamed= value(command, "DelegateExecute").isPresent() || value(command, "").filter(clickedFile).isPresent();
    return program.isPresent() || !icon.isEmpty() && !unnamed ? Optional.of(new Item(ext, program, progId, icon)) : Optional.empty();
  }
  private static String current(String progId){ return merged+value(merged+progId+"\\CurVer", "").filter(WindowsAssociations::exists).orElse(progId); }
  private static Stream<Ref> refs(){
    var listed= Stream.of(classes, machineClasses, fileExts).flatMap(r -> extensions(r).flatMap(e -> valueNames(r+e+"\\OpenWithProgids").stream().map(n -> ref(e, n, r+e+"\\OpenWithProgids", Optional.of(n)))));
    var defaults= Stream.of(classes, machineClasses).flatMap(r -> extensions(r).flatMap(e -> value(r+e, "").stream().map(p -> ref(e, p, r+e, Optional.of("")))));
    var chosen= extensions(fileExts).flatMap(e -> userChoices(e).flatMap(k -> progIdIn(k).stream().map(p -> ref(e, p, k, Optional.empty()))));
    return Stream.of(general(), listed, defaults, chosen).flatMap(r -> r).filter(r -> !r.progId().isEmpty());
  }
  private static Stream<Ref> general(){
    var keys= Stream.of(classes, machineClasses).flatMap(r -> children(r+linked).stream()).map(k -> osLower(linked+k)).distinct();
    var rules= keys.filter(k -> value(merged+k+"\\shell", "").filter(v -> !v.isEmpty()).isPresent() || status(merged+k+"\\shell\\open", keyRead) == 0).collect(Collectors.toSet());
    var own= rules.stream().filter(k -> k.startsWith(linked+".")).flatMap(k -> Stream.of(classes, machineClasses).map(r -> ref(k.substring(linked.length()), k, r+k, Optional.empty())));
    var typed= Stream.of(classes, machineClasses).flatMap(r -> extensions(r).flatMap(e -> value(r+e, perceived).stream().map(t -> ref(e, osLower(linked+t), r+e, Optional.of(perceived)))));
    var used= typed.filter(r -> rules.contains(r.progId()) && !rules.contains(linked+"."+r.ext()) && value(merged+"."+r.ext(), perceived).equals(value(r.key(), perceived)));
    return Stream.concat(own, used).filter(r -> verbless("."+r.ext()));
  }
  private static boolean verbless(String ext){
    var progId= choice(ext).orElse("");
    return exists(progId) && verbs(current(progId)).isEmpty() && Stream.concat(listed(ext), machineListed(ext)).allMatch(n -> osLower(n).equals(osLower(progId)));
  }
  private static Stream<String> listed(String ext){ return Stream.of(classes, fileExts).flatMap(r -> valueNames(r+ext+"\\OpenWithProgids").stream()); }
  private static Stream<Ref> toasted(){ return valueNames(toasts).stream().filter(n -> n.contains("_.")).map(n -> ref(n.substring(n.lastIndexOf("_.") + 1), n.substring(0, n.lastIndexOf("_.")), toasts, Optional.of(n))); }
  private static Stream<Ref> keys(FamilyId f, List<Ref> refs){
    return Stream.of(classes, machineClasses).flatMap(r -> Stream.concat(children(r).stream().filter(k -> of(f, k) && value(merged+k, "URL Protocol").isEmpty()), refs.stream().map(Ref::progId).filter(p -> status(r+p, keyRead) == 0)).map(k -> ref(k.substring(familyOf(k).length()), k, r+k, Optional.empty())));
  }
  private static String ownExt(Ref r){ return osLower(r.progId().substring(familyOf(r.progId()).length()).replaceFirst("^[.]", "")); }
  private static Ref ref(String ext, String progId, String key, Optional<String> value){ return new Ref(osLower(ext.replaceFirst("^[.]", "")), progId, key, value); }
  private static Stream<String> extensions(String root){ return children(root).stream().filter(k -> k.startsWith(".")); }
  private static List<String> children(String root){ return subkeys(root.substring(0, root.length() - 1)); }
  private static byte[] icon(Item i){ return Optional.of(i.icon()).filter(v -> v.endsWith(",0")).flatMap(v -> Util.path(v.substring(0, v.length() - 2))).map(Util::content).orElse(new byte[0]); }
  private static String familyOf(String progId){ return progId.replaceFirst("(?s)^([.]*[^.]*).*", "$1"); }
  private static boolean of(FamilyId f, String progId){ return osLower(familyOf(progId)).equals(osLower(f.name())); }
  public List<byte[]> madeIcon(IntFunction<byte[]> drawn){ return List.of(Images.ico(drawn)); }
  private static List<String> verbs(String key){ return subkeys(key+"\\shell").stream().filter(v -> value(key+"\\shell\\"+v, "NeverDefault").isEmpty()).toList(); }
  private static String command(String key){
    var verbs= verbs(key);
    var named= value(key+"\\shell", "").filter(v -> !v.isEmpty()).map(v -> v.split("[ ,]", -1)[0]);
    var verb= named.or(() -> verbs.stream().filter(v -> osLower(v).equals("open")).findFirst()).or(() -> verbs.stream().findFirst()).orElse("open");
    return key+"\\shell\\"+verb+"\\command";
  }
  static Optional<FilePath> runs(String key){
    return expandedValue(command(key)).flatMap(c -> delegated(c).or(() -> started(c))).or(() -> packaged(key));
  }
  private static Optional<String> expandedValue(String key){ return value(key, "").flatMap(t -> reg("RegGetValueW", key, wide(""), 0x10000004, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL) == 0 ? expanded(t) : Optional.of(t)); }
  private static Optional<FilePath> packaged(String key){
    var command= command(key);
    var folder= value(command.substring(0, command.lastIndexOf('\\')), "PackageId").flatMap(WindowsAssociations::packageFolder);
    var app= value(key+"\\Application", "AppUserModelID").map(a -> a.substring(a.indexOf('!') + 1));
    return folder.flatMap(d -> app.flatMap(a -> executable(d.resolve("AppxManifest.xml"), a)).map(e -> FileAssociations.path(d.resolve(e))));
  }
  private static Optional<Path> packageFolder(String packageId){
    var size= Arena.ofAuto().allocateFrom(ValueLayout.JAVA_INT, 32768);
    var res= Arena.ofAuto().allocate(2*32768);
    return call("GetPackagePathByFullName", wide(packageId), size, res) == 0 ? Util.path(string(res)) : Optional.empty();
  }
  private static Optional<String> executable(Path manifest, String app){
    if (Util.content(manifest).length == 0){ return Optional.empty(); }
    var apps= Util.of(() -> {
      try{ return DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().parse(manifest.toFile()).getElementsByTagNameNS("*", "Application"); }
      catch (ParserConfigurationException | SAXException e){ throw new Error("Broken Environment", e); }
    });
    return IntStream.range(0, apps.getLength()).mapToObj(i -> (Element)apps.item(i)).filter(a -> a.getAttribute("Id").equals(app)).map(a -> a.getAttribute("Executable")).filter(e -> !e.isEmpty()).findFirst();
  }
  private static Optional<FilePath> delegated(String command){ return matched(delegated, command).flatMap(m -> Util.filePath(HexFormat.of().parseHex(m.group(1)))); }
  private static Optional<FilePath> started(String command){
    var words= List.of(command.split(" ", -1));
    var names= matched(quoted, command).map(m -> List.of(m.group(1))).orElseGet(() -> IntStream.rangeClosed(1, words.size()).mapToObj(i -> String.join(" ", words.subList(0, i))).toList());
    var gone= names.stream().filter(n -> n.matches("(?is).*[.](exe|com|bat|cmd)")).flatMap(n -> missing(n).stream()).findFirst();
    return names.stream().flatMap(n -> found(n).stream()).findFirst().or(() -> gone).or(() -> missing(names.getFirst())).map(FileAssociations::path);
  }
  private static boolean withFolder(String name){ return name.contains("\\") || name.contains(":"); }
  private static Optional<Path> missing(String name){
    if (withFolder(name)){ return Util.path(name); }
    return Optional.of(name).filter(n -> !n.isEmpty() && !clickedFile.test(n)).flatMap(n -> expanded("%SystemRoot%\\System32\\"+n+(n.contains(".") ? "" : ".exe"))).flatMap(Util::path);
  }
  private static Optional<Path> found(String name){
    var dirs= withFolder(name) ? Stream.of("") : expanded("%SystemRoot%\\System32;%SystemRoot%;%PATH%").stream().flatMap(t -> Stream.of(t.split(";"))).map(d -> d+"\\");
    var registered= Stream.of("HKEY_CURRENT_USER", "HKEY_LOCAL_MACHINE").filter(_ -> !withFolder(name)).flatMap(r -> expandedValue(r+appPaths+name+(name.contains(".") ? "" : ".exe")).stream()).map(t -> t.replace("\"", ""));
    return Stream.concat(registered, dirs.flatMap(d -> Stream.of(d+name, d+name+".exe"))).flatMap(n -> Util.path(n).stream()).filter(Files::isRegularFile).findFirst();
  }
  private static Optional<String> expanded(String text){
    var token= Arena.ofAuto().allocate(ValueLayout.ADDRESS);
    var opened= call("OpenProcessToken", MemorySegment.ofAddress(-1), 0xe, token);
    assert opened != 0;
    var res= Arena.ofAuto().allocate(2*32768);
    var ok= call("ExpandEnvironmentStringsForUserW", token.get(ValueLayout.ADDRESS, 0), wide(text), res, 32768);
    call("CloseHandle", token.get(ValueLayout.ADDRESS, 0));
    return ok == 0 ? Optional.empty() : Optional.of(string(res));
  }
  private static Optional<Matcher> matched(Pattern p, String text){ return Optional.of(p.matcher(text)).filter(Matcher::matches); }
  public Change toSet(FamilyId f, Map<Objective,List<byte[]>> icons){
    var taken= taken(f, icons);
    var blocked= Stream.concat(icons.keySet().stream().filter(o -> !ableToChange(f, o)).map(o -> o.extension().name()), taken.stream().filter(r -> !ableToRelease(r)).map(Ref::ext)).distinct().toList();
    var deep= icons.values().stream().map(i -> icoFile(f, i.getFirst())).filter(p -> p.toString().length() > 259).toList();
    return new Change(Util.push(ownNotWritable(f), deep), blocked, () -> commit(f, icons, taken));
  }
  private static List<Ref> taken(FamilyId f, Map<Objective,List<byte[]>> icons){
    var set= icons.keySet().stream().map(o -> o.extension().name()).toList();
    return withHidden(Stream.concat(refs(), toasted()).filter(r -> of(f, r.progId()) && set.contains(ownExt(r)) && !r.ext().equals(ownExt(r))).toList());
  }
  private static boolean ableToChange(FamilyId f, Objective o){
    var ext= "."+o.extension().name();
    var progId= f.name()+ext;
    var own= Stream.of(classes.substring(0, classes.length() - 1), classes+ext, classes+ext+"\\OpenWithProgids", fileExts+ext+"\\OpenWithProgids");
    var keys= Stream.of(own, rivals(ext, progId).stream().map(classes::concat), shortcuts(ext).stream()).flatMap(k -> k).allMatch(WindowsAssociations::writable);
    var trees= Stream.concat(Stream.of(classes+progId, machineClasses+progId), userChoices(ext)).flatMap(k -> tree(k).stream()).allMatch(WindowsAssociations::deletable);
    var fits= o.program().bytes().length <= 512 && progId.length() <= 255;
    return fits && keys && trees && of(f, progId) && movable(fileExts+ext);
  }
  private static List<String> shortcuts(String ext){ return Stream.of(classes, machineClasses).map(r -> r+linked+ext).filter(k -> value(k, "IsShortcut").isPresent()).toList(); }
  private static Stream<String> machineListed(String ext){ return Stream.concat(valueNames(machineClasses+ext+"\\OpenWithProgids").stream(), subkeys(machineClasses+packages+ext).stream()); }
  private static List<String> rivals(String ext, String progId){ return machineListed(ext).filter(n -> !osLower(n).equals(osLower(progId)) && exists(n)).toList(); }
  private static List<Ref> withHidden(List<Ref> leaving){
    var keys= leaving.stream().map(Ref::key).toList();
    var staying= extensions(classes).filter(e -> !keys.contains(classes+e) && picked(e).isEmpty());
    var needed= staying.flatMap(e -> value(classes+e, "").filter(WindowsAssociations::isMade).stream().flatMap(p -> rivals(e, p).stream())).map(WindowsAssociations::osLower).collect(Collectors.toSet());
    var named= leaving.stream().map(Ref::ext).distinct().flatMap(e -> rivals("."+e, "").stream().map(p -> ref(e, p, classes+p, Optional.of(hidden))));
    return Stream.concat(leaving.stream(), named.filter(r -> !needed.contains(osLower(r.progId())) && value(r.key(), hidden).isPresent())).toList();
  }
  private static boolean isMade(String progId){ return value(classes+progId+"\\DefaultIcon", "").filter(i -> i.startsWith(own(family(progId)).resolveSibling("IconsFor_").toString())).isPresent(); }
  private static boolean exists(String progId){ return !progId.isEmpty() && Stream.of(classes, machineClasses).anyMatch(c -> status(c+progId, keyRead) == 0); }
  private static List<Path> ownNotWritable(FamilyId f){ return Stream.of(Stream.of(own(f)), icons(f).stream(), copy(f).stream()).flatMap(s -> s).filter(p -> !Util.changeable(p)).toList(); }
  private static Optional<Path> copy(FamilyId f){ return Optional.of(own(f).resolve(delegator)).filter(Files::exists); }
  private static byte[] delegatorContent(){ return Util.of(() -> { try (var in= WindowsAssociations.class.getResourceAsStream(delegator)){ return in.readAllBytes(); } }); }
  private static boolean delegatorKept(FamilyId f){ return Arrays.equals(Util.content(own(f).resolve(delegator)), delegatorContent()); }
  private static List<Path> icons(FamilyId f){ return Util.entries(own(f)).stream().filter(p -> p.getFileName().toString().matches("[0-9a-f]{16}[.]ico")).toList(); }
  private static List<Path> unused(FamilyId f, List<Ref> refs){
    var progIds= Stream.concat(children(classes).stream(), refs.stream().map(Ref::progId)).distinct().toList();
    var icons= progIds.stream().flatMap(p -> value(classes+p+"\\DefaultIcon", "").stream()).toList();
    var commands= progIds.stream().flatMap(p -> value(classes+p+"\\shell\\open\\command", "").stream()).toList();
    return Stream.concat(icons(f).stream().filter(p -> !icons.contains(p+",0")), copy(f).stream().filter(p -> commands.stream().noneMatch(c -> c.startsWith("\""+p+"\" ")))).toList();
  }
  public boolean needsPerson(FamilyId f, Objective o){ return !isPicked(f, "."+o.extension()) && guarded("."+o.extension()); }
  private static boolean isPicked(FamilyId f, String ext){ return picked(ext).map(WindowsAssociations::osLower).equals(Optional.of(osLower(f.name()+ext))); }
  private static boolean guarded(String ext){
    succeeded(moved(fileExts+ext));
    settle.accept(ext);
    var res= picked(ext).isPresent();
    back(fileExts+ext);
    return res;
  }
  private static String asideOf(String key){ return key.substring(0, key.lastIndexOf('\\') + 1)+"aside "+nameOf(key); }
  private static String nameOf(String key){ return key.substring(key.lastIndexOf('\\') + 1); }
  private static int moved(String key){
    deleteKey(asideOf(key));
    return reg("RegRenameKey", key, wide(nameOf(asideOf(key))));
  }
  private static void back(String key){
    deleteKey(key);
    succeeded(reg("RegRenameKey", asideOf(key), wide(nameOf(key))));
  }
  private static boolean movable(String key){
    var status= moved(key);
    if (status == 0){ back(key); }
    return status != accessDenied;
  }
  private static List<String> replaced(FamilyId f, Objective o){ return List.of(fileExts+"."+o.extension(), classes+f.name()+"."+o.extension()); }
  public List<String> unconfirmed(FamilyId f, Map<Objective,List<byte[]>> icons){
    var waiting= icons.keySet().stream().filter(o -> needsPerson(f, o)).toList();
    if (waiting.isEmpty()){ return List.of(); }
    var files= Util.entries(own(f));
    var refs= named(f);
    writeFiles(f, icons);
    var no= waiting.stream().filter(o -> !confirmed(f, o, icoFile(f, icons.get(o).getFirst()))).findFirst();
    if (no.isEmpty()){
      waiting.forEach(o -> replaced(f, o).forEach(k -> deleteKey(asideOf(k))));
      return List.of();
    }
    waiting.subList(0, waiting.indexOf(no.get()) + 1).forEach(o -> replaced(f, o).forEach(WindowsAssociations::back));
    remove(named(f).stream().filter(r -> !refs.contains(r)).toList());
    tidy(f, Util.entries(own(f)).stream().filter(p -> !files.contains(p)).toList());
    notifyShell.run();
    return List.of(no.get().extension().name());
  }
  private static List<Ref> named(FamilyId f){ return Stream.concat(refs(), toasted()).filter(r -> of(f, r.progId())).toList(); }
  private static boolean confirmed(FamilyId f, Objective o, Path icon){
    var e= "."+o.extension();
    replaced(f, o).forEach(k -> succeeded(moved(k)));
    Stream.of("\\OpenWithList", "\\OpenWithProgids").forEach(k -> valueNames(asideOf(fileExts+e)+k).forEach(n -> set(fileExts+e+k, n, value(asideOf(fileExts+e)+k, n).orElse(""))));
    declare(f, o, icon, "\""+expanded("%SystemRoot%\\System32\\rundll32.exe").orElseThrow()+"\"");
    set(classes+e+"\\OpenWithProgids", f.name()+e, "");
    notifyShell.run();
    settle.accept(e);
    var used= choice(e).map(classes::concat).filter(k -> value(k, hidden).isPresent());
    used.ifPresent(k -> deleteValue(k, hidden));
    window.accept(e);
    used.ifPresent(k -> set(k, hidden, ""));
    return isPicked(f, e);
  }
  private static void window(String ext){
    var before= windows();
    var file= Util.of(() -> Files.createTempFile("example", ext));
    file.toFile().deleteOnExit();
    CompletableFuture.runAsync(() -> openAs(file), r -> Thread.ofPlatform().start(r)).join();
    while (before.containsAll(windows())){ LockSupport.parkNanos(20_000_000L); }
    windows().stream().filter(p -> !before.contains(p)).forEach(WindowsAssociations::closed);
  }
  private static void closed(ProcessHandle p){
    while (p.isAlive() && !shows(p)){ LockSupport.parkNanos(50_000_000L); }
    while (shows(p)){ LockSupport.parkNanos(50_000_000L); }
    p.onExit().completeOnTimeout(p, 2, TimeUnit.SECONDS).join();
    if (shows(p)){ closed(p); }
  }
  private static boolean shows(ProcessHandle p){
    var pid= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    for (var w= next(MemorySegment.NULL); w.address() != 0; w = next(w)){
      call("GetWindowThreadProcessId", w, pid);
      if (pid.get(ValueLayout.JAVA_INT, 0) == p.pid() && call("IsWindowVisible", w) != 0){ return true; }
    }
    return false;
  }
  private static MemorySegment next(MemorySegment w){ return (MemorySegment)called("FindWindowExW", ValueLayout.ADDRESS, MemorySegment.NULL, w, MemorySegment.NULL, MemorySegment.NULL); }
  private static List<ProcessHandle> windows(){ return Util.mine(i -> Util.named(i, Set.of("openwith.exe"))).toList(); }
  private static void openAs(Path file){
    call("CoInitializeEx", MemorySegment.NULL, 2);
    var info= Arena.ofAuto().allocate(112, 8);
    info.set(ValueLayout.JAVA_INT, 0, 112);
    info.set(ValueLayout.JAVA_INT, 4, 0x10C);
    info.set(ValueLayout.ADDRESS, 16, wide("openas"));
    info.set(ValueLayout.ADDRESS, 24, wide(file.toString()));
    info.set(ValueLayout.JAVA_INT, 48, 1);
    call("SendInput", 1, Arena.ofAuto().allocate(40, 8), 40);
    if (call("ShellExecuteExW", info) == 0){ throw new Error("Broken Environment"); }
    called("CoUninitialize", null);
  }
  private static void declare(FamilyId f, Objective o, Path icon, String command){
    var progId= classes+f.name()+"."+o.extension();
    set(progId+"\\DefaultIcon", "", icon+",0");
    set(progId+"\\Application", "ApplicationName", o.program().javaPath().toString().replaceFirst("(?s)^.*\\\\", ""));
    set(progId+"\\Application", "ApplicationIcon", icon+",0");
    set(progId+"\\shell", "", "open");
    set(progId+"\\shell\\open\\command", "", command);
  }
  private static void writeFiles(FamilyId f, Map<Objective,List<byte[]>> icons){
    if (!delegatorKept(f) && icons.keySet().stream().anyMatch(o -> delegates(o.program()))){ Util.write(own(f).resolve(delegator), delegatorContent()); }
    for (var i : icons.values()){
      var file= icoFile(f, i.getFirst());
      if (!Arrays.equals(Util.content(file), i.getFirst())){ Util.write(file, i.getFirst()); }
    }
  }
  private static void commit(FamilyId f, Map<Objective,List<byte[]>> icons, List<Ref> taken){
    writeFiles(f, icons);
    remove(taken);
    for (var o : icons.keySet()){
      var e= "."+o.extension().name();
      var progId= f.name()+e;
      userChoices(e).filter(k -> value(k, "Hash").isEmpty() || !progIdIn(k).map(WindowsAssociations::osLower).equals(Optional.of(osLower(progId)))).forEach(WindowsAssociations::deleteKey);
      Stream.of(classes, machineClasses).forEach(r -> deleteKey(r+progId));
      shortcuts(e).forEach(k -> deleteValue(k, "IsShortcut"));
      declare(f, o, icoFile(f, icons.get(o).getFirst()), openCommand(f, o.program()));
      set(classes+e, "", progId);
      if (picked(e).isEmpty()){
        rivals(e, progId).forEach(p -> set(classes+p, hidden, ""));
        Stream.of(classes+e+"\\OpenWithProgids", fileExts+e+"\\OpenWithProgids").forEach(k -> valueNames(k).stream().filter(n -> !osLower(n).equals(osLower(progId))).forEach(n -> deleteValue(k, n)));
      }
      set(classes+e+"\\OpenWithProgids", progId, "");
    }
    tidy(f, unused(f, refs().toList()));
    notifyShell.run();
  }
  public Change toRelease(FamilyId f, Predicate<String> gone, boolean everything){
    var all= refs().toList();
    var refs= all.stream().filter(r -> of(f, r.progId())).toList();
    var leaving= withHidden(Stream.of(refs.stream(), toasted().filter(r -> of(f, r.progId())), keys(f, refs)).flatMap(r -> r).filter(r -> gone.test(r.ext()) || gone.test(ownExt(r))).toList());
    var orphans= unused(f, all);
    var kept= !Files.isDirectory(own(f)) || !Util.entries(own(f)).isEmpty();
    if (leaving.isEmpty() && (!everything || orphans.isEmpty() && kept)){ return new Change(List.of(), List.of(), () -> {}); }
    return new Change(ownNotWritable(f), leaving.stream().filter(r -> !ableToRelease(r)).map(Ref::ext).distinct().toList(), () -> released(f, all, leaving, everything ? List.of() : orphans));
  }
  private static void released(FamilyId f, List<Ref> all, List<Ref> leaving, List<Path> staying){
    remove(leaving);
    tidy(f, unused(f, all).stream().filter(p -> !staying.contains(p)).toList());
    notifyShell.run();
  }
  private static void remove(List<Ref> leaving){
    leaving.forEach(r -> r.value().ifPresentOrElse(v -> deleteValue(r.key(), v), () -> deleteKey(r.key())));
    leaving.stream().map(Ref::key).filter(k -> !k.equals(toasts)).forEach(WindowsAssociations::emptied);
    leaving.stream().map(Ref::ext).distinct().forEach(e -> settle.accept("."+e));
  }
  private static boolean ableToRelease(Ref r){
    if (r.value().isEmpty()){ return tree(r.key()).stream().allMatch(WindowsAssociations::deletable); }
    return writable(r.key());
  }
  private static void emptied(String key){
    if (!subkeys(key).isEmpty() || !valueNames(key).isEmpty() || !deletable(key)){ return; }
    deleteKey(key);
    if (key.endsWith("\\OpenWithProgids")){ emptied(key.substring(0, key.lastIndexOf('\\'))); }
  }
  private static void tidy(FamilyId f, List<Path> unused){
    unused.forEach(p -> Util.ofV(() -> Files.delete(p)));
    if (Files.isDirectory(own(f)) && Util.entries(own(f)).isEmpty()){ Util.ofV(() -> Files.delete(own(f))); }
  }
  private static Stream<String> userChoices(String ext){ return Stream.of(fileExts+ext+"\\UserChoiceLatest", fileExts+ext+"\\UserChoice"); }
  private static List<String> tree(String key){ return Stream.concat(Stream.of(key), subkeys(key).stream().flatMap(s -> tree(key+"\\"+s).stream())).toList(); }
  private static boolean deletable(String key){ return status(key, 0x30019) != accessDenied; }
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
    var text= folder.get(ValueLayout.ADDRESS, 0).reinterpret(Long.MAX_VALUE);
    var res= Path.of(string(text), "IconsFor_"+Util.join(f.name().chars().mapToObj("%04X"::formatted), "", ""));
    called("CoTaskMemFree", null, text);
    return res;
  }
  private static Path icoFile(FamilyId f, byte[] ico){ return own(f).resolve(Util.hash(ico)+".ico"); }
  private static String openCommand(FamilyId f, FilePath program){
    if (!delegates(program)){ return "\""+program.javaPath()+"\" \"%1\""; }
    return "\""+own(f).resolve(delegator)+"\" \""+program.base16()+"\" \"%1\"";
  }
  private static boolean delegates(FilePath program){
    var text= Util.windowsString(program.bytes());
    return text.contains("%") || Set.of("cmd", "bat").contains(osLower(text.substring(text.lastIndexOf('.') + 1)));
  }
  static String osLower(String s){ return mapped(0x100, mapped(0x200, s)); }
  private static String mapped(int flags, String s){
    if (s.isEmpty()){ return s; }
    var res= Arena.ofAuto().allocate(2L*s.length());
    var length= call("LCMapStringEx", Arena.ofAuto().allocate(2), flags, wide(s), s.length(), res, s.length(), MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL);
    assert length == s.length();
    return Util.windowsString(res.toArray(ValueLayout.JAVA_BYTE));
  }
  static Optional<String> value(String key, String name){
    var size= Arena.ofAuto().allocate(ValueLayout.JAVA_INT);
    size.set(ValueLayout.JAVA_INT, 0, 1024);
    var data= Arena.ofAuto().allocate(1024);
    var status= reg("RegGetValueW", key, wide(name), text, MemorySegment.NULL, data, size);
    if (status == 234){ data = Arena.ofAuto().allocate(size.get(ValueLayout.JAVA_INT, 0)); status = reg("RegGetValueW", key, wide(name), text, MemorySegment.NULL, data, size); }
    return status == 0 ? Optional.of(string(data)) : Optional.empty();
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
    var end= 0L;
    while (wide.get(ValueLayout.JAVA_CHAR_UNALIGNED, end) != 0){ end += 2; }
    return Util.windowsString(wide.asSlice(0, end).toArray(ValueLayout.JAVA_BYTE));
  }
  private static int reg(String function, String key, Object... rest){
    var root= MemorySegment.ofAddress(key.startsWith(merged) ? 0x80000000 : key.startsWith("HKEY_LOCAL_MACHINE\\") ? 0x80000002 : 0x80000001);
    var sub= wide(key.substring(key.indexOf('\\') + 1));
    return call(function, Stream.concat(Stream.of(root, sub), Stream.of(rest)).toArray());
  }
  private static final class Native{ static final SymbolLookup lib= Stream.of("advapi32.dll", "shell32.dll", "ole32.dll", "kernel32.dll", "userenv.dll", "shlwapi.dll", "user32.dll").map(Util::library).reduce(SymbolLookup::or).orElseThrow(); }
  private static Object called(String function, MemoryLayout res, Object... args){
    var layouts= Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new);
    return Util.call(Native.lib, function, res, layouts, args);
  }
  private static int call(String function, Object... args){ return (int)called(function, ValueLayout.JAVA_INT, args); }
}

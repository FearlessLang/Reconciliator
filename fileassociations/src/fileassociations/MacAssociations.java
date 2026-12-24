package fileassociations;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

final class MacAssociations implements Desk{
  record SystemType(String type, Path bundle){}
  record Claim(String extension, String type, String iconName){}
  record Item(Kept kept, String type, String iconName){
    Claim claim(){ return new Claim(kept.extension(), type, iconName); }
  }
  static Function<String,Optional<SystemType>> systemTypes= e -> systemType(preferred(e, cfString("public.data")));
  static Function<String,Optional<SystemType>> folderTypes= e -> systemType(preferred(e, cfString("com.apple.package")));
  static Function<String,List<String>> tags= MacAssociations::tagsNatively;
  static ToIntFunction<Path> register= MacAssociations::registerNatively;
  static Function<String,List<Path>> holder= MacAssociations::holderNatively;
  static List<String> reload= List.of("/usr/bin/killall", "lsd");
  static Runnable refresh= MacAssociations::refreshNatively;
  static Supplier<List<IconAssociation>> foreign= MacAssociations::foreignNatively;
  static Function<FamilyId,List<Path>> apps= MacAssociations::appsNatively;
  static Predicate<Path> developer= MacAssociations::developerNatively;
  static Supplier<List<Path>> recorded= MacAssociations::recordedNatively;
  private static final String lsregister= "/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister";
  static String launchServices= "com.apple.LaunchServices/com.apple.launchservices.secure";
  private static final List<String> droplet= List.of("on open fs", "repeat with f in fs", "do shell script \"/usr/bin/open -n -a \" & quoted form of (POSIX path of (path to me) & \"Contents/Resources/start\") & \" --args \" & quoted form of POSIX path of f", "end repeat", "end open");
  public Optional<Map<String,String>> opener(){ return Util.mine(i -> Util.named(i, Set.of("finder"))).findFirst().map(_ -> Map.of()); }
  public List<Shown> inEffect(FamilyId f){
    if (!f.made()){ return foreign.get().stream().filter(a -> a.familyId().equals(f) && opened(a.extension(), apps.apply(f)::contains)).flatMap(a -> a.program().stream().flatMap(p -> apps.apply(f).stream().flatMap(b -> icons(b, a.extension())).map(i -> new Shown(new Kept(a.extension(), p), ByteBuffer.wrap(i))))).toList(); }
    return held(f).values().stream().filter(MacAssociations::holds).map(e -> new Shown(e.getValue().kept(), ByteBuffer.wrap(iconOf(e.getKey(), e.getValue())))).toList();
  }
  private static boolean opened(String extension, Predicate<Path> by){
    var holders= holder.apply(extension);
    return !holders.isEmpty() && holders.stream().allMatch(by);
  }
  private static Stream<byte[]> icons(Path bundle, String extension){
    var plist= parsed(bundle.resolve("Contents/Info.plist"));
    return elements(value(plist, "CFBundleDocumentTypes")).filter(d -> documentTags(plist, d).anyMatch(extension::equals)).flatMap(d -> strings(value(d, "CFBundleTypeIconFile"))).map(n -> Util.content(bundle.resolve("Contents/Resources").resolve(n)));
  }
  public List<IconAssociation> associations(){
    var held= families().stream().flatMap(f -> held(f).values().stream()).collect(Collectors.partitioningBy(MacAssociations::holds));
    var mine= Stream.concat(held.get(true).stream(), held.get(false).stream()).map(e -> e.getValue().kept().association(familyOf(e.getKey()), iconFile(e.getKey(), e.getValue()).toString(), owner(familyOf(e.getKey()), e.getValue())));
    return Stream.concat(mine, foreign.get().stream()).toList();
  }
  private static FamilyId owner(FamilyId f, Item i){ return exports(f, i.type(), i.kept().extension()) ? f : theirTypes(i.kept().extension()).findFirst().flatMap(d -> family(url(d.bundle()))).orElse(f); }
  private static Obstacles foreign(FamilyId f, Predicate<String> gone){
    var held= foreign.get().stream().filter(a -> a.familyId().equals(f) && gone.test(a.extension())).toList();
    return new Obstacles(held.stream().flatMap(a -> a.program().stream()).map(FilePath::javaPath).distinct().toList(), held.stream().map(IconAssociation::extension).toList());
  }
  private static boolean holds(Map.Entry<Path,Item> held){
    var i= held.getValue();
    var icon= iconOf(held.getKey(), i);
    return icon.length > 0 && opened(i.kept().extension(), h -> familyIn(h).isPresent() && items(h).stream().anyMatch(x -> serves(h, x, i, icon)));
  }
  private static boolean serves(Path bundle, Item x, Item i, byte[] icon){
    var same= x.kept().program().equals(i.kept().program()) && (x.kept().extension().equals(i.kept().extension()) || x.type().equalsIgnoreCase(i.type()));
    return same && Arrays.equals(iconOf(bundle, x), icon) && starts(bundle, x);
  }
  private static boolean starts(Path bundle, Item i){
    var start= bundle.resolve("Contents/Resources/start");
    var file= bundle.resolve("Contents/Info.plist");
    var text= new String(Util.content(file), StandardCharsets.UTF_8);
    var owned= exports(familyOf(bundle), i.type(), i.kept().extension());
    var plist= !parsed(file).equals(MemorySegment.NULL) && text.contains("<key>CFBundleExecutable</key><string>droplet</string>") && text.contains("<key>CFBundleIconFile</key>"+string(i.iconName())) && text.contains(document(i.iconName(), i.type(), owned ? "Owner" : "Alternate")) && (!owned || text.contains(exported(i.type(), i.kept().extension(), i.iconName())));
    return plist && Arrays.equals(Util.content(start), Util.launcher(i.kept().program(), "\"${1%/}\"")) && Files.isExecutable(start) && signed(bundle);
  }
  private static boolean signed(Path bundle){ return Util.of(() -> new ProcessBuilder("/usr/bin/codesign", "--verify", "--strict", bundle.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()).onExit().join().exitValue() == 0; }
  private static Path iconFile(Path bundle, Item i){ return bundle.resolve("Contents/Resources").resolve(i.iconName()); }
  private static byte[] iconOf(Path bundle, Item i){ return Util.content(iconFile(bundle, i)); }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.icns(fa, picture).map(List::of); }
  public List<Kept> stored(FamilyId f){ return held(f).values().stream().map(e -> e.getValue().kept()).toList(); }
  private static List<FamilyId> families(){ return bundles().stream().map(MacAssociations::familyOf).distinct().toList(); }
  private static Path support(){ return Path.of(System.getProperty("user.home"), "Library", "Application Support"); }
  static Path own(FamilyId f){ return support().resolve("BundlesFor_"+HexFormat.of().withUpperCase().formatHex(f.name().getBytes(StandardCharsets.UTF_8))+".noindex"); }
  private static List<Path> folders(){ return Util.entries(support()).stream().filter(MacAssociations::folder).toList(); }
  private static boolean folder(Path p){ return support().equals(p.getParent()) && p.getFileName().toString().matches("BundlesFor_(?:[0-9A-F]{2})+[.]noindex"); }
  private static boolean ours(Path bundle){ return bundle.startsWith(support()) && bundle.getNameCount() == support().getNameCount() + 3 && folder(bundle.getParent().getParent()); }
  private static List<Path> bundles(){ return folders().stream().flatMap(d -> Util.entries(d).stream()).flatMap(k -> Util.entries(k).stream()).filter(p -> familyIn(p).isPresent()).toList(); }
  private static Optional<FamilyId> familyIn(Path bundle){
    if (!ours(bundle) || !bundle.getParent().getFileName().toString().matches("[0-9a-f]{16}") || !bundle.getFileName().toString().endsWith(".app")){ return Optional.empty(); }
    var folder= bundle.getParent().getParent().getFileName().toString();
    return Optional.of(new FamilyId(new String(HexFormat.of().parseHex(folder.substring(11, folder.length() - 8)), StandardCharsets.UTF_8))).filter(FamilyId::made);
  }
  private static List<Path> bundles(FamilyId f){ return bundles().stream().filter(b -> familyOf(b).equals(f)).toList(); }
  private static FamilyId familyOf(Path bundle){ return familyIn(bundle).orElseThrow(); }
  static Path slot(FamilyId f, FilePath program, String iconName){ return own(f).resolve(Util.hash(Util.joined(List.of(program.bytes(), Util.utf8(iconName))))); }
  static Optional<Path> bundleIn(Path slot){ return Util.entries(slot).stream().filter(p -> familyIn(p).isPresent()).findFirst(); }
  private static Stream<Path> bundleOf(FamilyId f, Item i){ return bundleIn(slot(f, i.kept().program(), i.iconName())).stream(); }
  private static Path made(FamilyId f, Item i){
    var slot= slot(f, i.kept().program(), i.iconName());
    return bundleIn(slot).orElseGet(() -> named(slot, i.kept().program().bytes()));
  }
  private static Path named(Path slot, byte[] program){
    var name= Arrays.copyOfRange(program, Util.lastIndexOf(program, (byte)'/') + 1, program.length);
    var wanted= Util.path(Util.joined(List.of(Util.bytes(slot), Util.utf8("/"), name, Util.utf8(".app")))).filter(_ -> name.length > 0);
    try{ if (wanted.isPresent()){ return Files.createDirectories(wanted.get()); } }
    catch (IOException _){}
    return Util.of(() -> Files.createDirectories(slot.resolve(Util.hash(program)+".app")));
  }
  private static String identifier(Path bundle){ return familyOf(bundle).name()+"."+bundle.getParent().getFileName(); }
  static Optional<FilePath> program(Path bundle){
    var start= Util.content(bundle.resolve("Contents/Resources/start"));
    var text= new String(start, StandardCharsets.ISO_8859_1);
    var quoted= Pattern.compile("#!/bin/sh\nexec '(.*)' \"\\$[{]1%/}\"\n", Pattern.DOTALL).matcher(text);
    if (!quoted.matches()){ return Optional.empty(); }
    return Util.filePath(quoted.group(1).replace("'\\''", "'").getBytes(StandardCharsets.ISO_8859_1)).filter(p -> Arrays.equals(start, Util.launcher(p, "\"${1%/}\"")));
  }
  static List<Claim> claims(Path bundle){
    var plist= parsed(bundle.resolve("Contents/Info.plist"));
    return elements(value(plist, "CFBundleDocumentTypes")).flatMap(d -> strings(value(d, "CFBundleTypeIconFile")).limit(1).flatMap(n -> strings(value(d, "LSItemContentTypes")).flatMap(t -> typeTags(plist, t).map(e -> new Claim(e, t, n))))).distinct().toList();
  }
  private static List<Item> items(Path bundle){ return program(bundle).stream().flatMap(p -> claims(bundle).stream().map(c -> new Item(new Kept(c.extension(), p), c.type(), c.iconName()))).toList(); }
  private static Map<String,Map.Entry<Path,Item>> held(FamilyId f){
    var res= new LinkedHashMap<String,Map.Entry<Path,Item>>();
    for (var b : bundles(f)){ items(b).forEach(i -> res.put(i.kept().extension(), Map.entry(b, i))); }
    return res;
  }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){
    var objectives= List.copyOf(icons.keySet());
    var exts= objectives.stream().map(o -> o.extension().name()).toList();
    if (!f.made() && !adoptable(f, objectives)){ return new Obstacles(foreign(f, _ -> true).notWritable(), exts); }
    var fresh= objectives.stream().flatMap(o -> fresh(f, o, icons.get(o).getFirst())).toList();
    var inEffect= Stream.concat(fresh.stream(), families().stream().flatMap(g -> held(g).values().stream().filter(MacAssociations::holds).map(Map.Entry::getValue))).toList();
    var damaged= handlersShaped(storedHandlers()) ? Stream.<Path>empty() : Stream.of(preferences());
    Predicate<Item> rewrites= i -> Stream.concat(bundleOf(f, i), touched(f, i.kept().extension()::equals, false).stream()).anyMatch(b -> unlisted(b, exts::contains));
    var others= others(f, exts::contains);
    var blocked= Stream.concat(fresh.stream().filter(i -> covered(i, inEffect) || rewrites.test(i)).map(i -> i.kept().extension()), others.stream().flatMap(g -> blocked(g, exts::contains).stream())).distinct().toList();
    var rewritten= Stream.concat(fresh.stream().flatMap(i -> bundleOf(f, i)), touched(f, exts::contains, false).stream()).distinct().toList();
    var mine= f.made() ? Stream.of(notWritable(f, rewritten).stream(), unreadable(rewritten.stream()), opaque(f)).flatMap(s -> s).toList() : foreignNotWritable(apps.apply(f)).toList();
    var theirs= others.stream().flatMap(g -> Stream.concat(notWritable(g, touched(g, exts::contains, false)).stream(), unreadable(touched(g, exts::contains, false).stream())));
    var taken= unreadable(exts.stream().flatMap(e -> theirTypes(e).filter(MacAssociations::takeable)).map(SystemType::bundle));
    return new Obstacles(Stream.of(mine.stream(), theirs, taken, damaged).flatMap(s -> s).distinct().toList(), blocked);
  }
  private static boolean adoptable(FamilyId f, List<Objective> objectives){
    var programs= foreign.get().stream().filter(a -> a.familyId().equals(f)).flatMap(a -> a.program().stream()).toList();
    var bundles= apps.apply(f);
    return bundles.size() == 1 && !developer.test(bundles.getFirst()) && objectives.stream().allMatch(o -> programs.contains(o.program()));
  }
  private static List<FamilyId> others(FamilyId f, Predicate<String> gone){ return families().stream().filter(g -> !g.equals(f) && !touched(g, gone, false).isEmpty()).toList(); }
  private static boolean covered(Item i, List<Item> held){
    var set= held.stream().filter(x -> x.kept().program().equals(i.kept().program()) && x.iconName().equals(i.iconName())).map(x -> x.kept().extension()).toList();
    return tags.apply(i.type()).stream().map(Util::lower).filter(t -> !t.equals(i.kept().extension())).anyMatch(t -> !set.contains(t));
  }
  private static List<Claim> claims(List<Path> bundles){ return bundles.stream().flatMap(b -> claims(b).stream()).toList(); }
  private static List<String> blocked(FamilyId f, Predicate<String> gone){
    var claims= claims(bundles(f));
    var kept= claims.stream().filter(c -> !gone.test(c.extension())).map(c -> Util.lower(c.type())).toList();
    var shared= claims.stream().filter(c -> gone.test(c.extension()) && kept.contains(Util.lower(c.type()))).map(Claim::extension);
    var unlisted= touched(f, gone, false).stream().filter(b -> unlisted(b, gone)).flatMap(b -> Stream.concat(named(b), declaredIn(b)).filter(gone));
    return Stream.concat(shared, unlisted).distinct().toList();
  }
  private static boolean unlisted(Path bundle, Predicate<String> dropped){ return declaredIn(bundle).anyMatch(e -> !dropped.test(e) && named(bundle).noneMatch(e::equals)); }
  private static List<Path> touched(FamilyId f, Predicate<String> gone, boolean everything){ return bundles(f).stream().filter(b -> everything || named(b).anyMatch(gone) || declaredIn(b).anyMatch(gone)).toList(); }
  private static Stream<String> named(Path bundle){ return claims(bundle).stream().map(Claim::extension); }
  static Stream<String> declaredIn(Path bundle){
    var plist= parsed(bundle.resolve("Contents/Info.plist"));
    var documents= elements(value(plist, "CFBundleDocumentTypes")).flatMap(d -> strings(value(d, "CFBundleTypeExtensions"))).map(Util::lower);
    return Stream.concat(Stream.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations").flatMap(k -> elements(value(plist, k))).flatMap(MacAssociations::tagsOf), documents);
  }
  private static MemorySegment value(MemorySegment dict, String key){ return dict.equals(MemorySegment.NULL) || !typed(dict, "CFDictionaryGetTypeID") ? MemorySegment.NULL : ptr("CFDictionaryGetValue", dict, cfString(key)); }
  private static Stream<MemorySegment> elements(MemorySegment array){
    if (array.equals(MemorySegment.NULL) || !typed(array, "CFArrayGetTypeID")){ return Stream.empty(); }
    return LongStream.range(0, count(array)).mapToObj(i -> ptr("CFArrayGetValueAtIndex", array, i));
  }
  private static Stream<String> strings(MemorySegment value){
    if (value.equals(MemorySegment.NULL)){ return Stream.empty(); }
    if (typed(value, "CFStringGetTypeID")){ return Stream.of(text(value)); }
    return elements(value).filter(v -> typed(v, "CFStringGetTypeID")).map(MacAssociations::text);
  }
  private static List<Path> notWritable(FamilyId f, List<Path> bundles){
    var inside= bundles.stream().flatMap(b -> Stream.concat(Stream.of(b.getParent()), Util.tree(b).stream().filter(Files::isDirectory)));
    return Stream.concat(Stream.of(own(f)), inside).filter(p -> !Util.changeable(p) || Files.exists(p) && !Files.isReadable(p) || p.getFileName().toString().length() > 255).distinct().toList();
  }
  private static Stream<Path> opaque(FamilyId f){ return bundles(f).stream().map(b -> b.resolve("Contents/Info.plist")).filter(p -> Files.exists(p) && !Files.isReadable(p)); }
  private static Stream<Path> foreignNotWritable(List<Path> bundles){ return Stream.concat(bundles.stream().map(b -> b.resolve("Contents")).filter(c -> !Util.changeable(c)), unreadable(bundles.stream())); }
  private static Stream<Path> unreadable(Stream<Path> bundles){ return bundles.distinct().flatMap(b -> Util.tree(b).stream()).filter(p -> !Files.isReadable(p) || Files.isRegularFile(p) && !Util.changeable(p)); }
  private static Stream<SystemType> theirTypes(String e){ return Stream.of(systemTypes, folderTypes).flatMap(t -> t.apply(e).stream()).filter(d -> !ours(d.bundle())); }
  public Obstacles commit(FamilyId f, Map<Objective,List<byte[]>> icons){
    var res= obstacles(f, icons);
    if (!res.none()){ return res; }
    if (!f.made()){ adopted(f, icons); return res; }
    committed(f, icons);
    return res;
  }
  public Obstacles release(FamilyId f, Predicate<String> gone){ return release(f, gone, false); }
  public Obstacles eradicate(FamilyId f){ return release(f, _ -> true, true); }
  private Obstacles release(FamilyId f, Predicate<String> gone, boolean everything){
    if (!f.made()){ return foreignRelease(f, gone, everything); }
    var touched= touched(f, gone, everything);
    if (!handlersShaped(storedHandlers())){ return new Obstacles(touched.isEmpty() ? List.of() : List.of(preferences()), List.of()); }
    var all= handlersCopy();
    var handled= LongStream.range(0, count(all)).anyMatch(i -> ofRelease(f, gone, everything, all, i));
    var empty= everything && Files.isDirectory(own(f)) && Util.entries(own(f)).isEmpty();
    var opaque= everything ? List.<Path>of() : opaque(f).toList();
    if (touched.isEmpty() && !handled && !empty && opaque.isEmpty()){ return new Obstacles(List.of(), List.of()); }
    var res= new Obstacles(Stream.of(notWritable(f, touched).stream(), unreadable(touched.stream().filter(b -> !named(b).allMatch(gone))), opaque.stream()).flatMap(s -> s).distinct().toList(), blocked(f, gone));
    if (!res.none()){ return res; }
    released(f, touched, gone, everything);
    reloaded();
    refresh.run();
    return res;
  }
  private Obstacles foreignRelease(FamilyId f, Predicate<String> gone, boolean everything){
    var bundles= apps.apply(f).stream().filter(b -> named(b, gone)).toList();
    if (bundles.stream().anyMatch(developer)){ return foreign(f, gone); }
    if (!handlersShaped(storedHandlers())){ return new Obstacles(List.of(preferences()), List.of()); }
    var all= handlersCopy();
    var handled= LongStream.range(0, count(all)).anyMatch(i -> ofRelease(f, gone, everything, all, i));
    if (bundles.isEmpty() && !handled){ return new Obstacles(List.of(), List.of()); }
    var blocked= bundles.stream().flatMap(b -> claimed(b).filter(t -> !declares(b, t))).flatMap(t -> split(t, gone)).distinct().toList();
    var res= new Obstacles(foreignNotWritable(bundles).toList(), blocked);
    if (!res.none()){ return res; }
    bundles.forEach(b -> signedAgain(b, without(b, gone)));
    unchosen(f, Set.of(), Set.of(), Set.of(), gone, everything);
    reloaded();
    refresh.run();
    return res;
  }
  private void adopted(FamilyId f, Map<Objective,List<byte[]>> icons){
    var bundle= apps.apply(f).getFirst();
    var objectives= List.copyOf(icons.keySet());
    var exts= objectives.stream().map(o -> o.extension().name()).toList();
    var fresh= objectives.stream().flatMap(o -> fresh(f, o, icons.get(o).getFirst())).toList();
    taken(exts);
    others(f, exts::contains).forEach(g -> released(g, touched(g, exts::contains, false), exts::contains, false));
    objectives.forEach(o -> Util.write(bundle.resolve("Contents/Resources").resolve(Util.hash(icons.get(o).getFirst())+".icns"), icons.get(o).getFirst()));
    var plist= without(bundle, exts::contains);
    appended(plist, "CFBundleDocumentTypes", Util.join(fresh.stream().map(i -> document(i.iconName(), i.type(), exports(f, i.type(), i.kept().extension()) ? "Owner" : "Alternate")), "", ""));
    appended(plist, "UTExportedTypeDeclarations", Util.join(fresh.stream().filter(i -> exports(f, i.type(), i.kept().extension())).map(i -> exported(i.type(), i.kept().extension(), i.iconName())), "", ""));
    signedAgain(bundle, plist);
    var handlers= new LinkedHashMap<String,String>();
    fresh.forEach(i -> handlers.put(i.type(), f.name()));
    choose(handlers);
    refresh.run();
  }
  private static void registered(Path bundle){ if (register.applyAsInt(bundle) != 0){ throw new Error("Broken Environment"); } }
  private static boolean named(Path bundle, Predicate<String> gone){ return Stream.concat(declaredIn(bundle), claimed(bundle).flatMap(t -> tags.apply(t).stream()).map(Util::lower)).anyMatch(gone); }
  private static Stream<String> claimed(Path bundle){ return elements(value(parsed(bundle.resolve("Contents/Info.plist")), "CFBundleDocumentTypes")).flatMap(d -> strings(value(d, "LSItemContentTypes"))); }
  private static boolean declares(Path bundle, String type){
    var plist= parsed(bundle.resolve("Contents/Info.plist"));
    return Stream.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations").flatMap(k -> elements(value(plist, k))).flatMap(t -> strings(value(t, "UTTypeIdentifier"))).anyMatch(type::equalsIgnoreCase);
  }
  private static Stream<String> split(String type, Predicate<String> gone){
    var all= tags.apply(type).stream().map(Util::lower).toList();
    return all.stream().allMatch(gone) ? Stream.empty() : all.stream().filter(gone);
  }
  private static MemorySegment without(Path bundle, Predicate<String> gone){
    var plist= ptr("CFPropertyListCreateDeepCopy", MemorySegment.NULL, parsed(bundle.resolve("Contents/Info.plist")), 2L);
    dropped(value(plist, "CFBundleDocumentTypes"), d -> documentTags(plist, d), gone);
    elements(value(plist, "CFBundleDocumentTypes")).forEach(d -> pruned(d, "CFBundleTypeExtensions", gone));
    elements(value(plist, "CFBundleDocumentTypes")).forEach(d -> pruned(d, "LSItemContentTypes", t -> allGone(typeTags(plist, t).toList(), gone)));
    Stream.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations").forEach(k -> dropped(value(plist, k), MacAssociations::tagsOf, gone));
    Stream.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations").flatMap(k -> elements(value(plist, k))).forEach(t -> pruned(value(t, "UTTypeTagSpecification"), "public.filename-extension", gone));
    return plist;
  }
  private static Stream<String> tagsOf(MemorySegment declaration){ return strings(value(value(declaration, "UTTypeTagSpecification"), "public.filename-extension")).map(Util::lower); }
  private static Stream<String> documentTags(MemorySegment plist, MemorySegment document){ return Stream.concat(strings(value(document, "CFBundleTypeExtensions")).map(Util::lower), strings(value(document, "LSItemContentTypes")).flatMap(t -> typeTags(plist, t))); }
  private static Stream<String> typeTags(MemorySegment plist, String type){
    var own= Stream.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations").flatMap(k -> elements(value(plist, k))).filter(t -> strings(value(t, "UTTypeIdentifier")).anyMatch(type::equalsIgnoreCase)).toList();
    return own.isEmpty() ? tags.apply(type).stream().map(Util::lower) : own.stream().flatMap(MacAssociations::tagsOf);
  }
  private static void dropped(MemorySegment array, Function<MemorySegment,Stream<String>> exts, Predicate<String> gone){
    var drop= LongStream.range(0, elements(array).count()).filter(i -> allGone(exts.apply(ptr("CFArrayGetValueAtIndex", array, i)).toList(), gone)).boxed().toList();
    drop.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, array, i));
  }
  private static boolean allGone(List<String> exts, Predicate<String> gone){ return !exts.isEmpty() && exts.stream().allMatch(gone); }
  private static void pruned(MemorySegment dict, String key, Predicate<String> gone){
    var v= value(dict, key);
    if (v.equals(MemorySegment.NULL)){ return; }
    if (typed(v, "CFStringGetTypeID")){ if (gone.test(Util.lower(text(v)))){ call("CFDictionaryRemoveValue", null, dict, cfString(key)); } return; }
    var drop= LongStream.range(0, count(v)).filter(i -> strings(ptr("CFArrayGetValueAtIndex", v, i)).map(Util::lower).anyMatch(gone)).boxed().toList();
    drop.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, v, i));
  }
  private static void appended(MemorySegment plist, String key, String items){
    if (items.isEmpty()){ return; }
    var array= value(plist, key);
    if (array.equals(MemorySegment.NULL)){ array= ptr("CFArrayCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeArrayCallBacks")); call("CFDictionarySetValue", null, plist, cfString(key), array); }
    var target= array;
    elements(parsed(Util.utf8("<plist version=\"1.0\"><array>"+items+"</array></plist>"))).forEach(x -> call("CFArrayAppendValue", null, target, x));
  }
  private static void signedAgain(Path bundle, MemorySegment plist){
    var data= ptr("CFPropertyListCreateData", MemorySegment.NULL, plist, 100L, 0L, MemorySegment.NULL);
    long length= call("CFDataGetLength", ValueLayout.JAVA_LONG, data);
    var bytes= ptr("CFDataGetBytePtr", data).reinterpret(length).toArray(ValueLayout.JAVA_BYTE);
    var old= new String(Util.content(bundle.resolve("Contents/Info.plist")), StandardCharsets.UTF_8);
    Util.write(bundle.resolve("Contents/Info.plist"), bytes);
    var text= new String(bytes, StandardCharsets.UTF_8);
    Util.entries(bundle.resolve("Contents/Resources")).stream().map(r -> r.getFileName().toString()).filter(n -> n.matches("[0-9a-f]{16}[.]icns") && old.contains(n) && !text.contains(n)).forEach(n -> Util.ofV(() -> Files.delete(bundle.resolve("Contents/Resources").resolve(n))));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", "--preserve-metadata=entitlements,requirements,flags,runtime", bundle.toString()));
  }
  private static boolean ofRelease(FamilyId f, Predicate<String> gone, boolean everything, MemorySegment all, long i){
    var made= f.made() && type(all, i).filter(t -> ownType(f, gone, Util.lower(t))).isPresent();
    if (!made && roles(all, i).noneMatch(r -> roleOf(f, r))){ return false; }
    var tagged= field(all, i, "LSHandlerContentTagClass").equals(Optional.of("public.filename-extension")) && field(all, i, "LSHandlerContentTag").map(Util::lower).filter(gone).isPresent();
    return everything && f.made() || tagged || type(all, i).filter(t -> releasedType(f, gone, Util.lower(t))).isPresent();
  }
  private static Stream<Item> fresh(FamilyId f, Objective o, byte[] icns){
    var own= f.name()+"."+o.extension().name();
    Predicate<SystemType> replaced= d -> ours(d.bundle()) || !f.made() && apps.apply(f).contains(d.bundle()) || takeable(d);
    var file= systemTypes.apply(o.extension().name()).filter(replaced.negate()).map(SystemType::type).orElse(own);
    var folder= folderTypes.apply(o.extension().name()).map(d -> replaced.test(d) ? own+"-folder" : d.type());
    return Stream.concat(Stream.of(file), folder.stream()).distinct().map(t -> new Item(Kept.of(o), t, Util.hash(icns)+".icns"));
  }
  private static boolean takeable(SystemType d){ return Util.changeable(d.bundle().resolve("Contents")) && !developer.test(d.bundle()); }
  private static void taken(List<String> exts){ exts.stream().flatMap(e -> theirTypes(e).filter(MacAssociations::takeable)).map(SystemType::bundle).distinct().toList().forEach(b -> signedAgain(b, without(b, exts::contains))); }
  private void committed(FamilyId f, Map<Objective,List<byte[]>> icons){
    var objectives= List.copyOf(icons.keySet());
    var exts= objectives.stream().map(o -> o.extension().name()).toList();
    var fresh= objectives.stream().flatMap(o -> fresh(f, o, icons.get(o).getFirst())).toList();
    taken(exts);
    others(f, exts::contains).forEach(g -> released(g, touched(g, exts::contains, false), exts::contains, false));
    var old= touched(f, exts::contains, false);
    objectives.forEach(o -> fresh.stream().filter(i -> i.kept().equals(Kept.of(o))).forEach(i -> Util.write(iconFile(made(f, i), i), icons.get(o).getFirst())));
    var touched= Stream.concat(fresh.stream().map(i -> made(f, i)), old.stream()).distinct().toList();
    touched.forEach(b -> edited(f, b, exts::contains, fresh.stream().filter(i -> made(f, i).equals(b)).toList()));
    var handlers= new LinkedHashMap<String,String>();
    fresh.forEach(i -> handlers.put(i.type(), identifier(made(f, i))));
    choose(handlers);
    refresh.run();
  }
  private void released(FamilyId f, List<Path> touched, Predicate<String> gone, boolean everything){
    var types= claims(touched).stream().filter(c -> gone.test(c.extension())).map(c -> Util.lower(c.type())).collect(Collectors.toUnmodifiableSet());
    var roles= touched.stream().map(MacAssociations::identifier).collect(Collectors.toUnmodifiableSet());
    var emptied= touched.stream().filter(b -> named(b).allMatch(gone)).map(MacAssociations::identifier).collect(Collectors.toUnmodifiableSet());
    touched.forEach(b -> edited(f, b, gone, List.of()));
    unchosen(f, types, roles, emptied, gone, everything);
    if (Files.isDirectory(own(f)) && Util.entries(own(f)).isEmpty()){ Util.ofV(() -> Files.delete(own(f))); }
  }
  private static void edited(FamilyId f, Path bundle, Predicate<String> dropped, List<Item> added){
    var claims= Stream.concat(added.stream().map(Item::claim), claims(bundle).stream().filter(c -> !dropped.test(c.extension()))).distinct().toList();
    if (claims.isEmpty()){ Util.rmTree(bundle.getParent()); return; }
    declared(f, bundle, claims);
    added.stream().findFirst().ifPresent(i -> launched(bundle, i.kept().program()));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
  }
  private static void launched(Path bundle, FilePath program){
    var start= bundle.resolve("Contents/Resources/start");
    Util.write(start, Util.launcher(program, "\"${1%/}\""));
    Util.ofV(() -> Files.setPosixFilePermissions(start, PosixFilePermissions.fromString("rwx------")));
    var made= bundle.resolve("Contents/droplet.app");
    Util.rmTree(made);
    Util.req(Stream.concat(Stream.of("/usr/bin/osacompile", "-o", made.toString()), droplet.stream().flatMap(l -> Stream.of("-e", l))).toList());
    Stream.of("MacOS/droplet", "Resources/Scripts/main.scpt", "Resources/droplet.rsrc").forEach(p -> moved(made.resolve("Contents").resolve(p), bundle.resolve("Contents").resolve(p)));
    Util.rmTree(made);
  }
  private static void moved(Path from, Path to){ Util.ofV(() -> Files.move(from, Files.createDirectories(to.getParent()).resolve(to.getFileName()), StandardCopyOption.REPLACE_EXISTING)); }
  private static void declared(FamilyId f, Path bundle, List<Claim> claims){
    var resources= bundle.resolve("Contents/Resources");
    var icons= claims.stream().map(Claim::iconName).toList();
    Util.entries(resources).stream().filter(p -> p.getFileName().toString().endsWith(".icns") && !icons.contains(p.getFileName().toString())).forEach(p -> Util.ofV(() -> Files.delete(p)));
    var documents= Util.join(claims.stream().map(c -> document(c.iconName(), c.type(), exports(f, c.type(), c.extension()) ? "Owner" : "Alternate")).distinct(), "", "");
    var exported= Util.join(claims.stream().filter(c -> exports(f, c.type(), c.extension())).map(c -> exported(c.type(), c.extension(), c.iconName())), "", "");
    Util.write(bundle.resolve("Contents/Info.plist"), plist(identifier(bundle), icons.getFirst(), documents, exported));
  }
  private static boolean exports(FamilyId f, String type, String extension){ return ofFile(type).equalsIgnoreCase(f.name()+"."+extension); }
  private static String ofFile(String type){ return type.replaceFirst("-folder$", ""); }
  private static Path preferences(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences").resolve(launchServices+".plist"); }
  private static boolean handlersShaped(MemorySegment all){ return all.equals(MemorySegment.NULL) || typed(all, "CFArrayGetTypeID"); }
  private static boolean typed(MemorySegment cf, String typeId){ return (long)call("CFGetTypeID", ValueLayout.JAVA_LONG, cf) == (long)call(typeId, ValueLayout.JAVA_LONG); }
  private static MemorySegment parsed(Path file){ return parsed(Util.content(file)); }
  private static MemorySegment parsed(byte[] bytes){
    return ptr("CFPropertyListCreateWithData", MemorySegment.NULL, ptr("CFDataCreate", MemorySegment.NULL, Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length), 1L, MemorySegment.NULL, MemorySegment.NULL);
  }
  private static MemorySegment storedHandlers(){ return ptr("CFPreferencesCopyAppValue", cfString("LSHandlers"), cfString(launchServices)); }
  private static MemorySegment handlersCopy(){
    var all= storedHandlers();
    if (all.equals(MemorySegment.NULL)){ return ptr("CFArrayCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeArrayCallBacks")); }
    return ptr("CFArrayCreateMutableCopy", MemorySegment.NULL, 0L, all);
  }
  private static void store(String app, String key, MemorySegment value){
    call("CFPreferencesSetAppValue", null, cfString(key), value, cfString(app));
    boolean stored= call("CFPreferencesAppSynchronize", ValueLayout.JAVA_BOOLEAN, cfString(app));
    assert stored;
  }
  private static boolean typeIn(MemorySegment array, long i, Set<String> types){ return type(array, i).map(Util::lower).filter(types::contains).isPresent(); }
  private static void choose(Map<String,String> chosen){
    var all= handlersCopy();
    var types= chosen.keySet().stream().map(Util::lower).collect(Collectors.toUnmodifiableSet());
    LongStream.range(0, count(all)).filter(i -> typeIn(all, i, types)).boxed().toList().reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, all, i));
    chosen.forEach((t, id) -> call("CFArrayAppendValue", null, all, handler(t, id)));
    store(launchServices, "LSHandlers", all);
    reloaded();
  }
  private static void reloaded(){
    var before= recorded.get();
    if (Util.mine(i -> Util.named(i, Set.of("lsd"))).findAny().isPresent()){ Util.req(reload); }
    var after= recorded.get();
    var lost= before.stream().filter(b -> !ours(b) && (changed(b) || !after.contains(b) && Files.exists(b)));
    Stream.of(bundles().stream(), after.stream().filter(MacAssociations::ours), lost).flatMap(s -> s).distinct().toList().forEach(MacAssociations::registered);
  }
  private static boolean changed(Path bundle){
    var plist= bundle.resolve("Contents/Info.plist");
    return Files.exists(plist) && Util.of(() -> Files.getLastModifiedTime(plist)).toInstant().isAfter(Instant.now().minusSeconds(20));
  }
  private static List<Path> recordedNatively(){
    var res= new String(Util.req(List.of(lsregister, "-dump", "Alias")), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("path:")).map(l -> Path.of(l.substring(5).strip())).toList();
    if (res.isEmpty()){ throw new Error("Broken Environment"); }
    return res;
  }
  private static MemorySegment handler(String type, String identifier){
    var res= ptr("CFDictionaryCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeDictionaryKeyCallBacks"), symbol("kCFTypeDictionaryValueCallBacks"));
    call("CFDictionarySetValue", null, res, cfString("LSHandlerContentType"), cfString(type));
    call("CFDictionarySetValue", null, res, cfString("LSHandlerRoleAll"), cfString(identifier));
    return res;
  }
  private static void unchosen(FamilyId f, Set<String> types, Set<String> roles, Set<String> emptied, Predicate<String> gone, boolean everything){
    var all= handlersCopy();
    var named= LongStream.range(0, count(all)).boxed().filter(i -> ofRelease(f, gone, everything, all, i) || leaves(all, i, types, roles, emptied)).toList();
    if (named.isEmpty()){ return; }
    named.reversed().forEach(i -> call("CFArrayRemoveValueAtIndex", null, all, i));
    store(launchServices, "LSHandlers", all);
  }
  private static boolean leaves(MemorySegment all, long i, Set<String> types, Set<String> roles, Set<String> emptied){
    var named= roles(all, i).filter(roles::contains).toList();
    return !named.isEmpty() && (named.stream().anyMatch(emptied::contains) || typeIn(all, i, types));
  }
  private static boolean releasedType(FamilyId f, Predicate<String> gone, String type){ return ownType(f, gone, type) || tags.apply(type).stream().map(Util::lower).anyMatch(gone); }
  private static boolean ownType(FamilyId f, Predicate<String> gone, String type){ return ofFile(type).matches(Pattern.quote(f.name())+"[.][a-z0-9]+") && gone.test(ofFile(type).substring(f.name().length() + 1)); }
  private static boolean roleOf(FamilyId f, String role){ return f.made() ? role.matches(f.name()+"[.][0-9a-f]{16}") : role.equalsIgnoreCase(f.name()); }
  private static long count(MemorySegment array){ return call("CFArrayGetCount", ValueLayout.JAVA_LONG, array); }
  private static Optional<String> type(MemorySegment array, long i){ return field(array, i, "LSHandlerContentType"); }
  private static Stream<String> roles(MemorySegment array, long i){ return Stream.of("LSHandlerRoleAll", "LSHandlerRoleViewer", "LSHandlerRoleEditor", "LSHandlerRoleShell").flatMap(k -> field(array, i, k).stream()); }
  private static Optional<String> field(MemorySegment array, long i, String key){
    var value= value(ptr("CFArrayGetValueAtIndex", array, i), key);
    return value.equals(MemorySegment.NULL) || !typed(value, "CFStringGetTypeID") ? Optional.empty() : Optional.of(text(value));
  }
  private static String text(MemorySegment cf){
    long length= call("CFStringGetLength", ValueLayout.JAVA_LONG, cf);
    return LongStream.range(0, length).mapToObj(i -> String.valueOf(MacAssociations.<Character>call("CFStringGetCharacterAtIndex", ValueLayout.JAVA_CHAR, cf, i))).collect(Collectors.joining());
  }
  private static String string(String value){ return "<string>"+value.replace("&", "&amp;").replace("<", "&lt;")+"</string>"; }
  private static String document(String icon, String type, String rank){
    return "<dict><key>CFBundleTypeRole</key>"+string("Viewer")+"<key>CFBundleTypeIconFile</key>"+string(icon)
      +"<key>LSHandlerRank</key>"+string(rank)+"<key>LSItemContentTypes</key><array>"+string(type)+"</array></dict>\n";
  }
  private static String exported(String type, String ext, String icon){
    return "<dict><key>UTTypeIdentifier</key>"+string(type)+"<key>UTTypeIconFile</key>"+string(icon)
      +"<key>UTTypeConformsTo</key><array>"+string(ofFile(type).equals(type) ? "public.data" : "com.apple.package")+"</array>"
      +"<key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array>"+string(ext)+"</array></dict></dict>\n";
  }
  private static String plist(String identifier, String icon, String documents, String exported){
    return """
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>CFBundleExecutable</key><string>droplet</string>
<key>CFBundleIdentifier</key><string>%s</string>
<key>CFBundleIconFile</key><string>%s</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleDocumentTypes</key><array>
%s</array>
<key>UTExportedTypeDeclarations</key><array>
%s</array>
</dict></plist>
""".formatted(identifier, icon, documents, exported);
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
  private static MemorySegment cfString(String s){ return ptr("CFStringCreateWithCString", MemorySegment.NULL, Arena.ofAuto().allocateFrom(s), 0x08000100); }
  private static Path path(MemorySegment url){
    var buffer= Arena.ofAuto().allocate(4096);
    boolean located= call("CFURLGetFileSystemRepresentation", ValueLayout.JAVA_BOOLEAN, url, true, buffer, 4096L);
    assert located;
    return Path.of(buffer.getString(0));
  }
  private static MemorySegment global(String name){ return symbol(name).reinterpret(ValueLayout.ADDRESS.byteSize()).get(ValueLayout.ADDRESS, 0); }
  private static CompletableFuture<Boolean> iconsCleared;
  static void iconsReplied(MemorySegment block, boolean ok, MemorySegment error){ iconsCleared.complete(ok); }
  private static MemorySegment sent(MemorySegment to, String selector){ return ptr("objc_msgSend", to, ptr("sel_registerName", Arena.global().allocateFrom(selector))); }
  @SuppressWarnings("restricted")
  private static void iconsClearedNatively(){
    Util.library("/System/Library/PrivateFrameworks/IconServices.framework/IconServices");
    var a= Arena.global();
    var desc= a.allocate(24);
    desc.set(ValueLayout.JAVA_LONG, 8, 32L);
    desc.set(ValueLayout.ADDRESS, 16, a.allocateFrom("v20@?0B8@\"NSError\"12"));
    var block= a.allocate(32);
    block.set(ValueLayout.ADDRESS, 0, symbol("_NSConcreteGlobalBlock"));
    block.set(ValueLayout.JAVA_INT, 8, (1 << 28) | (1 << 30));
    try{ block.set(ValueLayout.ADDRESS, 16, Linker.nativeLinker().upcallStub(MethodHandles.lookup().findStatic(MacAssociations.class, "iconsReplied", MethodType.methodType(void.class, MemorySegment.class, boolean.class, MemorySegment.class)), FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_BOOLEAN, ValueLayout.ADDRESS), a)); }
    catch (ReflectiveOperationException e){ throw new AssertionError(e); }
    block.set(ValueLayout.ADDRESS, 24, desc);
    iconsCleared= new CompletableFuture<>();
    call("objc_msgSend", null, sent(sent(sent(ptr("objc_getClass", a.allocateFrom("ISIconManager")), "sharedInstance"), "connection"), "remoteObjectProxy"), ptr("sel_registerName", a.allocateFrom("clearAllCachedItemsWithReply:")), block);
    if (!iconsCleared.join()){ throw new Error("Broken Environment"); }
  }
  private static void refreshNatively(){
    iconsClearedNatively();
    var unset= ptr("CFPreferencesCopyValue", cfString("NSQuitAlwaysKeepsWindows"), cfString("com.apple.finder"), global("kCFPreferencesCurrentUser"), global("kCFPreferencesAnyHost")).equals(MemorySegment.NULL);
    if (unset){ store("com.apple.finder", "NSQuitAlwaysKeepsWindows", global("kCFBooleanTrue")); }
    var old= Util.mine(i -> Util.named(i, Set.of("finder"))).toList();
    old.forEach(ProcessHandle::destroy);
    old.forEach(p -> p.onExit().join());
    while (Util.mine(i -> Util.named(i, Set.of("finder"))).findAny().isEmpty()){ LockSupport.parkNanos(100_000_000L); }
    if (unset){ store("com.apple.finder", "NSQuitAlwaysKeepsWindows", MemorySegment.NULL); }
  }
  private static List<IconAssociation> foreignNatively(){
    var claims= recorded.get().stream().filter(b -> !ours(b) && Files.isReadable(b.resolve("Contents/Info.plist"))).distinct().flatMap(b -> documented(b).distinct().map(e -> Map.entry(e, b))).collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    var declared= elements(ptr("_UTCopyDeclaredTypeIdentifiers")).flatMap(t -> tags.apply(text(t)).stream()).map(Util::lower);
    return Stream.concat(declared, claims.keySet().stream().sorted()).filter(e -> !e.isEmpty() && !e.equals("*")).distinct().flatMap(e -> foreign(e, claims.getOrDefault(e, List.of()))).toList();
  }
  private static Stream<String> documented(Path bundle){
    var plist= parsed(bundle.resolve("Contents/Info.plist"));
    var own= Stream.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations").flatMap(k -> elements(value(plist, k)))
      .flatMap(t -> strings(value(t, "UTTypeIdentifier")).map(i -> Map.entry(Util.lower(i), tagsOf(t).toList()))).collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.flatMapping(e -> e.getValue().stream(), Collectors.toList())));
    var documents= elements(value(plist, "CFBundleDocumentTypes")).toList();
    var types= documents.stream().flatMap(d -> strings(value(d, "LSItemContentTypes"))).map(Util::lower).distinct().flatMap(t -> own.containsKey(t) ? own.get(t).stream() : tags.apply(t).stream().map(Util::lower));
    return Stream.concat(documents.stream().flatMap(d -> strings(value(d, "CFBundleTypeExtensions"))).map(Util::lower), types);
  }
  private static Stream<IconAssociation> foreign(String e, List<Path> claiming){
    var type= typesOf(e).filter(t -> systemType(t).filter(d -> !ours(d.bundle())).isPresent()).findFirst().orElseGet(() -> preferred(e, MemorySegment.NULL));
    var icon= new AbstractIcon(text(type));
    var declarer= ptr("UTTypeCopyDeclaringBundleURL", type);
    var owner= family(declarer);
    var kept= Stream.concat(holderNatively(e).stream().filter(h -> !ours(h)), claiming.stream()).distinct()
      .flatMap(b -> family(url(b)).map(f -> new IconAssociation(f, e, executable(b), icon, owner.orElse(f))).stream()).distinct().toList();
    var bare= owner.filter(o -> !ours(path(declarer)) && kept.stream().noneMatch(k -> k.familyId().equals(o))).map(o -> new IconAssociation(o, e, Optional.empty(), icon, o));
    return Stream.concat(kept.stream(), bare.stream());
  }
  private static Optional<FamilyId> family(MemorySegment url){
    if (url.equals(MemorySegment.NULL)){ return Optional.empty(); }
    if (ours(path(url))){ return familyIn(path(url)); }
    var bundle= ptr("CFBundleCreate", MemorySegment.NULL, url);
    var id= bundle.equals(MemorySegment.NULL) ? bundle : ptr("CFBundleGetIdentifier", bundle);
    return id.equals(MemorySegment.NULL) ? Optional.empty() : Optional.of(new FamilyId(text(id)));
  }
  private static Optional<FilePath> executable(Path app){
    var url= ptr("CFBundleCopyExecutableURL", ptr("CFBundleCreate", MemorySegment.NULL, url(app)));
    if (!url.equals(MemorySegment.NULL)){ return Optional.of(FileAssociations.path(path(url))); }
    return strings(value(parsed(app.resolve("Contents/Info.plist")), "CFBundleExecutable")).findFirst().map(n -> FileAssociations.path(app.resolve("Contents/MacOS").resolve(n)));
  }
  private static List<Path> appsNatively(FamilyId f){ return elements(ptr("LSCopyApplicationURLsForBundleIdentifier", cfString(f.name()), MemorySegment.NULL)).map(MacAssociations::path).toList(); }
  private static boolean developerNatively(Path bundle){
    var p= Util.of(new ProcessBuilder("/usr/bin/codesign", "-dv", "--verbose=2", bundle.toString()).redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    p.onExit().join();
    return out.lines().anyMatch(l -> l.startsWith("Authority="));
  }
  private static MemorySegment preferred(String ext, MemorySegment conforming){ return ptr("UTTypeCreatePreferredIdentifierForTag", cfString("public.filename-extension"), cfString(ext), conforming); }
  private static Stream<MemorySegment> typesOf(String ext){
    var types= Stream.of("public.data", "com.apple.package").map(c -> preferred(ext, cfString(c))).filter(t -> systemType(t).isPresent()).toList();
    return types.isEmpty() ? Stream.of(preferred(ext, MemorySegment.NULL)) : types.stream();
  }
  private static Optional<SystemType> systemType(MemorySegment type){
    var url= ptr("UTTypeCopyDeclaringBundleURL", type);
    var name= text(type);
    if (!url.equals(MemorySegment.NULL)){ return Optional.of(new SystemType(name, path(url))); }
    return Optional.of(new SystemType(name, Path.of("/"))).filter(_ -> !name.startsWith("dyn."));
  }
  private static int registerNatively(Path bundle){
    if (Files.exists(bundle)){ return call("LSRegisterURL", ValueLayout.JAVA_INT, url(bundle), true); }
    Util.of(new ProcessBuilder(lsregister, "-u", bundle.toString()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)::start).onExit().join();
    return 0;
  }
  private static MemorySegment url(Path bundle){
    var bytes= Util.bytes(bundle);
    return ptr("CFURLCreateFromFileSystemRepresentation", MemorySegment.NULL, Arena.ofAuto().allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length, true);
  }
  private static List<String> tagsNatively(String type){
    return elements(ptr("UTTypeCopyAllTagsWithClass", cfString(type), cfString("public.filename-extension"))).map(MacAssociations::text).toList();
  }
  private static List<Path> holderNatively(String ext){
    return typesOf(ext).map(t -> ptr("LSCopyDefaultApplicationURLForContentType", t, -1, MemorySegment.NULL)).filter(u -> !u.equals(MemorySegment.NULL)).map(MacAssociations::path).distinct().toList();
  }
}

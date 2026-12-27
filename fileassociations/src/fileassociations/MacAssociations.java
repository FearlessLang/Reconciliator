package fileassociations;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;

final class MacAssociations implements Desk{
  record SystemType(String type, Path bundle){}
  static final String lsregister= "/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister";
  static final String finder= "/System/Library/CoreServices/Finder.app/Contents/MacOS/Finder";
  static Function<String,List<SystemType>> fileTypes= e -> declared(e, "public.data");
  static Function<String,List<SystemType>> folderTypes= e -> declared(e, "com.apple.package");
  static Supplier<List<SystemType>> declared= () -> elements(ptr("_UTCopyDeclaredTypeIdentifiers")).map(MacAssociations::systemType).toList();
  static Function<String,List<String>> tags= t -> strings(ptr("UTTypeCopyAllTagsWithClass", cf(t), cf("public.filename-extension"))).map(Util::lower).toList();
  static ToIntFunction<Path> register= MacAssociations::registerNatively;
  static Function<String,List<Path>> holder= MacAssociations::holderNatively;
  static Function<SystemType,List<String>> handlers= t -> strings(ptr("LSCopyAllRoleHandlersForContentType", cf(t.type()), 14)).map(Util::lower).toList();
  static Function<FamilyId,List<Path>> apps= f -> elements(ptr("LSCopyApplicationURLsForBundleIdentifier", cf(f.name()), MemorySegment.NULL)).map(MacAssociations::path).toList();
  static Function<Bundle,FilePath> executable= Bundle::executable;
  static Predicate<Path> developer= MacAssociations::developerNatively;
  static Supplier<List<Path>> recorded= () -> recordedIn(Util.req(List.of(lsregister, "-dump", "Alias")));
  static Supplier<List<Long>> chosenAt= () -> seconds("mod date:.*POSIX ", Util.req(List.of(lsregister, "-dump", "HandlerPref")));
  static Consumer<String> forget= id -> Util.ended(Util.of(new ProcessBuilder("/usr/bin/tccutil", "reset", "All", id).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)::start));
  static Runnable reload= () -> ended("/usr/libexec/lsd");
  static Runnable refresh= MacAssociations::refreshNatively;
  static String launchServices= "com.apple.LaunchServices/com.apple.launchservices.secure";
  private static final String droplet= """
    on open fs
      repeat with f in fs
        do shell script quoted form of (POSIX path of (path to me) & "Contents/Resources/start") & " " & quoted form of POSIX path of f & " > /dev/null 2>&1 &"
      end repeat
    end open
    """;
  private static final String restart= """
    exec 2>/dev/null
    trap '' HUP
    PATH=/usr/bin:/bin:/usr/sbin:/sbin
    windows='com.apple.finder NSQuitAlwaysKeepsWindows'
    app(){ osascript -l JavaScript -e "ObjC.import('AppKit'); \\$.NSRunningApplication.runningApplicationWithProcessIdentifier($1).$2"; }
    alive(){ [ "$(ps -o comm= -p $1)" = "$2" ]; }
    works(){ pmset -g assertions | grep -q "pid $1(Finder).*\\"com[.]apple[.]finder[.]"; }
    forget(){ [ "$(defaults read $windows)" != $$ ] || defaults delete $windows; }
    while alive $2 "$1"; do
      if ! works $2; then
        case "$(defaults read $windows)" in ''|[1-9][0-9]*) defaults write $windows -int $$;; esac
        app $2 terminate
        n=0; while alive $2 "$1" && [ $n -lt 20 ]; do sleep 0.05; n=$((n+1)); done
      fi
      alive $2 "$1" && { exec >/dev/null; forget; sleep 0.5; }
    done
    launchctl kickstart gui/$(id -u)/com.apple.Finder
    n=0; until [ "$(app $(pgrep -x -U $(id -u) Finder) isFinishedLaunching)" = true ] || [ $n = 40 ]; do sleep 0.1; n=$((n+1)); done
    exec >/dev/null
    sleep 10
    forget
    """;
  private static final String launched= "\"${1%/}\"";
  private static final List<String> signing= List.of("-f", "-s", "-", "--preserve-metadata=entitlements,requirements,flags,runtime");
  private static final String documents= "CFBundleDocumentTypes";
  private static final List<String> declarations= List.of("UTExportedTypeDeclarations", "UTImportedTypeDeclarations");
  private static final int bundleMax= 900;
  private static Arena scope= Arena.global();
  public <T> T call(Map<String,String> environment, Supplier<T> body){
    var outer= scope;
    try (var own= Arena.ofConfined()){ scope = own; return body.get(); }
    finally{ scope = outer; }
  }
  public Optional<Map<String,String>> opener(){ return awaited(10, () -> running(finder).findAny().isPresent()) ? Optional.of(Map.of()) : Optional.empty(); }
  public List<byte[]> madeIcon(IntFunction<byte[]> drawn){ return List.of(Images.icns(drawn)); }
  record Bundle(Path path, MemorySegment info, Map<String,List<String>> own){
    Bundle(Path path){ this(path, ptr("CFBundleCopyInfoDictionaryInDirectory", url(path))); }
    Bundle(Path path, MemorySegment info){ this(path, info, declarations.stream().flatMap(k -> elements(value(info, k))).map(d -> Map.entry(strings(value(d, "UTTypeIdentifier")).findFirst().map(Util::lower).orElse(""), extensionsOf(d))).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, Util::push))); }
    Stream<MemorySegment> documents(){ return elements(value(info, documents)); }
    String identifier(){ return strings(value(info, "CFBundleIdentifier")).findFirst().orElse(""); }
    String name(){ return Util.lower(identifier()); }
    boolean inFolder(){ return folderFamily(path).isPresent(); }
    Optional<FamilyId> family(){ return folderFamily(path).or(() -> Optional.of(identifier()).filter(i -> !i.isEmpty()).map(FamilyId::new)); }
    Optional<FilePath> program(){ return inFolder() ? launched(path) : launched(path).or(() -> Optional.of(executable.apply(this))); }
    FilePath executable(){
      var name= strings(value(info, "CFBundleExecutable")).findFirst().orElseGet(() -> path.getFileName().toString().replaceFirst("[.][^.]*$", ""));
      var places= Stream.of("Contents/MacOS", "WrappedBundle", "").map(d -> path.resolve(d).resolve(name)).toList();
      return FileAssociations.path(places.stream().filter(Files::exists).findFirst().orElse(places.getFirst()));
    }
    boolean closed(){ return Stream.of(path, path.resolve("Contents"), plist(path)).anyMatch(MacAssociations::closed); }
    Stream<String> types(){ return documents().flatMap(d -> strings(value(d, "LSItemContentTypes"))).map(Util::lower); }
    List<String> extensions(String type){ return Optional.ofNullable(own.get(Util.lower(type))).orElseGet(() -> extensionsOf(type)); }
    Stream<String> extensions(MemorySegment document){
      return Stream.concat(strings(value(document, "CFBundleTypeExtensions")).map(Util::lower), strings(value(document, "LSItemContentTypes")).flatMap(t -> extensions(t).stream()));
    }
    Stream<String> claimed(){ return documents().flatMap(this::extensions).distinct(); }
    Stream<String> extensions(){ return Stream.concat(claimed(), own.values().stream().flatMap(List::stream)).distinct(); }
    boolean touched(Predicate<String> gone){ return closed() || extensions().anyMatch(gone); }
    boolean leaves(Predicate<String> gone){ return inFolder() && !closed() && extensions().allMatch(gone); }
    List<Shown> shown(){
      return program().stream().flatMap(p -> documents().flatMap(d -> icon(d).flatMap(i -> extensions(d).map(e -> new Shown(e, p, i))))).distinct().toList();
    }
    Stream<ByteBuffer> icon(MemorySegment document){ return strings(value(document, "CFBundleTypeIconFile")).map(n -> ByteBuffer.wrap(Util.content(path.resolve("Contents/Resources").resolve(n)))).filter(ByteBuffer::hasRemaining); }
  }
  private static Optional<FamilyId> folderFamily(Path bundle){
    var hex= Optional.of(Pattern.compile("(?s).*/BundlesFor_((?:[0-9A-F]{2})+)[.]noindex/[^/]+/[^/]+").matcher(bundle.toString())).filter(Matcher::matches).map(m -> m.group(1));
    return hex.map(h -> new FamilyId(decoded(h))).filter(f -> bundle.startsWith(own(f)));
  }
  private static Path support(){
    var res= Path.of(System.getProperty("user.home"), "Library", "Application Support");
    return Files.exists(res) ? Util.of(res::toRealPath) : res;
  }
  private static String decoded(String hex){ return new String(HexFormat.of().parseHex(hex), StandardCharsets.UTF_8); }
  private static String hex(String text){ return HexFormat.of().formatHex(Util.utf8(text)); }
  static String id(FamilyId f){ return "bundlesfor."+hex(f.name()); }
  static String own(FamilyId f, String ext){ return id(f)+"."+hex(ext); }
  static Path own(FamilyId f){ return support().resolve("BundlesFor_"+hex(f.name()).toUpperCase(Locale.ROOT)+".noindex"); }
  static Path slot(FamilyId f, FilePath program){ return own(f).resolve(Util.hash(program.bytes())); }
  static Stream<Path> bundlesIn(Path slot){ return Util.entries(slot).stream().filter(p -> p.toString().endsWith(".app")); }
  private static Stream<Path> inside(FamilyId f){ return Util.entries(own(f)).stream().flatMap(MacAssociations::bundlesIn); }
  private static boolean closed(Path p){ return Files.exists(p) && !Files.isReadable(p); }
  private static Stream<Path> closed(FamilyId f){ return Stream.concat(Stream.of(own(f)), Util.entries(own(f)).stream()).filter(MacAssociations::closed); }
  private static List<Bundle> bundles(FamilyId f, Stream<Path> declaring){
    return Stream.of(inside(f), apps.apply(f).stream(), declaring).flatMap(p -> p).distinct().map(Bundle::new).filter(b -> b.family().equals(Optional.of(f)) || b.closed() && apps.apply(f).contains(b.path())).toList();
  }
  static Optional<FilePath> launched(Path bundle){
    var start= bundle.resolve("Contents/Resources/start");
    return Util.launched(Util.content(start), launched).filter(_ -> Files.isExecutable(start));
  }
  private static Path plist(Path bundle){ return bundle.resolve("Contents/Info.plist"); }
  private static List<String> extensionsOf(String type){
    var own= Pattern.compile("bundlesfor[.][0-9a-f]+[.]((?:[0-9a-f]{2})+)(?:-folder)?").matcher(Util.lower(type));
    return own.matches() ? List.of(decoded(own.group(1))) : tags.apply(type);
  }
  private static List<String> extensionsOf(MemorySegment declaration){ return strings(value(value(declaration, "UTTypeTagSpecification"), "public.filename-extension")).map(Util::lower).toList(); }
  private static Stream<SystemType> types(String e){ return Stream.of(fileTypes, folderTypes).flatMap(t -> t.apply(e).stream()); }
  private static List<SystemType> opening(String e){
    var types= Stream.of(fileTypes, folderTypes).flatMap(t -> t.apply(e).stream().limit(1)).toList();
    return types.isEmpty() ? List.of(systemType(preferred(e, MemorySegment.NULL))) : types;
  }
  public List<IconAssociation> associations(){
    var read= new HashMap<Path,Bundle>();
    var claims= recorded.get().stream().map(p -> read.computeIfAbsent(p, Bundle::new)).flatMap(b -> b.claimed().map(e -> Map.entry(e, b))).collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    var choices= elements(storedHandlers()).toList();
    var chosen= choices.stream().flatMap(h -> strings(value(h, "LSHandlerRoleAll")).flatMap(i -> apps.apply(new FamilyId(i)).stream()).map(p -> Map.entry(tagged(h).map("."::concat).findFirst().orElseGet(() -> type(h)), read.computeIfAbsent(p, Bundle::new)))).collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    var known= Stream.of(declared.get().stream().flatMap(t -> tags.apply(t.type()).stream()), claims.keySet().stream(), choices.stream().flatMap(MacAssociations::chosenExtensions)).flatMap(e -> e);
    return known.distinct().filter(MacAssociations::recognized).flatMap(e -> associations(e, claims.getOrDefault(e, List.of()), t -> chosen.getOrDefault(t, List.of()).reversed().stream(), p -> read.computeIfAbsent(p, Bundle::new))).toList();
  }
  private static Stream<IconAssociation> associations(String e, List<Bundle> claiming, Function<String,Stream<Bundle>> chosen, Function<Path,Bundle> read){
    var opening= opening(e);
    var offered= Stream.concat(opening.stream(), types(e)).distinct().map(t -> Map.entry(t, handlers.apply(t))).toList();
    var icons= offered.stream().collect(Collectors.toMap(Map.Entry::getKey, o -> new AbstractIcon(o.getKey().type())));
    var holders= holder.apply(e).stream().map(read).toList();
    var others= inOrder(offered.stream().map(o -> Map.entry(read.apply(o.getKey().bundle()).family(), Stream.concat(chosen.apply(Util.lower(o.getKey().type())), o.getValue().stream().flatMap(i -> claiming.stream().filter(b -> b.name().equals(i)))).toList())).toList());
    var opens= !holders.isEmpty() || offered.stream().limit(opening.size()).anyMatch(o -> !o.getValue().isEmpty());
    var kept= Stream.of(holders.stream(), others, chosen.apply("."+e)).flatMap(b -> b).filter(_ -> opens).distinct().flatMap(b -> {
      var type= offered.stream().filter(o -> o.getValue().contains(b.name())).findFirst().map(Map.Entry::getKey).orElse(opening.getFirst());
      return b.family().map(f -> new IconAssociation(f, e, b.program(), icons.get(type), read.apply(type.bundle()).family().orElse(f))).stream();
    }).distinct().toList();
    var owners= Stream.concat(opening.stream().flatMap(t -> read.apply(t.bundle()).family().stream()), kept.stream().map(IconAssociation::owner)).distinct();
    return Stream.concat(kept.stream(), owners.filter(o -> kept.stream().noneMatch(k -> k.familyId().equals(o))).map(o -> new IconAssociation(o, e, Optional.empty(), icons.get(opening.getFirst()), o)));
  }
  private static Stream<Bundle> inOrder(List<Map.Entry<Optional<FamilyId>,List<Bundle>>> openers){
    var all= openers.stream().flatMap(o -> o.getValue().stream()).toList();
    if (all.isEmpty()){ return Stream.of(); }
    var first= all.getFirst().family();
    var next= openers.stream().filter(o -> !o.getKey().equals(first)).map(o -> Map.entry(o.getKey(), o.getValue().stream().filter(b -> !b.family().equals(first)).toList())).toList();
    return Stream.of(all.stream().filter(b -> b.family().equals(first)), inOrder(next), all.stream()).flatMap(b -> b);
  }
  public List<Shown> inEffect(FamilyId f){
    var opened= new HashMap<Path,List<Shown>>();
    return bundles(f, Stream.of()).stream().flatMap(b -> b.shown().stream()).filter(s -> {
      var holders= holder.apply(s.extension());
      return !holders.isEmpty() && holders.stream().allMatch(p -> opened.computeIfAbsent(p, MacAssociations::opened).contains(s));
    }).toList();
  }
  private static List<Shown> opened(Path bundle){ return launched(bundle).isEmpty() || codesign(List.of("--verify", "--strict"), bundle) ? new Bundle(bundle).shown() : List.of(); }
  private static boolean codesign(List<String> options, Path bundle){
    var command= Stream.of(List.of("/usr/bin/codesign"), options, List.of(bundle.toString())).flatMap(List::stream).toList();
    return Util.ended(Util.of(new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD)::start)) == 0;
  }
  private static List<String> names(Collection<Objective> objectives){ return objectives.stream().map(o -> o.extension().name()).toList(); }
  private static Map<Path,List<Objective>> slots(FamilyId f, Map<Objective,List<byte[]>> icons){ return icons.keySet().stream().collect(Collectors.groupingBy(o -> slot(f, o.program()), LinkedHashMap::new, Collectors.toList())); }
  private static Collection<List<Objective>> alike(Map<Objective,List<byte[]>> icons){ return icons.keySet().stream().collect(Collectors.groupingBy(o -> List.of(o.program(), iconName(icons.get(o).getFirst())))).values(); }
  private static String iconName(byte[] icon){ return Util.hash(icon)+".icns"; }
  private static boolean spills(String type, List<Objective> alike){ return !names(alike).containsAll(extensionsOf(type)); }
  private static Stream<SystemType> connected(Objective o, List<Objective> alike){
    var types= Stream.of(fileTypes, folderTypes).map(t -> t.apply(o.extension().name())).filter(ts -> ts.stream().limit(1).anyMatch(t -> spills(t.type(), alike)));
    return types.flatMap(List::stream).filter(t -> spills(t.type(), alike));
  }
  private static boolean takeable(Path bundle){ return typed(parsed(Util.content(plist(bundle))), "CFDictionaryGetTypeID") && !developer.test(bundle); }
  private static Stream<Path> copies(Path bundle){ return Stream.concat(Stream.of(bundle), new Bundle(bundle).family().stream().flatMap(f -> apps.apply(f).stream())).distinct(); }
  private static Map<Path,Set<String>> taken(Collection<List<Objective>> alike){
    return alike.stream().flatMap(os -> os.stream().flatMap(o -> connected(o, os).flatMap(t -> copies(t.bundle())).map(p -> Map.entry(p, o.extension().name())))).collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toSet())));
  }
  private static Change sealed(List<Bundle> bundles, Predicate<String> which){
    var sealed= bundles.stream().filter(b -> developer.test(b.path())).toList();
    return new Change(sealed.stream().map(b -> plist(b.path())).toList(), sealed.stream().flatMap(Bundle::extensions).filter(which).distinct().toList(), () -> {});
  }
  private static Change change(Stream<Stream<Path>> notWritable, Stream<String> blocked, Runnable commit){
    var settings= Stream.of(settings()).filter(p -> !shaped(storedHandlers()) || !Util.changeable(p));
    return new Change(Stream.concat(notWritable.flatMap(p -> p), settings).distinct().toList(), blocked.distinct().toList(), commit);
  }
  private static Stream<Path> locked(Bundle b){
    var contents= b.path().resolve("Contents");
    var changed= Stream.of(Stream.of(contents, plist(b.path()), executable.apply(b).javaPath()), Util.tree(contents.resolve("_CodeSignature")).stream(), Stream.of(contents.resolve("Resources")).filter(_ -> b.inFolder())).flatMap(p -> p);
    var unsigned= Stream.of(plist(b.path())).filter(p -> !Files.isReadable(p) || !codesign(Util.push(signing, List.of("--detached", "/dev/null")), b.path()));
    return Stream.concat(changed.filter(p -> Files.exists(p) && !Util.changeable(p)), unsigned);
  }
  private static Stream<Path> undeletable(Path dir){ return Stream.concat(Stream.of(support(), dir.getParent()), Util.tree(dir).stream()).filter(p -> !Util.changeable(p) || Files.isDirectory(p) && !Files.isReadable(p)); }
  private static Stream<Path> locked(Bundle b, Predicate<String> gone){ return b.leaves(gone) ? undeletable(b.path().getParent()) : locked(b); }
  private static Stream<Bundle> leaving(List<Bundle> bundles, Set<Path> slots, Predicate<String> gone){ return bundles.stream().filter(b -> b.inFolder() && !slots.contains(b.path().getParent()) && b.touched(gone)); }
  public Change toSet(FamilyId f, Map<Objective,List<byte[]>> icons){
    Predicate<String> set= names(icons.keySet())::contains;
    var bundles= bundles(f, Stream.of()).stream().filter(b -> b.touched(_ -> true)).toList();
    var sealed= sealed(bundles, set);
    if (!sealed.able()){ return sealed; }
    var slots= slots(f, icons);
    var folder= Stream.of(own(f)).filter(p -> !Util.changeable(p) || p.getFileName().toString().length() > 255 || Util.bytes(p.resolve("0123456789abcdef/0123456789abcdef.app")).length > bundleMax);
    var rewritten= slots.keySet().stream().flatMap(s -> Util.tree(s).stream()).filter(p -> !Files.isReadable(p) || !Util.changeable(p));
    var left= leaving(bundles, slots.keySet(), set).flatMap(b -> locked(b, set));
    var taken= taken(alike(icons));
    var edited= Stream.concat(bundles.stream().filter(b -> !b.inFolder()), taken.keySet().stream().filter(MacAssociations::takeable).map(Bundle::new)).flatMap(MacAssociations::locked);
    var fixed= taken.keySet().stream().filter(p -> !takeable(p)).flatMap(p -> taken.get(p).stream()).sorted();
    return change(Stream.of(closed(f), folder, rewritten, left, edited), fixed, () -> commit(f, icons, slots, taken));
  }
  private static void commit(FamilyId f, Map<Objective,List<byte[]>> icons, Map<Path,List<Objective>> slots, Map<Path,Set<String>> taken){
    Predicate<String> set= names(icons.keySet())::contains;
    var types= new HashMap<Objective,List<String>>();
    alike(icons).forEach(os -> os.forEach(o -> types.put(o, types(f, o, os))));
    taken.forEach((p, gone) -> edited(new Bundle(p), gone::contains));
    leaving(bundles(f, Stream.of()), slots.keySet(), set).forEach(b -> edited(b, set));
    var made= slots.entrySet().stream().map(s -> made(f, s.getKey(), s.getValue(), o -> icons.get(o).getFirst(), types, set)).toList();
    var chosen= slots.entrySet().stream().flatMap(s -> s.getValue().stream().flatMap(o -> types.get(o).stream()).map(t -> Map.of("LSHandlerContentType", t, "LSHandlerRoleAll", identifier(f, s.getKey())))).toList();
    choose(f, _ -> false, chosen);
    reloaded(f);
    if (made.stream().anyMatch(p -> register.applyAsInt(p) != 0)){ throw new Error("Broken Environment"); }
    refresh.run();
  }
  public Change toRelease(FamilyId f, Predicate<String> gone, boolean everything){
    var stored= bundles(f, declared.get().stream().map(SystemType::bundle));
    var touched= stored.stream().filter(b -> b.touched(gone)).toList();
    var sealed= sealed(touched, gone);
    if (!sealed.able()){ return sealed; }
    var folder= Stream.of(own(f)).filter(p -> everything && Files.exists(p)).toList();
    var choices= elements(storedHandlers()).toList();
    var blocked= Util.push(shared(f, touched, choices, gone), conforming(f, stored, choices, gone));
    var settled= touched.isEmpty() && folder.isEmpty() && closed(f).findAny().isEmpty() && blocked.isEmpty() && choices.stream().allMatch(staying(f, gone));
    if (settled && !(everything && recorded.get().stream().anyMatch(p -> lost(f, p)))){ return new Change(List.of(), List.of(), () -> {}); }
    var edited= touched.stream().filter(b -> !everything || !b.inFolder()).toList();
    return change(Stream.of(closed(f), folder.stream().flatMap(MacAssociations::undeletable), edited.stream().flatMap(b -> locked(b, gone))), blocked.stream(), () -> released(f, edited, gone, everything));
  }
  private static void released(FamilyId f, List<Bundle> edited, Predicate<String> gone, boolean everything){
    edited.forEach(b -> edited(b, gone));
    if (everything){ Util.entries(own(f)).forEach(slot -> removed(f, slot)); }
    if (everything || inside(f).findAny().isEmpty()){ Util.rmTree(own(f)); }
    choose(f, gone, List.of());
    reloaded(f);
    refresh.run();
  }
  private static List<String> conforming(FamilyId f, List<Bundle> stored, List<MemorySegment> choices, Predicate<String> gone){
    if (stored.stream().flatMap(Bundle::types).noneMatch(t -> extensionsOf(t).isEmpty())){ return List.of(); }
    var chosen= choices.stream().filter(h -> roles(h).contains(Util.lower(f.name()))).flatMap(MacAssociations::chosenExtensions);
    var named= Stream.concat(stored.stream().flatMap(Bundle::extensions), chosen).toList();
    var families= new HashMap<Path,Optional<FamilyId>>();
    var others= declared.get().stream().flatMap(t -> extensionsOf(t.type()).stream()).distinct().filter(e -> gone.test(e) && !named.contains(e));
    return others.filter(e -> holder.apply(e).stream().anyMatch(p -> families.computeIfAbsent(p, q -> new Bundle(q).family()).equals(Optional.of(f)))).toList();
  }
  private static List<String> shared(FamilyId f, List<Bundle> touched, List<MemorySegment> choices, Predicate<String> gone){
    var chosen= choices.stream().filter(h -> roles(h).contains(Util.lower(f.name()))).map(MacAssociations::type);
    var types= Stream.concat(touched.stream().flatMap(Bundle::types), chosen).filter(t -> touched.stream().noneMatch(b -> b.own().containsKey(t)));
    return types.map(MacAssociations::extensionsOf).filter(es -> !es.stream().allMatch(gone)).flatMap(List::stream).filter(gone).distinct().toList();
  }
  private static List<String> types(FamilyId f, Objective o, List<Objective> alike){
    var e= o.extension().name();
    var folders= folderTypes.apply(e).stream().map(SystemType::type).toList();
    var own= Stream.of(own(f, e), own(f, e)+"-folder").limit(folders.isEmpty() ? 1 : 2);
    return Stream.of(own, fileTypes.apply(e).stream().map(SystemType::type), folders.stream()).flatMap(t -> t).distinct().filter(t -> !spills(t, alike)).toList();
  }
  private static String identifier(FamilyId f, Path slot){ return id(f)+"."+slot.getFileName(); }
  private static Path made(FamilyId f, Path slot, List<Objective> objectives, Function<Objective,byte[]> icon, Map<Objective,List<String>> types, Predicate<String> set){
    var program= objectives.getFirst().program();
    var old= bundlesIn(slot).findFirst().orElse(slot);
    var info= without(old, set);
    var images= new HashMap<String,byte[]>();
    icons(old).forEach(p -> images.put(p.getFileName().toString(), Util.content(p)));
    objectives.forEach(o -> images.put(iconName(icon.apply(o)), icon.apply(o)));
    Util.rmTree(slot);
    var bundle= named(slot, program.bytes());
    images.forEach((n, i) -> Util.write(bundle.resolve("Contents/Resources").resolve(n), i));
    launching(bundle, program);
    var claimed= objectives.stream().flatMap(o -> types.get(o).stream().map(t -> document(t, iconName(icon.apply(o)), t.startsWith(own(f, o.extension().name())) ? "Owner" : "Alternate")));
    var owned= objectives.stream().flatMap(o -> types.get(o).stream().filter(t -> t.startsWith(own(f, o.extension().name()))).map(t -> declaration(t, iconName(icon.apply(o)), o.extension().name())));
    Map.of("CFBundleExecutable", "droplet", "CFBundleIdentifier", identifier(f, slot), "CFBundlePackageType", "APPL", "CFBundleVersion", "1", "LSUIElement", global("kCFBooleanTrue"),
      documents, Stream.concat(claimed, elements(value(info, documents))).toList(), declarations.getFirst(), Stream.concat(owned, elements(value(info, declarations.getFirst()))).toList()).forEach((k, v) -> call("CFDictionarySetValue", null, info, cf(k), cf(v)));
    usedIcons(bundle, info);
    signed(bundle, info);
    return bundle;
  }
  private static Stream<Path> icons(Path bundle){ return Util.entries(bundle.resolve("Contents/Resources")).stream().filter(p -> p.toString().endsWith(".icns")); }
  private static void usedIcons(Path bundle, MemorySegment info){
    var used= elements(value(info, documents)).flatMap(d -> strings(value(d, "CFBundleTypeIconFile"))).toList();
    icons(bundle).filter(p -> !used.contains(p.getFileName().toString())).forEach(Util::rmTree);
    Stream.concat(strings(value(info, "CFBundleIconFile")).filter(used::contains), used.stream()).limit(1).forEach(n -> call("CFDictionarySetValue", null, info, cf("CFBundleIconFile"), cf(n)));
  }
  private static Object document(String type, String icon, String rank){ return Map.of("CFBundleTypeRole", "Viewer", "CFBundleTypeIconFile", icon, "LSHandlerRank", rank, "LSItemContentTypes", List.of(type)); }
  private static Object declaration(String type, String icon, String ext){
    return Map.of("UTTypeIdentifier", type, "UTTypeIconFile", icon, "UTTypeConformsTo", List.of(type.endsWith("-folder") ? "com.apple.package" : "public.data"), "UTTypeTagSpecification", Map.of("public.filename-extension", List.of(ext)));
  }
  private static Path named(Path slot, byte[] program){
    var name= Arrays.copyOfRange(program, Util.lastIndexOf(program, (byte)'/') + 1, program.length);
    var wanted= Util.path(Util.joined(List.of(Util.bytes(slot), Util.utf8("/"), name, Util.utf8(".app")))).filter(p -> name.length > 0 && Util.bytes(p).length <= bundleMax);
    try{ if (wanted.isPresent()){ return Files.createDirectories(wanted.get()); } }
    catch (IOException _){}
    return Util.of(() -> Files.createDirectories(slot.resolve(Util.hash(program)+".app")));
  }
  private static void launching(Path bundle, FilePath program){
    var start= bundle.resolve("Contents/Resources/start");
    Util.write(start, Util.launcher(program, launched));
    Util.ofV(() -> Files.setPosixFilePermissions(start, PosixFilePermissions.fromString("rwx------")));
    var made= bundle.resolve("Contents/droplet.app");
    Util.req(List.of("/usr/bin/osacompile", "-o", made.toString(), "-e", droplet));
    Stream.of("MacOS/droplet", "Resources/Scripts/main.scpt", "Resources/droplet.rsrc").forEach(p -> moved(made.resolve("Contents").resolve(p), bundle.resolve("Contents").resolve(p)));
    Util.rmTree(made);
  }
  private static void moved(Path from, Path to){ Util.ofV(() -> Files.move(from, Files.createDirectories(to.getParent()).resolve(to.getFileName()))); }
  private static void edited(Bundle b, Predicate<String> gone){
    if (b.leaves(gone)){ removed(b.family().orElseThrow(), b.path().getParent()); return; }
    var info= without(b.path(), gone);
    if (b.inFolder()){ usedIcons(b.path(), info); }
    signed(b.path(), info);
  }
  private static void removed(FamilyId f, Path slot){
    forget.accept(identifier(f, slot));
    Util.rmTree(slot);
  }
  private static MemorySegment without(Path bundle, Predicate<String> gone){
    var stored= parsed(Util.content(plist(bundle)));
    var info= typed(stored, "CFDictionaryGetTypeID") ? stored : cf(Map.of());
    var b= new Bundle(bundle, info);
    keep(info, documents, d -> !allGone(b.extensions(d), gone));
    b.documents().forEach(d -> {
      keep(d, "CFBundleTypeExtensions", e -> strings(e).map(Util::lower).noneMatch(gone));
      keep(d, "LSItemContentTypes", t -> !allGone(strings(t).flatMap(n -> b.extensions(n).stream()), gone));
    });
    declarations.forEach(k -> keep(info, k, d -> !allGone(extensionsOf(d).stream(), gone)));
    declarations.stream().flatMap(k -> elements(value(info, k))).forEach(d -> keep(value(d, "UTTypeTagSpecification"), "public.filename-extension", e -> strings(e).map(Util::lower).noneMatch(gone)));
    return info;
  }
  private static boolean allGone(Stream<String> extensions, Predicate<String> gone){
    var all= extensions.toList();
    return !all.isEmpty() && all.stream().allMatch(gone);
  }
  private static void keep(MemorySegment dict, String key, Predicate<MemorySegment> kept){
    var old= value(dict, key);
    if (!old.equals(MemorySegment.NULL)){ call("CFDictionarySetValue", null, dict, cf(key), cf(elements(old).filter(kept).toList())); }
  }
  private static void signed(Path bundle, MemorySegment info){
    Util.write(plist(bundle), bytes(ptr("CFPropertyListCreateData", MemorySegment.NULL, info, 200L, 0L, MemorySegment.NULL)));
    if (!codesign(signing, bundle)){ throw new Error("Broken Environment"); }
  }
  private static Path settings(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences").resolve(launchServices+".plist"); }
  private static byte[] exported(){ return Util.req(List.of("/usr/bin/defaults", "export", launchServices, "-")); }
  private static MemorySegment storedHandlers(){
    var start= Instant.now();
    var recent= chosenAt.get().stream().filter(t -> start.minusSeconds(20).getEpochSecond() < t).map(t -> t - Instant.parse("2001-01-01T00:00:00Z").getEpochSecond()).toList();
    awaited(20, () -> seconds("LSHandlerModificationDate</key>\\s*<integer>", exported()).containsAll(recent));
    return value(parsed(exported()), "LSHandlers");
  }
  private static List<Long> seconds(String before, byte[] text){ return Pattern.compile(before+"([0-9]+)").matcher(new String(text, StandardCharsets.UTF_8)).results().map(m -> Long.parseLong(m.group(1))).toList(); }
  private static boolean shaped(MemorySegment handlers){ return handlers.equals(MemorySegment.NULL) || typed(handlers, "CFArrayGetTypeID"); }
  private static String type(MemorySegment handler){ return strings(value(handler, "LSHandlerContentType")).findFirst().map(Util::lower).orElse(""); }
  private static List<String> roles(MemorySegment handler){ return Stream.of("LSHandlerRoleAll", "LSHandlerRoleViewer", "LSHandlerRoleEditor", "LSHandlerRoleShell").flatMap(k -> strings(value(handler, k))).map(Util::lower).distinct().toList(); }
  private static Stream<String> tagged(MemorySegment handler){ return strings(value(handler, "LSHandlerContentTagClass")).filter("public.filename-extension"::equals).flatMap(_ -> strings(value(handler, "LSHandlerContentTag"))).map(Util::lower); }
  private static Stream<String> chosenExtensions(MemorySegment handler){
    return Stream.concat(tagged(handler), extensionsOf(type(handler)).stream());
  }
  private static Predicate<MemorySegment> staying(FamilyId f, Predicate<String> gone){
    var own= id(f)+".";
    var claimed= inside(f).map(Bundle::new).flatMap(b -> b.types().flatMap(t -> Stream.of(List.of(t), List.of(t, b.name())))).collect(Collectors.toSet());
    return h -> {
      var roles= roles(h).stream().filter(r -> r.startsWith(own)).toList();
      if (!roles.isEmpty() || type(h).startsWith(own)){ return claimed.contains(Util.push(List.of(type(h)), roles)); }
      return !roles(h).contains(Util.lower(f.name())) || !allGone(chosenExtensions(h), gone);
    };
  }
  private static void choose(FamilyId f, Predicate<String> gone, List<Map<String,String>> chosen){
    var all= elements(storedHandlers()).toList();
    var again= chosen.stream().map(c -> c.values().stream().map(Util::lower).collect(Collectors.toSet())).toList();
    var kept= all.stream().filter(staying(f, gone)).filter(h -> !again.contains(Set.copyOf(Util.push(List.of(type(h)), roles(h))))).toList();
    if (chosen.isEmpty() && kept.size() == all.size()){ return; }
    if (!store(launchServices, "LSHandlers", cf(Stream.concat(kept.stream(), chosen.stream()).toList()))){ throw new Error("Broken Environment"); }
  }
  private static boolean store(String app, String key, MemorySegment value){
    call("CFPreferencesSetAppValue", null, cf(key), value, cf(app));
    return call("CFPreferencesAppSynchronize", ValueLayout.JAVA_BOOLEAN, cf(app));
  }
  private static boolean lost(FamilyId f, Path recorded){ return recorded.startsWith(own(f)) && !Files.exists(recorded); }
  private static void reloaded(FamilyId f){
    var before= recorded.get();
    reload.run();
    var after= recorded.get();
    var changed= Stream.concat(before.stream(), inside(f)).filter(p -> Files.exists(p) && (!after.contains(p) || changed(p)));
    var gone= after.stream().filter(p -> lost(f, p) || !before.contains(p) && !Files.exists(p));
    Stream.concat(changed, gone).distinct().toList().forEach(register::applyAsInt);
  }
  private static boolean changed(Path bundle){ return Files.exists(plist(bundle)) && Util.of(() -> Files.getLastModifiedTime(plist(bundle))).toInstant().isAfter(Instant.now().minusSeconds(20)); }
  static List<Path> recordedIn(byte[] dump){
    var res= Pattern.compile("(?ms)^path: *(.*?)\\n-{80}$").matcher(new String(dump, StandardCharsets.UTF_8)).results().map(r -> Path.of(r.group(1))).toList();
    if (res.isEmpty()){ throw new Error("Broken Environment"); }
    return res;
  }
  static Stream<ProcessHandle> running(String program){ return Util.mine(i -> i.command().equals(Optional.of(program))); }
  private static void ended(String program){
    var old= running(program).toList();
    old.forEach(ProcessHandle::destroy);
    awaited(20, () -> old.stream().noneMatch(ProcessHandle::isAlive));
  }
  private static boolean awaited(int seconds, BooleanSupplier done){
    var end= Instant.now().plusSeconds(seconds);
    while (!done.getAsBoolean()){
      if (Instant.now().isAfter(end)){ return false; }
      LockSupport.parkNanos(10_000_000L);
    }
    return true;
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
  @SuppressWarnings("restricted")
  static MemorySegment ptr(String name, Object... args){
    MemorySegment res= call(name, ValueLayout.ADDRESS, args);
    return res.equals(MemorySegment.NULL) || !(name.contains("Create") || name.contains("Copy")) ? res : res.reinterpret(scope, cf -> call("CFRelease", null, cf));
  }
  private static MemorySegment symbol(String name){ return Native.lib.find(name).orElseThrow(); }
  private static boolean typed(MemorySegment cf, String typeId){ return !cf.equals(MemorySegment.NULL) && (long)call("CFGetTypeID", ValueLayout.JAVA_LONG, cf) == (long)call(typeId, ValueLayout.JAVA_LONG); }
  private static MemorySegment cf(Object value){
    return switch (value){
      case String s -> ptr("CFStringCreateWithCString", MemorySegment.NULL, scope.allocateFrom(s), 0x08000100);
      case List<?> l -> filled(ptr("CFArrayCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeArrayCallBacks")), a -> l.forEach(e -> call("CFArrayAppendValue", null, a, cf(e))));
      case Map<?,?> m -> filled(ptr("CFDictionaryCreateMutable", MemorySegment.NULL, 0L, symbol("kCFTypeDictionaryKeyCallBacks"), symbol("kCFTypeDictionaryValueCallBacks")), d -> m.forEach((k, v) -> call("CFDictionarySetValue", null, d, cf(k), cf(v))));
      default -> (MemorySegment)value;
    };
  }
  private static MemorySegment filled(MemorySegment res, Consumer<MemorySegment> fill){ fill.accept(res); return res; }
  private static MemorySegment value(MemorySegment dict, String key){ return typed(dict, "CFDictionaryGetTypeID") ? ptr("CFDictionaryGetValue", dict, cf(key)) : MemorySegment.NULL; }
  private static Stream<MemorySegment> elements(MemorySegment value){
    if (!typed(value, "CFArrayGetTypeID")){ return Stream.of(value).filter(v -> !v.equals(MemorySegment.NULL)); }
    return LongStream.range(0, call("CFArrayGetCount", ValueLayout.JAVA_LONG, value)).mapToObj(i -> ptr("CFArrayGetValueAtIndex", value, i));
  }
  private static Stream<String> strings(MemorySegment value){ return elements(value).filter(v -> typed(v, "CFStringGetTypeID")).map(MacAssociations::text).filter(t -> t.indexOf(0) < 0); }
  private static String text(MemorySegment cf){ return Util.windowsString(bytes(ptr("CFStringCreateExternalRepresentation", MemorySegment.NULL, cf, 0x14000100, 0))); }
  private static byte[] bytes(MemorySegment data){ return ptr("CFDataGetBytePtr", data).reinterpret(call("CFDataGetLength", ValueLayout.JAVA_LONG, data)).toArray(ValueLayout.JAVA_BYTE); }
  private static MemorySegment parsed(byte[] bytes){
    return ptr("CFPropertyListCreateWithData", MemorySegment.NULL, ptr("CFDataCreate", MemorySegment.NULL, scope.allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length), 1L, MemorySegment.NULL, MemorySegment.NULL);
  }
  static Path path(MemorySegment url){
    var buffer= scope.allocate(4096);
    boolean located= call("CFURLGetFileSystemRepresentation", ValueLayout.JAVA_BOOLEAN, url, true, buffer, 4096L);
    assert located;
    return Path.of(buffer.getString(0));
  }
  private static MemorySegment global(String name){ return symbol(name).reinterpret(ValueLayout.ADDRESS.byteSize()).get(ValueLayout.ADDRESS, 0); }
  private static CompletableFuture<Boolean> iconsCleared;
  private static void iconsReplied(MemorySegment block, boolean ok, MemorySegment error){ iconsCleared.complete(ok); }
  private static MemorySegment sent(MemorySegment to, String selector){ return ptr("objc_msgSend", to, ptr("sel_registerName", scope.allocateFrom(selector))); }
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
    Util.until(iconsCleared::isDone);
    if (!iconsCleared.join()){ throw new Error("Broken Environment"); }
  }
  private static void refreshNatively(){
    iconsClearedNatively();
    running(finder).forEach(p -> Util.of(() -> new ProcessBuilder("/bin/sh", "-c", restart, "sh", finder, ""+p.pid()).start().getInputStream().readAllBytes()));
  }
  private static boolean recognized(String e){ return !e.isEmpty() && !e.equals("*") && text(sent(cf("x."+e), "pathExtension")).equals(e); }
  private static boolean developerNatively(Path bundle){
    var p= Util.of(new ProcessBuilder("/usr/bin/codesign", "-dv", "--verbose=2", bundle.toString()).redirectErrorStream(true)::start);
    return new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8).lines().anyMatch(l -> l.startsWith("Authority="));
  }
  private static MemorySegment preferred(String ext, MemorySegment conforming){ return ptr("UTTypeCreatePreferredIdentifierForTag", cf("public.filename-extension"), cf(ext), conforming); }
  private static List<SystemType> declared(String ext, String conforming){
    var all= elements(ptr("UTTypeCreateAllIdentifiersForTag", cf("public.filename-extension"), cf(ext), cf(conforming)));
    return Stream.concat(Stream.of(preferred(ext, cf(conforming))), all).map(MacAssociations::systemType).filter(t -> !t.type().startsWith("dyn.")).distinct().toList();
  }
  private static SystemType systemType(MemorySegment type){
    var url= ptr("UTTypeCopyDeclaringBundleURL", type);
    return new SystemType(text(type), url.equals(MemorySegment.NULL) ? Path.of("/") : path(url));
  }
  private static int registerNatively(Path bundle){
    return Files.exists(bundle) ? call("LSRegisterURL", ValueLayout.JAVA_INT, url(bundle), true) : call("_LSUnregisterURL", ValueLayout.JAVA_INT, url(bundle));
  }
  static MemorySegment url(Path bundle){
    var bytes= Util.bytes(bundle);
    return ptr("CFURLCreateFromFileSystemRepresentation", MemorySegment.NULL, scope.allocateFrom(ValueLayout.JAVA_BYTE, bytes), (long)bytes.length, true);
  }
  private static List<Path> holderNatively(String ext){ return opening(ext).stream().flatMap(t -> openers(t).filter(p -> !byOtherExtension(p, t.type(), ext)).limit(1)).distinct().toList(); }
  private static Stream<Path> openers(SystemType type){
    var first= Stream.of(ptr("LSCopyDefaultApplicationURLForContentType", cf(type.type()), 14, MemorySegment.NULL)).filter(u -> !u.equals(MemorySegment.NULL)).map(MacAssociations::path);
    return Stream.concat(first, handlers.apply(type).stream().flatMap(i -> apps.apply(new FamilyId(i)).stream()));
  }
  private static boolean byOtherExtension(Path bundle, String type, String ext){
    var others= tags.apply(type).stream().filter(e -> !e.equals(ext)).toList();
    if (others.isEmpty() || type.equals("public.html")){ return false; }
    var claimed= new Bundle(bundle).documents().toList();
    var exts= claimed.stream().flatMap(d -> strings(value(d, "CFBundleTypeExtensions"))).map(Util::lower).toList();
    return !exts.contains(ext) && exts.stream().anyMatch(others::contains) && claimed.stream().flatMap(d -> strings(value(d, "LSItemContentTypes"))).noneMatch(t -> call("UTTypeConformsTo", ValueLayout.JAVA_BOOLEAN, cf(type), cf(t)));
  }
}

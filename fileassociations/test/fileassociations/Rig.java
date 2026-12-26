package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import fileassociations.MacAssociations.Bundle;
import fileassociations.MacAssociations.SystemType;

final class Rig implements AutoCloseable{
  static void reindexed(Path dir){
    var res= new java.util.TreeMap<String,List<String>>();
    var group= Pattern.compile("(?s).*?^\\s*\\[Desktop Entry\\]\\s*?\n(.*?)(?=^\\s*\\[|\\z).*", Pattern.MULTILINE);
    BiFunction<Path,String,Optional<String>> last= (p, key) -> Util.join(Util.lines(p), "\n", "\n").transform(group::matcher).results().flatMap(g -> g.group(1).lines()).map(String::strip).filter(l -> l.matches(key+"\\s*=.*")).reduce((_, l) -> l).map(l -> l.substring(l.indexOf('=') + 1).strip());
    var shown= LinuxData.desktopFiles(dir).sorted().filter(p -> !last.apply(p, "Hidden").equals(Optional.of("true")));
    shown.forEach(p -> last.apply(p, "MimeType").stream().flatMap(v -> Stream.of(v.split(";"))).filter(t -> !t.isEmpty()).distinct().forEach(t -> res.computeIfAbsent(t, _ -> new java.util.ArrayList<>()).add(LinuxData.idOf(dir, p))));
    var index= dir.resolve("mimeinfo.cache");
    if (Files.exists(index) && !Files.isWritable(index)){ return; }
    if (res.isEmpty()){ Util.ofV(() -> Files.deleteIfExists(index)); return; }
    Util.write(index, LinuxData.latin(LinuxData.indexText(res)));
  }
  static boolean isMac(){ return Util.lower(System.getProperty("os.name")).contains("mac"); }
  static final FamilyId familyId= FileAssociations.familyId("fassoctest");
  static final FamilyId otherFamilyId= FileAssociations.familyId("fassocother");
  static final FamilyId thirdFamilyId= FileAssociations.familyId("fassocthird");
  static final Extension one= new Extension("fassocone");
  static final Extension two= new Extension("fassoctwo");
  static final Extension three= new Extension("fassocthree");
  static final List<Extension> extensions= List.of(one, two, three);
  static final List<String> windowsNames= List.of("fassoc++", "fassoc~", "fassoc-tef", "fassoc_crash", "fassoc\u00e9", "fassoc&;'%b");
  static final String hkcu= "HKEY_CURRENT_USER\\Software\\";
  static final String fileExts= hkcu+"Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  static final String toasts= hkcu+"Microsoft\\Windows\\CurrentVersion\\ApplicationAssociationToasts";
  final Path root;
  final List<List<Objective>> asked= new ArrayList<>();
  final List<List<String>> started= new ArrayList<>();
  final List<String> refreshed= new ArrayList<>();
  final List<Path> registered= new ArrayList<>();
  final List<String> forgotten= new ArrayList<>();
  final Set<Path> known= new HashSet<>();
  final Map<String,SystemType> systemTypes= new HashMap<>();
  final Map<String,SystemType> folderTypes= new HashMap<>();
  final Map<String,List<String>> tags= new HashMap<>();
  final Map<String,Path> holders= new HashMap<>();
  final Map<String,String> variables= new HashMap<>();
  boolean indexed= true;
  final List<String> ran= new ArrayList<>();
  private final Supplier<Optional<Map<String,String>>> opener= FileAssociations.opener;
  private final Consumer<List<String>> start= LinuxAssociations.start;
  private final Consumer<List<String>> run= LinuxAssociations.run;
  private final Runnable notifyShell= WindowsAssociations.notifyShell;
  private final String machineClasses= WindowsAssociations.machineClasses;
  private final Consumer<String> window= WindowsAssociations.window;
  private final Consumer<String> settle= WindowsAssociations.settle;
  final List<String> windows= new ArrayList<>();
  static final String machine= hkcu+"fassocmachine\\Classes\\";
  private final String userHome= System.getProperty("user.home");
  private final Function<String,List<SystemType>> macFileTypes= MacAssociations.fileTypes;
  private final Function<String,List<SystemType>> macFolderTypes= MacAssociations.folderTypes;
  private final Supplier<List<Long>> macChosenAt= MacAssociations.chosenAt;
  private final Function<String,List<String>> macTags= MacAssociations.tags;
  private final ToIntFunction<Path> macRegister= MacAssociations.register;
  private final Function<String,List<Path>> macHolder= MacAssociations.holder;
  private final Runnable reload= MacAssociations.reload;
  private final Consumer<String> forget= MacAssociations.forget;
  private final Runnable macRefresh= MacAssociations.refresh;
  private final Supplier<List<SystemType>> macDeclared= MacAssociations.declared;
  private final Function<FamilyId,List<Path>> macApps= MacAssociations.apps;
  private final Function<SystemType,List<String>> macHandlers= MacAssociations.handlers;
  private final Function<Bundle,FilePath> macExecutable= MacAssociations.executable;
  private final Predicate<Path> macDeveloper= MacAssociations.developer;
  private final Supplier<List<Path>> macRecorded= MacAssociations.recorded;
  final Map<FamilyId,Path> apps= new HashMap<>();
  final List<Path> developer= new ArrayList<>();
  private final String launchServices= MacAssociations.launchServices;
  Rig(Path root){
    this.root = Util.of(root::toRealPath);
    if (Util.isWindows()){ cleanWindows(); WindowsAssociations.notifyShell = () -> refreshed.add("SHChangeNotify"); WindowsAssociations.machineClasses = machine; return; }
    if (Rig.isMac()){
      System.setProperty("user.home", path("home"));
      Util.ofV(() -> Files.createDirectories(root.resolve("home/Library/Application Support")));
      Util.ofV(() -> Files.createDirectories(root.resolve("apps")));
      Util.ofV(() -> Files.createDirectories(choicesFile().getParent()));
      FileAssociations.opener = () -> Optional.of(Map.of());
      MacAssociations.fileTypes = e -> types(systemTypes, false).filter(t -> t.getKey().equals(e)).map(Map.Entry::getValue).distinct().toList();
      MacAssociations.folderTypes = e -> types(folderTypes, true).filter(t -> t.getKey().equals(e)).map(Map.Entry::getValue).distinct().toList();
      MacAssociations.declared = () -> Stream.concat(types(systemTypes, false), types(folderTypes, true)).map(Map.Entry::getValue).distinct().toList();
      MacAssociations.tags = t -> tags.getOrDefault(t, Stream.concat(types(systemTypes, false), types(folderTypes, true)).filter(e -> e.getValue().type().equalsIgnoreCase(t)).map(Map.Entry::getKey).distinct().toList());
      MacAssociations.chosenAt = List::of;
      MacAssociations.register = b -> { registered.add(b); known.remove(b); if (Files.exists(b) && !apps.containsValue(b)){ known.add(Util.of(b::toRealPath)); } return 0; };
      MacAssociations.holder = e -> Stream.concat(holder(e).stream(), Optional.ofNullable(folderTypes.get(e)).stream().flatMap(d -> holder(e, List.of(d.type(), MacAssociations.own(familyId, e)+"-folder")).stream())).distinct().toList();
      MacAssociations.reload = () -> {};
      MacAssociations.forget = forgotten::add;
      MacAssociations.refresh = () -> refreshed.add("Finder");
      MacAssociations.apps = f -> Stream.concat(sorted(apps.values()), sorted(known)).filter(b -> b.name().equals(Util.lower(f.name()))).map(Bundle::path).toList();
      MacAssociations.handlers = t -> Stream.concat(sorted(apps.values()), sorted(known)).filter(b -> b.types().anyMatch(Util.lower(t.type())::equals)).map(Bundle::name).distinct().toList();
      MacAssociations.executable = b -> apps.containsValue(b.path()) ? FileAssociations.path(program(app(b.path()))) : b.executable();
      MacAssociations.developer = b -> developer.contains(b) || !b.startsWith(this.root);
      MacAssociations.recorded = () -> Stream.concat(known.stream(), apps.values().stream()).distinct().toList();
      MacAssociations.launchServices = choicesFile().toString().replaceFirst("[.]plist$", "");
      return;
    }
    variables.putAll(Map.of("XDG_DATA_HOME", path("home"), "XDG_DATA_DIRS", path("sys"), "XDG_CONFIG_HOME", path("config"), "XDG_CONFIG_DIRS", path("etc"), "XDG_CURRENT_DESKTOP", "", "HOME", path("user")));
    FileAssociations.opener = () -> {
      if (indexed){ Stream.of("sys/applications", "home/applications").map(root::resolve).filter(d -> Files.isReadable(d) && Files.isWritable(d)).forEach(Rig::reindexed); }
      return Optional.of(new HashMap<>(variables));
    };
    LinuxAssociations.start = this::started;
    LinuxAssociations.run = this::ran;
    Util.ofV(() -> Files.createDirectories(this.root.resolve("home")));
    Util.write(this.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
    Util.write(this.root.resolve("sys/applications/viewer.desktop"), "[Desktop Entry]\nType=Application\nName=Viewer\nExec=viewer %f\nMimeType=text/x-fassocone;\n");
  }
  private String path(String name){ return new String(Util.bytes(root.resolve(name)), java.nio.charset.StandardCharsets.ISO_8859_1); }
  private void started(List<String> command){
    started.add(command);
    var script= LinuxAssociations.refreshScript;
    var pb= new ProcessBuilder("sh", "-c", script.substring(script.indexOf('\n') + 1, script.indexOf("\nqueue="))+"\nbare; :");
    pb.environment().putAll(Map.of("XDG_DATA_HOME", variables.get("XDG_DATA_HOME"), "HOME", variables.get("HOME")));
    Util.req(pb);
  }
  private void ran(List<String> command){
    ran.add(command.getFirst());
    if (!command.getFirst().startsWith("kbuildsycoca")){ Util.req(command); }
  }
  @Override public void close(){
    try{ fa(true).eradicateAll(familyId); fa(true).eradicateAll(otherFamilyId); }
    finally{ restore(); }
  }
  private void restore(){
    FileAssociations.opener = opener;
    if (Util.isWindows()){ cleanWindows(); WindowsAssociations.notifyShell = notifyShell; WindowsAssociations.machineClasses = machineClasses; WindowsAssociations.window = window; WindowsAssociations.settle = settle; return; }
    if (Rig.isMac()){
      System.setProperty("user.home", userHome);
      MacAssociations.fileTypes = macFileTypes;
      MacAssociations.folderTypes = macFolderTypes;
      MacAssociations.chosenAt = macChosenAt;
      MacAssociations.tags = macTags;
      MacAssociations.register = macRegister;
      MacAssociations.holder = macHolder;
      MacAssociations.reload = reload;
      MacAssociations.forget = forget;
      MacAssociations.refresh = macRefresh;
      MacAssociations.declared = macDeclared;
      MacAssociations.apps = macApps;
      MacAssociations.handlers = macHandlers;
      MacAssociations.executable = macExecutable;
      MacAssociations.developer = macDeveloper;
      MacAssociations.recorded = macRecorded;
      MacAssociations.launchServices = launchServices;
      return;
    }
    LinuxAssociations.start = start;
    LinuxAssociations.run = run;
  }
  static <T> T called(Supplier<T> body){ return FileAssociations.desk.call(FileAssociations.opener.get().orElseThrow(), body); }
  List<Kept> stored(FamilyId f){ return fa(true).associations().stream().filter(a -> a.familyId().equals(f) && a.program().isPresent()).map(Rig::kept).distinct().toList(); }
  static List<Kept> inEffect(FamilyId f){ return sorted(called(() -> FileAssociations.desk.inEffect(f)).stream().map(s -> new Kept(s.extension(), s.program())).toList()); }
  static List<Kept> sorted(List<Kept> kept){ return kept.stream().sorted(Comparator.comparing(Kept::extension)).toList(); }
  static List<Kept> kept(Objective... objectives){ return Stream.of(objectives).map(Kept::of).toList(); }
  List<Kept> given(FamilyId f){ return fa(true).associations().stream().filter(a -> a.familyId().equals(f)).map(Rig::kept).toList(); }
  static Kept kept(IconAssociation a){ return new Kept(a.extension().name(), a.program().orElseThrow()); }
  boolean shows(FamilyId f, Objective o){
    var icon= ByteBuffer.wrap(Util.joined(madeIcon(o)));
    return called(() -> FileAssociations.desk.inEffect(f)).stream().anyMatch(new Desk.Shown(o.extension().name(), o.program(), icon)::equals);
  }
  boolean associated(FamilyId f, Objective o){ return stored(f).contains(Kept.of(o)) && opener(o.extension()).equals(Optional.of(o.program().javaPath())) && shows(f, o); }
  FileAssociations fa(boolean answer){ return fa(objectives -> { asked.add(objectives); return answer; }); }
  FileAssociations fa(Predicate<List<Objective>> ask){
    return new FileAssociations(
      (f, objectives) -> new IllegalStateException("Refused "+f.name()+" "+extensions(objectives)),
      (f, notWritable, blocked) -> new IllegalStateException("NotAble "+f.name()+" "+notWritable+" "+blocked),
      (f, o) -> new IllegalStateException("ReservedExtension "+f.name()+" "+o.extension().name()),
      (f, o, wrong) -> new IllegalStateException("NoPicture "+f.name()+" "+o.picture().javaPath().getFileName()+" "+wrong),
      () -> new IllegalStateException("NoScreen"),
      () -> new IllegalStateException("NoOpener"),
      Rig::svg, ask);
  }
  static IntFunction<byte[]> drawn(Path picture){ return Images.drawn(Rig::svg, picture, wrong -> new IllegalStateException(wrong.name())); }
  static List<byte[]> madeIcon(Objective o){ return FileAssociations.desk.madeIcon(drawn(o.picture().javaPath())); }
  static String extensions(List<Objective> objectives){ return objectives.stream().map(o -> o.extension().name()).collect(Collectors.joining(",", "[", "]")); }
  static Optional<FileAssociations.Svg> svg(Path svg){
    var text= new String(Util.content(svg), java.nio.charset.StandardCharsets.ISO_8859_1);
    var box= Pattern.compile("viewBox=\"0 0 ([0-9]+) ([0-9]+)\"").matcher(text);
    if (!box.find() || !text.contains("fill=")){ return Optional.empty(); }
    var rgb= Integer.parseInt(text.replaceAll("(?s).*fill=\"#([0-9a-f]{6})\".*", "$1"), 16);
    return Optional.of(new FileAssociations.Svg(Double.parseDouble(box.group(1)), Double.parseDouble(box.group(2)), s -> png(rgb, s)));
  }
  static byte[] png(int rgb, int size){
    var img= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= img.createGraphics();
    g.setColor(new Color(rgb));
    g.fillRect(0, 0, size, size);
    g.dispose();
    var out= new ByteArrayOutputStream();
    Util.ofV(() -> ImageIO.write(img, "png", out));
    return out.toByteArray();
  }
  Path picture(int rgb){
    var file= root.resolve("pictures").resolve(Integer.toHexString(rgb)+".png");
    Util.write(file, png(rgb, 64));
    return file;
  }
  Path svg(int rgb){
    var file= root.resolve("pictures").resolve(Integer.toHexString(rgb)+".svg");
    Util.write(file, "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"><rect width=\"1\" height=\"1\" fill=\"#%06x\"/></svg>\n".formatted(rgb));
    return file;
  }
  Path program(String name){ return executable(root.resolve("programs").resolve(Util.isWindows() ? name+".exe" : name)); }
  Path raw(String relative){ return Path.of(URI.create(root.toUri()+relative)); }
  Path executable(Path file){
    Util.write(file, "#!/bin/sh\nprintf '[%s]\\n' \"$@\" >> '"+root.resolve("launched.log")+"'\n");
    if (!Util.isWindows()){ Util.ofV(() -> Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"))); }
    return file;
  }
  List<String> launched(Path entry, String file){
    var exec= Util.of(() -> Files.readAllLines(entry)).stream().filter(l -> l.startsWith("Exec=\"")).findFirst().orElseThrow();
    var command= exec.substring("Exec=\"".length(), exec.lastIndexOf('"')).replace("\\\\", "\\").replace("%%", "%").replaceAll("\\\\(.)", "$1");
    var p= Util.of(new ProcessBuilder(command, file)::start);
    assertEquals(0, p.onExit().join().exitValue());
    var log= root.resolve("launched.log");
    var res= Util.of(() -> Files.readAllLines(log));
    Util.ofV(() -> Files.delete(log));
    return res;
  }
  static void withReadOnly(Path p, Runnable body){
    assertTrue(p.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(p));
      body.run();
    }
    finally{ p.toFile().setWritable(true); }
  }
  static void withUnreadable(Path p, Runnable body){
    if (Util.isWindows()){ Util.req(List.of("icacls", p.toString(), "/deny", "*S-1-1-0:(R)")); }
    else{ assertTrue(p.toFile().setReadable(false)); }
    try{
      assertFalse(Files.isReadable(p));
      body.run();
    }
    finally{
      if (Util.isWindows()){ Util.req(List.of("icacls", p.toString(), "/remove:d", "*S-1-1-0")); }
      else{ p.toFile().setReadable(true); }
    }
  }
  static void withClosed(Path p, Runnable body){
    var permissions= Util.of(() -> Files.getPosixFilePermissions(p));
    Util.ofV(() -> Files.setPosixFilePermissions(p, Set.of()));
    try{ body.run(); }
    finally{ if (Files.exists(p)){ Util.ofV(() -> Files.setPosixFilePermissions(p, permissions)); } }
  }
  static void withDeniedDelete(String key, Runnable body){ withDenied(key, "Delete", body); }
  static void withDenied(String key, String rights, Runnable body){
    acl(key, "AddAccessRule", rights);
    try{ body.run(); }
    finally{ acl(key, "RemoveAccessRule", rights); }
  }
  static boolean deniedDelete(String key){ return acl(key, "AddAccessRule", "Delete"); }
  static boolean allowedDelete(String key){ return acl(key, "RemoveAccessRule", "Delete"); }
  private static boolean acl(String key, String change, String rights){
    var script= "$k=[Microsoft.Win32.Registry]::CurrentUser.OpenSubKey('"+key.substring("HKEY_CURRENT_USER\\".length())+"', 'ReadWriteSubTree', 'ReadPermissions,ChangePermissions'); $a=$k.GetAccessControl(); $null=$a."+change+"((New-Object Security.AccessControl.RegistryAccessRule((New-Object Security.Principal.SecurityIdentifier('S-1-1-0')),'"+rights+"','Deny'))); $k.SetAccessControl($a)";
    Util.req(List.of("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand", java.util.Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE))));
    return true;
  }
  static List<ProcessHandle> started(Path program) throws InterruptedException{
    for (var i= 0; i < 600; i += 1){
      var found= ProcessHandle.allProcesses().filter(p -> p.info().command().filter(c -> Path.of(c).equals(program)).isPresent()).toList();
      if (!found.isEmpty()){ return found; }
      Thread.sleep(100);
    }
    return List.of();
  }
  static List<ProcessHandle> openWith(java.time.Instant since){ return ProcessHandle.allProcesses().filter(p -> Util.named(p.info(), java.util.Set.of("openwith.exe")) && p.info().startInstant().filter(s -> !s.isBefore(since)).isPresent()).toList(); }
  Optional<Path> opener(Extension e){
    if (Util.isWindows()){ return WindowsAssociations.choice("."+e.name()).flatMap(p -> WindowsAssociations.runs("HKEY_CLASSES_ROOT\\"+p)).map(FilePath::javaPath); }
    if (Rig.isMac()){ return holder(e.name()).flatMap(b -> Files.exists(b.resolve("Contents/Resources/start")) ? MacAssociations.launched(b).map(FilePath::javaPath) : Optional.of(apps.containsValue(b) ? program(app(b)) : b)); }
    return called(() -> linuxOpener(e));
  }
  private static Optional<Path> linuxOpener(Extension e){
    var type= LinuxData.allGlobs().stream().filter(g -> g.matches(e.name())).max(Comparator.comparingInt(LinuxData.Glob::weight)).map(LinuxData.Glob::type);
    return type.flatMap(Rig::defaultEntry).flatMap(p -> LinuxData.programOf(Util.lines(p)).map(FilePath::javaPath).or(() -> Util.lines(p).stream().filter(l -> l.startsWith("Exec=")).findFirst().map(l -> Path.of(l.substring(5).split(" ")[0]))));
  }
  private static Optional<Path> defaultEntry(String type){
    var lines= new LinuxData().choices().stream().filter(c -> c.key().equals(type)).toList();
    var removed= lines.stream().filter(c -> c.section().equals("[Removed Associations]")).flatMap(c -> c.values().stream()).toList();
    var named= Stream.of("[Default Applications]", "[Added Associations]").flatMap(s -> lines.stream().filter(c -> c.section().equals(s))).flatMap(c -> c.values().stream());
    var found= LinuxData.appDirs().stream().flatMap(d -> Util.entries(d).stream()).filter(p -> p.getFileName().toString().endsWith(".desktop") && Util.lines(p).stream().anyMatch(l -> l.startsWith("MimeType=") && List.of(Util.lower(l.substring(9)).split(";")).contains(type))).map(p -> p.getFileName().toString()).filter(n -> !removed.contains(n));
    return Stream.concat(named, found).flatMap(n -> LinuxData.appDirs().stream().map(d -> d.resolve(n)).filter(Files::isRegularFile).limit(1)).findFirst();
  }
  Path entry(FamilyId f, Objective o){ return root.resolve("home/applications/"+f.name()+"_"+entryHash(o)+".desktop"); }
  static String entryHash(Objective o){
    var picture= Util.of(() -> ImageIO.read(new java.io.ByteArrayInputStream(Util.content(o.picture().javaPath())))).getRGB(0, 0) & 0xffffff;
    return Util.hash(Util.joined(List.of(o.program().bytes(), Util.utf8(Util.hash(png(picture, 256))))));
  }
  Path macBundle(FamilyId f, Objective o){
    var icon= Util.hash(madeIcon(o).getFirst())+".icns";
    return MacAssociations.slot(f, o.program(), icon).resolve(o.program().javaPath().getFileName()+".app");
  }
  Objective objective(Extension e, String program, int rgb){ return objective(e, program(program), picture(rgb)); }
  static Objective objective(Extension e, Path program, Path picture){ return new Objective(e, FileAssociations.path(program), FileAssociations.path(picture)); }
  String snapshot(){
    if (Util.isWindows()){ return windowsSnapshot(); }
    var places= Rig.isMac() ? List.of(root.resolve("home"), root.resolve("apps")) : List.of(root.resolve("home"), root.resolve("config"), root.resolve("etc"), root.resolve("sys"));
    return Util.join(places.stream().flatMap(p -> Util.tree(p).stream()).filter(p -> !p.endsWith("sys/applications/mimeinfo.cache")).filter(p -> Rig.isMac() ? !p.equals(choicesFile()) : !((p.startsWith(root.resolve("home")) || p.startsWith(root.resolve("config"))) && Files.isDirectory(p))).sorted().map(this::line), "\n", "")+(Rig.isMac() ? "\nLSHandlers "+defaults("read", domain(), "LSHandlers").replaceAll("\\s", "").replace("()", "")+"\nstale "+known.stream().filter(b -> !Files.exists(b)).sorted().toList() : "");
  }
  private boolean rebuilt(Path p){
    var home= root.resolve("home");
    var mime= p.startsWith(home.resolve("mime")) && !p.startsWith(home.resolve("mime/packages/"));
    return mime || p.equals(home.resolve("applications/mimeinfo.cache"));
  }
  private static String windowsSnapshot(){
    var keys= extensions.stream().flatMap(e -> Stream.of(hkcu+"Classes\\."+e.name(), fileExts+"."+e.name(), hkcu+"Classes\\"+familyId.name()+"."+e.name(), hkcu+"Classes\\"+otherFamilyId.name()+"."+e.name()));
    var toastLines= reg("query", toasts, "/s").lines().filter(l -> l.contains(familyId.name()+".") || l.contains(otherFamilyId.name()+"."));
    var icos= Stream.of(familyId, otherFamilyId).flatMap(f -> Util.tree(windowsIcons(f)).stream()).sorted().map(p -> p+" "+(Files.isDirectory(p) ? "" : Util.hash(Util.content(p))));
    return Util.join(Stream.of(keys.map(k -> k+"\n"+reg("query", k, "/s")), toastLines, icos).flatMap(x -> x), "\n", "");
  }
  private String line(Path p){
    if (!Files.exists(p)){ return root.relativize(p)+" -> "+Util.of(() -> Files.readSymbolicLink(p)); }
    if (Files.isDirectory(p)){ return root.relativize(p)+"/"; }
    if (rebuilt(p)){ return root.relativize(p).toString(); }
    return root.relativize(p)+" "+Util.hash(Util.of(() -> Files.readAllBytes(p)));
  }
  void guarded(List<Extension> guarded, List<String> person){
    var answers= person.iterator();
    WindowsAssociations.settle = e -> { if (guarded.contains(new Extension(e.substring(1))) && !isChosen(e)){ chosen(new Extension(e.substring(1)), "otherProgram"); } };
    WindowsAssociations.window = e -> {
      windows.add(e.substring(1));
      var answer= answers.next();
      if (!answer.isEmpty()){ chosen(new Extension(e.substring(1)), answer); }
    };
    guarded.forEach(e -> WindowsAssociations.settle.accept("."+e.name()));
  }
  private static boolean isChosen(String ext){ return !reg("query", fileExts+ext+"\\UserChoice").isEmpty(); }
  void chosen(Extension e, String program){
    if (Util.isWindows()){ importReg(regKey(fileExts+"."+e.name()+"\\UserChoice", "ProgId", program+"."+e.name())+regKey(fileExts+"."+e.name()+"\\UserChoice", "Hash", "x")+regKey(fileExts+"."+e.name()+"\\UserChoiceLatest", "Hash", "x")+regKey(fileExts+"."+e.name()+"\\UserChoiceLatest\\ProgId", "ProgId", program+"."+e.name())); return; }
    if (Rig.isMac()){ pick(typeOf(e), program); return; }
    Util.write(root.resolve("sys/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec="+program+" %f\n");
    Util.write(root.resolve("config/mimeapps.list"), "[Default Applications]\n"+systemType(e)+"="+program+".desktop\n");
  }
  void opened(Extension e, String program){
    if (Util.isWindows()){ importReg(regKey(hkcu+"Classes\\."+e.name(), "", program+"."+e.name())+regKey(hkcu+"Classes\\"+program+"."+e.name()+"\\shell\\open\\command", "", "\""+program(program)+"\" \"%1\"")); return; }
    if (Rig.isMac()){ holders.put(e.name(), app(program, e)); return; }
    Util.write(root.resolve("sys/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec=\""+program(program)+"\" %f\nMimeType="+systemType(e)+";\n");
  }
  FamilyId installed(String program, Extension... es){
    if (!Util.isLinux()){ Stream.of(es).forEach(e -> opened(e, program)); }
    else{
      var globs= root.resolve("sys/mime/globs2");
      Util.write(globs, Util.of(() -> Files.readString(globs))+Util.join(Stream.of(es).filter(e -> !e.equals(one)).map(e -> "50:"+systemType(e)+":*."+e.name()+"\n"), "", ""));
      Util.write(root.resolve("home/applications").resolve(program+".desktop"), "[Desktop Entry]\nType=Application\nName="+program+"\nExec=\""+program(program)+"\" %f\nMimeType="+Util.join(Stream.of(es).map(e -> systemType(e)+";"), "", "")+"\n");
    }
    var p= FileAssociations.path(program(program));
    var named= fa(true).associations().stream().filter(a -> a.program().equals(Optional.of(p))).map(IconAssociation::familyId).distinct().toList();
    assertEquals(1, named.size());
    return named.getFirst();
  }
  FamilyId declared(String program, Extension e){
    if (Util.isWindows()){ importReg(regKey(hkcu+"Classes\\."+e.name(), "", program+"."+e.name())+regKey(hkcu+"Classes\\"+program+"."+e.name()+"\\DefaultIcon", "", "x.ico,0")); }
    if (Util.isLinux()){
      Util.write(root.resolve("home/mime/packages").resolve(program+".xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-other\"><glob pattern=\"*."+e.name()+"\"/></mime-type></mime-info>\n");
      Util.req(List.of("update-mime-database", root.resolve("home/mime").toString()));
    }
    if (Rig.isMac()){
      var bundle= app(program, e);
      var info= bundle.resolve("Contents/Info.plist");
      Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst("<key>CFBundleDocumentTypes</key>.*</array>", ""));
      Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
      systemTypes.put(e.name(), new SystemType("com.example."+e.name(), bundle));
    }
    return fa(true).associations().stream().filter(a -> a.extension().equals(e)).map(IconAssociation::familyId).findFirst().orElseThrow();
  }
  private Path app(String program, Extension e){
    var f= new FamilyId("com.example."+program);
    var bundle= root.resolve("apps").resolve(program+".app");
    var exts= Stream.concat(Stream.ofNullable(apps.get(f)).flatMap(b -> new Bundle(b).extensions()), Stream.of(e.name())).distinct().toList();
    var types= Util.join(exts.stream().map(x -> "<dict><key>UTTypeIdentifier</key>"+string("com.example."+x)+"<key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array>"+string(x)+"</array></dict></dict>"), "", "");
    var claims= Util.join(exts.stream().map(x -> string("com.example."+x)), "", "");
    Util.write(bundle.resolve("Contents/Info.plist"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<plist version=\"1.0\"><dict><key>CFBundleIdentifier</key>"+string(f.name())+"<key>CFBundleExecutable</key>"+string(program)+"<key>CFBundlePackageType</key><string>APPL</string>"
      +"<key>UTExportedTypeDeclarations</key><array>"+types+"</array><key>CFBundleDocumentTypes</key><array><dict><key>CFBundleTypeRole</key><string>Viewer</string><key>LSHandlerRank</key><string>Owner</string><key>LSItemContentTypes</key><array>"+claims+"</array></dict></array></dict></plist>\n");
    executable(bundle.resolve("Contents/MacOS").resolve(java.text.Normalizer.normalize(program, java.text.Normalizer.Form.NFD)));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    apps.put(f, bundle);
    return bundle;
  }
  private static Stream<Bundle> sorted(Collection<Path> bundles){ return bundles.stream().filter(Files::exists).sorted().map(Bundle::new); }
  private Stream<Map.Entry<String,SystemType>> types(Map<String,SystemType> stored, boolean folders){
    var declared= Stream.concat(sorted(known), sorted(apps.values())).flatMap(b -> b.own().entrySet().stream().sorted(Map.Entry.comparingByKey()).flatMap(t -> t.getValue().stream().map(e -> Map.entry(e, new SystemType(t.getKey(), b.path())))));
    var kept= stored.entrySet().stream().filter(t -> !apps.containsValue(t.getValue().bundle()) || new Bundle(t.getValue().bundle()).own().getOrDefault(Util.lower(t.getValue().type()), List.of()).contains(t.getKey()));
    return Stream.concat(kept, declared.filter(t -> t.getValue().type().endsWith("-folder") == folders));
  }
  private static String string(String value){ return "<string>"+value.replace("&", "&amp;").replace("<", "&lt;")+"</string>"; }
  private static String app(Path bundle){ return bundle.getFileName().toString().replaceFirst("[.]app$", ""); }
  static String systemType(Extension e){ return e.equals(one) ? "text/x-fassocone" : "application/x-fassoc-"+e.name().replaceAll("[^a-z0-9+~_.-]", "0"); }
  String typeOf(Extension e){ return Optional.ofNullable(systemTypes.get(e.name())).map(SystemType::type).orElse(MacAssociations.own(familyId, e.name())); }
  Optional<Path> holder(String e){
    if (Util.isWindows()){ return WindowsAssociations.choice("."+e).flatMap(p -> WindowsAssociations.runs("HKEY_CLASSES_ROOT\\"+p)).map(FilePath::javaPath); }
    var types= Stream.of(Stream.concat(Stream.of(familyId, otherFamilyId, thirdFamilyId), apps.keySet().stream()).map(f -> MacAssociations.own(f, e)), Optional.ofNullable(systemTypes.get(e)).stream().map(SystemType::type)).flatMap(t -> t).toList();
    return holder(e, types);
  }
  private Optional<Path> holder(String e, List<String> types){
    var res= Optional.ofNullable(holders.get(e));
    for (var h : Pattern.compile("\\{[^}]*\\}").matcher(defaults("read", domain(), "LSHandlers")).results().map(r -> r.group()).toList()){
      var type= field(h, "LSHandlerContentType");
      var role= field(h, "LSHandlerRoleAll");
      var named= type.filter(t -> types.stream().anyMatch(t::equalsIgnoreCase)).isPresent() || field(h, "LSHandlerContentTag").equals(Optional.of(e));
      if (role.isEmpty() || !named){ continue; }
      var own= Pattern.compile("bundlesfor[.]([0-9a-f]+)[.]([0-9a-f]{16})").matcher(role.get());
      var bundle= own.matches() ? MacAssociations.bundlesIn(MacAssociations.own(new FamilyId(new String(java.util.HexFormat.of().parseHex(own.group(1)), StandardCharsets.UTF_8))).resolve(own.group(2))).findFirst().map(b -> Util.of(b::toRealPath)) : Optional.<Path>empty();
      if (bundle.filter(registered::contains).isPresent()){ res = bundle; }
      else if (!own.matches()){ res = Optional.of(Optional.ofNullable(apps.get(new FamilyId(role.get()))).orElse(Path.of("/Applications/"+role.get()+".app"))); }
    }
    return res.or(() -> sorted(known).filter(b -> b.claimed().anyMatch(e::equals)).findFirst().map(Bundle::path));
  }
  static Path choicesFile(){ return Path.of(System.getProperty("user.home"), "Library", "Preferences", "com.apple.LaunchServices", "com.apple.launchservices.secure.plist"); }
  static Path windowsIcons(FamilyId f){ return Path.of(System.getenv("LOCALAPPDATA"), "IconsFor_"+Util.join(f.name().chars().mapToObj("%04X"::formatted), "", "")); }

  static String domain(){ return choicesFile().toString().replaceFirst("[.]plist$", ""); }
  private static Optional<String> field(String dict, String key){ return Pattern.compile(key+" = \"?([^\";]*)\"?;").matcher(dict).results().map(r -> r.group(1)).findFirst(); }
  static String defaults(String... args){
    var p= Util.of(new ProcessBuilder(Util.push(List.of("defaults"), List.of(args))).redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    var ok= p.onExit().join().exitValue() == 0;
    assertTrue(ok || args[0].equals("read"), out);
    return ok ? out.strip() : "";
  }
  static void write(String... value){ defaults(Util.push(List.of("write", domain(), "LSHandlers"), List.of(value)).toArray(String[]::new)); }
  static void pick(String type, String program){ write("-array-add", "{LSHandlerContentType = \""+type+"\"; LSHandlerRoleAll = \""+program+"\";}"); }
  static void unpick(String program){
    var kept= Pattern.compile("\\{[^}]*\\}").matcher(defaults("read", domain(), "LSHandlers")).results().map(r -> r.group()).filter(h -> !h.matches("(?s).*LSHandlerRoleAll = \"?"+Pattern.quote(program)+"\"?;.*")).toList();
    write(Util.push(List.of("-array"), kept).toArray(String[]::new));
  }
  static void onlyTheLastChoiceOfEachType(){
    var all= Pattern.compile("\\{[^}]*\\}").matcher(defaults("read", domain(), "LSHandlers")).results().map(r -> r.group()).toList();
    var kept= IntStream.range(0, all.size()).filter(i -> all.subList(i + 1, all.size()).stream().map(h -> field(h, "LSHandlerContentType")).noneMatch(field(all.get(i), "LSHandlerContentType")::equals)).mapToObj(all::get).toList();
    write(Util.push(List.of("-array"), kept).toArray(String[]::new));
  }
  static Optional<Path> windowsOpener(String extension){ return assoc(extension, 2).flatMap(Util::path); }
  static Optional<String> assoc(String extension, int kind){
    var size= java.lang.foreign.Arena.ofAuto().allocate(java.lang.foreign.ValueLayout.JAVA_INT);
    size.set(java.lang.foreign.ValueLayout.JAVA_INT, 0, 1024);
    var out= java.lang.foreign.Arena.ofAuto().allocate(2048);
    var wide= (Function<String,java.lang.foreign.MemorySegment>) t -> java.lang.foreign.Arena.ofAuto().allocateFrom(java.lang.foreign.ValueLayout.JAVA_BYTE, Util.windowsBytes(t+"\0"));
    var a= java.lang.foreign.ValueLayout.ADDRESS;
    var i= java.lang.foreign.ValueLayout.JAVA_INT;
    var res= (int)Util.call(Util.library("shlwapi.dll"), "AssocQueryStringW", i, new java.lang.foreign.MemoryLayout[]{i, i, a, a, a, a}, 0, kind, wide.apply(extension), wide.apply("open"), out, size);
    var text= Util.windowsString(out.toArray(java.lang.foreign.ValueLayout.JAVA_BYTE));
    return res == 0 ? Optional.of(text.substring(0, text.indexOf('\0'))) : Optional.empty();
  }
  static String reg(String... args){
    var p= Util.of(new ProcessBuilder(Util.push(List.of("reg"), List.of(args))).redirectErrorStream(true)::start);
    var oem= (int)Util.call(Util.library("kernel32.dll"), "GetOEMCP", java.lang.foreign.ValueLayout.JAVA_INT, new java.lang.foreign.MemoryLayout[]{});
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), oem == 65001 ? StandardCharsets.UTF_8 : java.nio.charset.Charset.forName("Cp"+oem));
    return p.onExit().join().exitValue() == 0 ? out : "";
  }
  void importReg(String keys){
    var file= root.resolve("keys.reg");
    Util.ofV(() -> Files.write(file, ("\uFEFFWindows Registry Editor Version 5.00\r\n"+keys).getBytes(StandardCharsets.UTF_16LE)));
    var p= Util.of(new ProcessBuilder("reg", "import", file.toString()).redirectErrorStream(true).redirectOutput(Redirect.DISCARD)::start);
    assertEquals(0, p.onExit().join().exitValue(), keys);
  }
  static String regKey(String key, String name, String data){
    var valueName= name.isEmpty() ? "@" : "\""+name+"\"";
    return "\r\n["+key+"]\r\n"+valueName+"=\""+data.replace("\\", "\\\\").replace("\"", "\\\"")+"\"\r\n";
  }
  private void cleanWindows(){
    var own= List.of(familyId, otherFamilyId);
    var cleaned= Stream.concat(extensions.stream(), windowsNames.stream().map(Extension::new)).toList();
    own.stream().map(Rig::windowsIcons).forEach(Util::rmTree);
    var keys= Stream.concat(Stream.of("Classes\\.fassocfour", "Classes\\otherProgram.doc", "Classes\\fassoctest", "Classes\\Applications\\fassocprog.exe", "Microsoft\\Windows\\CurrentVersion\\App Paths\\fassocprog.exe", "Classes\\SystemFileAssociations\\fassocgeneral", "Classes\\Applications\\fassocprog.fassoctwo", "fassocmachine", "Classes\\FASSOC\u0130.fassocone", "Classes\\\u00e9diteur.fassocone").map(k -> hkcu+k), cleaned.stream().flatMap(e -> Stream.concat(
      Stream.of(hkcu+"Classes\\."+e.name(), fileExts+"."+e.name(), hkcu+"Classes\\otherProgram."+e.name(), hkcu+"Classes\\SystemFileAssociations\\."+e.name()), own.stream().map(f -> hkcu+"Classes\\"+f.name()+"."+e.name()))));
    var muiCache= own.stream().map(f -> regGone(hkcu+"Classes\\Local Settings\\Software\\Microsoft\\Windows\\Shell\\MuiCache", windowsIcons(f).resolve("delegator.exe")+".FriendlyAppName"));
    var opened= cleaned.stream().flatMap(e -> own.stream().map(f -> regGone(toasts, f.name()+"."+e.name()+"_."+e.name())));
    importReg(Util.join(Stream.of(keys.map(k -> "\r\n[-"+k+"]\r\n"), muiCache, opened).flatMap(s -> s), "", ""));
  }
  private static String regGone(String key, String name){ return "\r\n["+key+"]\r\n\""+name.replace("\\", "\\\\")+"\"=-\r\n"; }
}

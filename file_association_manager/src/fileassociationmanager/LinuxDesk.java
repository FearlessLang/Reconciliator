package fileassociationmanager;

import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.swing.JFrame;

import fileassociations.FamilyId;
import fileassociations.IconAssociation;

import fileassociationmanager.Program.Clue;

final class LinuxDesk implements Desk{
  private static final Path home= Path.of(System.getProperty("user.home"));
  static final Path data= place("XDG_DATA_HOME", home.resolve(".local", "share"));
  static final Path config= place("XDG_CONFIG_HOME", home.resolve(".config"));
  private static final List<Path> roots= Stream.concat(Stream.of(data), split(variable("XDG_DATA_DIRS").orElse("/usr/local/share:/usr/share"), ":").map(Path::of)).distinct().toList();
  private static final Pattern word= Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"|(\\S+)");
  private static final Set<String> helpers= Set.of("env", "sh", "bash", "dash", "zsh", "fish", "busybox", "flatpak", "snap", "java", "python", "python3", "perl", "ruby", "node", "wine", "xdg-open", "gio", "sudo", "pkexec", "systemd-run");
  LinuxDesk(){ if (variable("WAYLAND_DISPLAY").isPresent()){ unframed(); } }
  @SuppressWarnings("restricted")
  private static void unframed(){
    var set= Linker.nativeLinker().downcallHandle(Linker.nativeLinker().defaultLookup().find("setenv").orElseThrow(), FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    try (var arena= Arena.ofConfined()){ var _= (int)set.invokeExact(arena.allocateFrom("_JAVA_AWT_WM_NONREPARENTING"), arena.allocateFrom("1"), 1); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  private static Optional<String> variable(String name){ return Optional.ofNullable(System.getenv(name)).filter(v -> !v.isBlank()); }
  private static Path place(String name, Path other){ return variable(name).map(Path::of).orElse(other); }
  private static Stream<String> split(String text, String by){ return Stream.of(text.split(by)).filter(t -> !t.isEmpty()); }
  private static List<String> lines(Path file){
    try{ return new String(Files.readAllBytes(file), StandardCharsets.UTF_8).lines().toList(); }
    catch (IOException _){ return List.of(); }
  }
  private static Map<String,Map<String,String>> groups(Path file){
    var res= new LinkedHashMap<String,Map<String,String>>();
    var group= "";
    for (var l : lines(file)){
      if (l.strip().startsWith("[")){ group = l.strip().replaceAll("^\\[|\\]$", ""); }
      if (l.indexOf('=') > 0){ res.computeIfAbsent(group, _ -> new LinkedHashMap<>()).put(l.substring(0, l.indexOf('=')).strip(), l.substring(l.indexOf('=') + 1).strip()); }
    }
    return res;
  }
  private record Entry(String id, Path file, Map<String,String> values){
    String get(String key){ return values.getOrDefault(key, ""); }
    boolean is(String key){ return get(key).equals("true"); }
    List<String> command(){ return word.matcher(get("Exec").replace("\\\\", "\\")).results().map(m -> m.group(1) == null ? m.group(2) : m.group(1).replaceAll("\\\\(.)", "$1")).toList(); }
    Optional<Path> program(){ return command().stream().findFirst().flatMap(LinuxDesk::onPath); }
    boolean takesFiles(){ return command().stream().anyMatch(w -> w.matches("%[fFuU]")); }
    boolean isPlain(){ return !is("Terminal") && command().stream().skip(1).allMatch(w -> w.matches("%[a-zA-Z]")) && program().filter(p -> !helpers.contains(Types.base(p))).isPresent(); }
    Path path(){ return isPlain() ? program().get() : file; }
    String name(){ return Optional.of(get("Name")).filter(n -> !n.isBlank()).orElse(id.replaceFirst("[.]desktop$", "")); }
  }
  private static Optional<Path> onPath(String program){ return split(program.startsWith("/") ? "/" : variable("PATH").orElse(""), ":").map(d -> Path.of(d).resolve(program)).filter(p -> Files.isRegularFile(p) && Files.isExecutable(p)).findFirst(); }
  private static Stream<Path> below(Path folder){
    if (!Files.isDirectory(folder)){ return Stream.of(folder); }
    try (var s= Files.list(folder)){ return s.sorted().toList().stream().flatMap(LinuxDesk::below); }
    catch (IOException _){ return Stream.of(); }
  }
  private record Known(List<Long> times, List<Entry> all){}
  private static volatile Known known= new Known(List.of(), List.of());
  private static List<Entry> entries(){
    var dirs= roots.stream().map(r -> r.resolve("applications")).filter(Files::isDirectory).toList();
    var times= dirs.stream().map(d -> d.toFile().lastModified()).toList();
    if (known.times().equals(times)){ return known.all(); }
    var res= new LinkedHashMap<String,Entry>();
    dirs.forEach(d -> below(d).filter(LinuxDesk::isEntry).forEach(f -> res.computeIfAbsent(d.relativize(f).toString().replace('/', '-'), id -> entry(id, f))));
    known = new Known(times, res.values().stream().filter(e -> !e.is("Hidden") && e.program().isPresent() && !e.id().startsWith("fileassociationmanager_")).toList());
    return known.all();
  }
  private static Entry entry(String id, Path file){ return new Entry(id, file, groups(file).getOrDefault("Desktop Entry", Map.of())); }
  private static Optional<Entry> entry(String id){ return entries().stream().filter(e -> e.id().equals(id)).findFirst(); }
  private static Optional<Entry> entryOf(Path program){
    if (isEntry(program)){ return entries().stream().filter(e -> e.file().equals(program)).findFirst().or(() -> Optional.of(entry(program.getFileName().toString(), program)).filter(e -> e.program().isPresent())); }
    return entries().stream().filter(e -> e.program().equals(Optional.of(program))).min(Comparator.comparing((Entry e) -> !e.isPlain()).thenComparing(e -> e.is("NoDisplay")));
  }
  private static boolean isEntry(Path file){ return Types.extension(file).equals("desktop"); }

  private static Stream<String> said(String file){ return roots.stream().flatMap(r -> lines(r.resolve("mime").resolve(file)).stream()).filter(l -> !l.startsWith("#")); }
  private static Optional<String> type(String extension){
    var globs= said("globs2").map(l -> List.of(l.split(":"))).filter(g -> g.size() > 2 && g.get(2).equalsIgnoreCase("*."+extension));
    return globs.max(Comparator.comparingInt(g -> Integer.parseInt(g.getFirst()))).map(g -> g.get(1));
  }
  private static Stream<String> named(String file, String type){ return said(file).filter(l -> l.startsWith(type+":")).map(l -> l.substring(type.length() + 1)); }
  @Override public Image typeIcon(String extension, int size){
    var own= type(extension).stream().flatMap(t -> Stream.of(named("icons", t), Stream.of(t.replace('/', '-')), named("generic-icons", t), Stream.of(t.replaceFirst("/.*", "-x-generic"))).flatMap(n -> n));
    return Stream.concat(own, Stream.of("unknown", "application-x-generic", "text-x-generic")).flatMap(n -> icon(n, size).stream()).findFirst().map(f -> Picture.shown(f, size)).orElseGet(() -> Pic.of("symbol/question").at(size));
  }
  @Override public String typeName(String extension){
    var about= type(extension).stream().flatMap(t -> roots.stream().map(r -> r.resolve("mime").resolve(t+".xml"))).filter(Files::exists).findFirst();
    return about.flatMap(f -> Pattern.compile("<comment>([^<]+)</comment>").matcher(String.join("\n", lines(f))).results().map(m -> m.group(1)).findFirst()).orElse("");
  }
  private record Folder(String name, int size){
    int distance(int wanted){ return size >= wanted ? size - wanted : 10000 + wanted - size; }
  }
  private static Stream<Path> themes(String theme){ return Stream.concat(Stream.of(home.resolve(".icons")), roots.stream().map(r -> r.resolve("icons"))).map(p -> p.resolve(theme)); }
  private static Map<String,Map<String,String>> index(String theme){ return themes(theme).map(t -> t.resolve("index.theme")).filter(Files::exists).findFirst().map(LinuxDesk::groups).orElse(Map.of()); }
  private static final Map<String,List<Folder>> folders= new java.util.concurrent.ConcurrentHashMap<>();
  private static List<Folder> folders(String theme){
    return index(theme).entrySet().stream().filter(d -> d.getValue().getOrDefault("Size", "").matches("[0-9]{1,4}")).map(d -> new Folder(d.getKey(), Integer.parseInt(d.getValue().get("Size")))).toList();
  }
  private static List<String> family(){
    var res= new ArrayList<>(List.of(theme()));
    for (int i= 0; i < res.size(); i += 1){ split(index(res.get(i)).getOrDefault("Icon Theme", Map.of()).getOrDefault("Inherits", ""), ",").filter(t -> !res.contains(t)).forEach(res::add); }
    return Stream.concat(res.stream().filter(t -> !t.equals("hicolor")), Stream.of("hicolor")).toList();
  }
  private static Optional<String> shown(String property){ return Optional.ofNullable(Toolkit.getDefaultToolkit().getDesktopProperty("gnome."+property)).map(Object::toString); }
  private static String theme(){
    var written= Stream.of(groups(config.resolve("kdeglobals")).getOrDefault("Icons", Map.of()).get("Theme"), groups(config.resolve("gtk-3.0").resolve("settings.ini")).getOrDefault("Settings", Map.of()).get("gtk-icon-theme-name"));
    return shown("Net/IconThemeName").or(() -> written.filter(t -> t != null).findFirst()).orElse("Adwaita");
  }
  private static Optional<Path> icon(String name, int size){
    if (name.startsWith("/")){ return Optional.of(Path.of(name)).filter(Files::isRegularFile); }
    for (var theme : family()){
      var there= folders.computeIfAbsent(theme, LinuxDesk::folders).stream().sorted(Comparator.comparingInt(f -> f.distance(size)));
      var found= there.flatMap(f -> themes(theme).map(t -> t.resolve(f.name()))).flatMap(d -> drawn(d, name)).findFirst();
      if (found.isPresent()){ return found; }
    }
    return roots.stream().flatMap(r -> drawn(r.resolve("pixmaps"), name)).findFirst();
  }
  private static Stream<Path> drawn(Path folder, String name){ return Stream.of("", ".svg", ".png").map(e -> folder.resolve(name+e)).filter(p -> Set.of("svg", "png").contains(Types.extension(p)) && Files.isRegularFile(p)); }
  @Override public Image iconOf(IconAssociation a, int size){ return icon(a.icon().toString(), size).map(f -> Picture.shown(f, size)).orElseGet(() -> typeIcon(a.extension().name(), size)); }
  @Override public Image programIcon(Path program, int size){
    if (Types.extension(program).equals("ico")){ return ico(program).<Image>map(i -> Picture.scaled(i, size)).orElseGet(() -> Pic.of("symbol/question").at(size)); }
    var own= entryOf(program).map(e -> e.get("Icon")).filter(n -> !n.isEmpty()).stream();
    var found= Stream.concat(own, Stream.of(Types.base(program), "application-x-executable")).flatMap(n -> icon(n, size).stream()).findFirst();
    return found.filter(_ -> Files.exists(program)).map(f -> Picture.shown(f, size)).orElseGet(() -> Pic.of("symbol/question").at(size));
  }
  private static Optional<BufferedImage> ico(Path file){
    try{
      var all= ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);
      var best= IntStream.range(0, all.getShort(4)).map(i -> 6 + 16*i).boxed().max(Comparator.comparingInt(i -> all.getInt(i + 8))).orElseThrow();
      var start= all.getInt(best + 12);
      var one= new byte[all.getInt(best + 8)];
      all.get(start, one);
      if (one[1] == 'P'){ return Optional.ofNullable(ImageIO.read(new ByteArrayInputStream(one))); }
      var size= all.getInt(start + 4);
      if (all.getShort(start + 14) != 32){
        var used= all.getInt(start + 32);
        var colors= used > 0 ? used : all.getShort(start + 14) > 8 ? 0 : 1 << all.getShort(start + 14);
        var bitmap= ByteBuffer.allocate(14 + one.length).order(ByteOrder.LITTLE_ENDIAN).putShort((short)0x4D42).putInt(14 + one.length).putInt(0).putInt(54 + 4*colors).put(one).putInt(22, size);
        return Optional.ofNullable(ImageIO.read(new ByteArrayInputStream(bitmap.array())));
      }
      var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
      for (int i= 0; i < size*size; i += 1){ res.setRGB(i%size, size - 1 - i/size, all.getInt(start + 40 + 4*i)); }
      return Optional.of(res);
    }
    catch (IOException | RuntimeException _){ return Optional.empty(); }
  }

  @Override public String programName(Path program){ return entryOf(program).map(Entry::name).orElseGet(() -> program.getFileName().toString()); }
  @Override public Optional<String> openerName(String through){ return entry(through).map(Entry::name); }
  @Override public Path present(Path program, String through){ return entry(through).map(Entry::file).orElse(program); }
  @Override public Path pickable(Path program){ return isEntry(program) ? entryOf(program).map(Entry::path).orElse(program) : program; }
  @Override public Optional<String> through(Path program){ return entryOf(program).filter(e -> !e.isPlain()).map(Entry::id); }
  @Override public Optional<String> through(IconAssociation a){ return entry(a.familyId().name()).map(Entry::id); }
  @Override public boolean isProgram(Path file){ return Files.isRegularFile(file) && (isEntry(file) ? entryOf(file).isPresent() : Files.isExecutable(file)); }
  @Override public Optional<String> trouble(Path program){
    if (!Files.isRegularFile(program)){ return Optional.of("There is no program at this place any more."); }
    if (through(program).isPresent()){ return Optional.of("This program needs more than the name of the file. The packaged File Association Manager can start it."); }
    return Optional.of("This is a helper program. It can not open a file by itself.").filter(_ -> helpers.contains(Types.base(program)));
  }
  @Override public Optional<Path> chosenProgram(){ return chosen("Choose a program", home, (_, _) -> true); }
  @Override public Optional<Path> chosenPicture(){ return chosen("Choose a picture", folder("PICTURES").orElse(home), (_, n) -> Set.of("png", "svg", "jpg", "jpeg", "gif", "bmp", "ico", "tif", "tiff").contains(Types.extension(Path.of(n)))); }
  private static Optional<Path> chosen(String title, Path start, FilenameFilter filter){
    var dialog= new FileDialog((Frame)null, title);
    dialog.setDirectory(start+"/");
    dialog.setFilenameFilter(filter);
    dialog.setVisible(true);
    dialog.dispose();
    return Stream.of(dialog.getFiles()).map(f -> f.toPath()).findFirst();
  }
  private static Process run(String... command){
    try{ return new ProcessBuilder(command).inheritIO().start(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static String answer(String... command){
    try{ return new String(new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start().getInputStream().readAllBytes(), StandardCharsets.UTF_8); }
    catch (IOException _){ return ""; }
  }
  @Override public void open(Path file){ opening(file); }
  private static Process opening(Path file){ return isKde() ? run("xdg-open", file.toString()) : run("gio", "open", file.toString()); }
  @Override public void openThrough(Path file, String through){ entry(through).ifPresentOrElse(e -> run("gio", "launch", e.file().toString(), file.toString()), () -> openAsked(file)); }
  @Override public void openAsked(Path file){
    chosenProgram().map(this::pickable).ifPresent(p -> through(p).ifPresentOrElse(t -> openThrough(file, t), () -> run(p.toString(), file.toString())));
  }
  @Override public void shown(Path file){ run("dbus-send", "--session", "--type=method_call", "--dest=org.freedesktop.FileManager1", "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems", "array:string:"+file.toUri().toASCIIString().replace(",", "%2C"), "string:"); }
  @Override public Path opened(String[] args){ return Path.of(args[0]); }
  private static Optional<Path> folder(String name){
    var said= lines(config.resolve("user-dirs.dirs")).stream().filter(l -> l.startsWith("XDG_"+name+"_DIR=\"")).findFirst();
    return said.map(l -> Path.of(l.substring(l.indexOf('"') + 1, l.lastIndexOf('"')).replaceFirst("^\\$HOME", home.toString()))).filter(p -> Files.isDirectory(p) && !p.equals(home));
  }
  @Override public Path ownFolder(){ return data.resolve("file_association_manager"); }
  @Override public void examples() throws IOException{
    for (var v : List.of("_v1", "_v2", "_v3")){ for (var kind : List.of("text_viewer", "byte_viewer")){ Demo.viewer(kind, Demo.program(kind+v)); } }
    Demo.viewer("text_viewer", Demo.program("other_viewer_v3"));
    Demo.viewer("text_viewer", Demo.program("%FF%FE_viewer_v3"));
  }
  private static final List<Path> open= List.of(Demo.files, Demo.programs);
  private static boolean isWayland(){ return variable("WAYLAND_DISPLAY").isPresent(); }
  private static boolean isKde(){ return variable("KDE_SESSION_VERSION").isPresent(); }
  @Override public boolean isPlacing(){ return !isWayland() || isKde() || Stream.of("SWAYSOCK", "HYPRLAND_INSTANCE_SIGNATURE").anyMatch(n -> variable(n).isPresent()); }
  @Override public void folders(Rectangle logical){
    open.reversed().forEach(f -> opening(f).onExit().completeOnTimeout(null, 3, TimeUnit.SECONDS).join());
    var screen= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
    var high= logical.height*56/100;
    var places= List.of(new Rectangle(logical.x, logical.y, logical.width, high), new Rectangle(logical.x, logical.y + high, logical.width, logical.height - high));
    if (!isWayland()){ Thread.startVirtualThread(() -> placed(places.stream().map(p -> screen.getDefaultTransform().createTransformedShape(p).getBounds()).toList())); return; }
    for (int n= 0; n < 12 && isKde(); n += 1){
      LockSupport.parkNanos(400_000_000L);
      for (int i= 0; i < 2; i += 1){ inKwin(open.get(i), inKwin(places.get(i), screen.getBounds())); }
    }
  }
  private static void placed(List<Rectangle> places){
    for (var times= new HashMap<List<Long>,Integer>(); Files.exists(Demo.folder); LockSupport.parkNanos(200_000_000L)){
      for (int i= 0; i < 2; i += 1){
        var place= places.get(i);
        X11.windows(open.get(i).getFileName().toString()).stream().filter(w -> times.merge(X11.identity(w), 1, Integer::sum) < 8).forEach(w -> X11.placed(w, place));
      }
    }
  }
  private static String inKwin(Rectangle at, Rectangle screen){
    var part= Stream.of((double)at.x/screen.width, (double)at.y/screen.height, (double)at.width/screen.width, (double)at.height/screen.height).map(String::valueOf).toList();
    return "w.setMaximize(false, false); w.frameGeometry = {x: s.width*%s, y: s.height*%s, width: s.width*%s, height: s.height*%s};".formatted(part.toArray());
  }
  private void inKwin(Path folder, String action){
    var name= "fileassociationmanager";
    var script= ownFolder().resolve("window.js");
    Demo.write(script, List.of("var s= workspace.virtualScreenSize;", "(workspace.windowList ? workspace.windowList() : workspace.clientList()).filter(w => String(w.caption).startsWith(\""+folder.getFileName()+"\")).forEach(w => { "+action+" });"));
    Stream.of(List.of("loadScript", "string:"+script, "string:"+name), List.of("start"), List.of("unloadScript", "string:"+name)).forEach(c -> answer(Stream.concat(Stream.of("dbus-send", "--session", "--print-reply", "--dest=org.kde.KWin", "/Scripting", "org.kde.kwin.Scripting."+c.getFirst()), c.stream().skip(1)).toArray(String[]::new)));
  }
  private static final Pattern filesWindow= Pattern.compile("'(/org/gnome/Nautilus/window/[0-9]+)': \\['([^']*)'\\]");
  @Override public void foldersClosed(){
    for (var f : open){
      if (!isWayland()){ X11.windows(f.getFileName().toString()).forEach(X11::closed); continue; }
      if (isKde()){ inKwin(f, "w.closeWindow();"); continue; }
      var there= answer("gdbus", "call", "--session", "--dest", "org.freedesktop.FileManager1", "--object-path", "/org/freedesktop/FileManager1", "--method", "org.freedesktop.DBus.Properties.Get", "org.freedesktop.FileManager1", "OpenWindowsWithLocations");
      filesWindow.matcher(there).results().filter(m -> f.toUri().toString().replaceFirst("/$", "").equals(m.group(2))).forEach(m -> answer("gdbus", "call", "--session", "--dest", "org.gnome.Nautilus", "--object-path", m.group(1), "--method", "org.gtk.Actions.Activate", "close-current-view", "[]", "{}"));
    }
  }
  @Override public boolean asksToo(String extension){ return false; }
  private LinuxUndo undoing(){ return new LinuxUndo(ownFolder().resolve("kept"), roots, Stream.concat(Stream.of(config), split(variable("XDG_CONFIG_DIRS").orElse("/etc/xdg"), ":").map(Path::of)).distinct().toList()); }
  @Override public List<String> keep(Draft d, List<IconAssociation> all){ return undoing().keep(); }
  @Override public void settled(List<String> kept){ undoing().settled(kept); }
  @Override public void back(List<String> kept){ undoing().back(kept); }
  @Override public boolean isKept(){ return !undoing().kept().isEmpty(); }
  @Override public void undo(){
    ProcessHandle.allProcesses().filter(p -> p.info().command().map(Path::of).filter(Demo::isExample).isPresent()).forEach(ProcessHandle::destroyForcibly);
    foldersClosed();
    undoing().back(undoing().kept());
  }
  @Override public boolean prefersDark(){
    var said= answer("dbus-send", "--session", "--print-reply=literal", "--reply-timeout=2000", "--dest=org.freedesktop.portal.Desktop", "/org/freedesktop/portal/desktop", "org.freedesktop.portal.Settings.Read", "string:org.freedesktop.appearance", "string:color-scheme");
    if (said.matches("(?s).*uint32 [12]\\s*")){ return said.strip().endsWith("1"); }
    return shown("Net/ThemeName").filter(t -> t.toLowerCase(java.util.Locale.ROOT).contains("dark")).isPresent();
  }
  @Override public boolean prefersStill(){ return shown("Gtk/EnableAnimations").equals(Optional.of("0")); }
  @Override public void dressed(JFrame frame){}
  @Override public List<Program> programs(List<IconAssociation> associations){
    var types= associations.stream().collect(Collectors.groupingBy(a -> a.familyId().name(), Collectors.mapping(a -> a.extension().name(), Collectors.toSet())));
    var running= ProcessHandle.allProcesses().flatMap(p -> p.info().command().stream()).collect(Collectors.toSet());
    Predicate<Entry> isUseful= e -> e.takesFiles() && !Set.of("file_association_opener", "file_association_manager").contains(Types.base(e.path())) && (!e.is("NoDisplay") || !e.get("MimeType").isEmpty());
    var byPath= entries().stream().filter(isUseful).collect(Collectors.groupingBy(Entry::path, LinkedHashMap::new, Collectors.toList()));
    return byPath.entrySet().stream().map(p -> program(p.getKey(), p.getValue(), types, running)).toList();
  }
  private static Program program(Path path, List<Entry> all, Map<String,Set<String>> types, Set<String> running){
    var claims= all.stream().flatMap(e -> types.getOrDefault(e.id(), Set.of()).stream()).collect(Collectors.toSet());
    var clues= EnumSet.noneOf(Clue.class);
    if (!claims.isEmpty()){ clues.add(Clue.declared); }
    if (all.stream().anyMatch(e -> !e.is("NoDisplay"))){ clues.add(Clue.menu); }
    if (running.contains(real(path))){ clues.add(Clue.running); }
    return new Program(path, all.stream().min(Comparator.comparing(e -> e.is("NoDisplay"))).get().name(), clues, claims, 0);
  }
  private static String real(Path path){
    try{ return path.toRealPath().toString(); }
    catch (IOException _){ return path.toString(); }
  }
}

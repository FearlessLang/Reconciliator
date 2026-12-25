package fileassociationmanager;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.GradientPaint;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import javax.imageio.ImageIO;
import javax.swing.JFrame;

import fileassociations.FamilyId;
import fileassociations.IconAssociation;

import fileassociationmanager.Program.Clue;

final class WindowsDesk implements Desk{
  private static final boolean knowsPackages= Windows.icon(Path.of(System.getenv("SystemRoot")), 16).isPresent();
  private static final String software= "Software\\";
  private static final String current= software+"Microsoft\\Windows\\CurrentVersion\\";
  private static final Path local= Windows.folder("F1B32785-6FBA-4FCF-9D55-7B8E7F157091").orElseThrow();
  private static final Path system= Windows.folder("F38BF404-1D43-42F2-9305-67DE0B28FC23").orElseThrow();
  private static final Path aliases= local.resolve("Microsoft").resolve("WindowsApps");
  private static final Set<String> helpers= Set.of("rundll32", "wscript", "cscript", "mshta", "msiexec", "mmc", "regsvr32", "cmd", "powershell", "pwsh", "conhost", "explorer", "openwith", "dllhost", "java", "javaw", "control", "svchost", "wusa");
  private static final Pattern service= Pattern.compile("(?i).*(unins|setup|install|updat|crash|report|helper|service|elevat|notif|redist|vcredist|bootstrap|repair|proxy|broker|daemon|agent|telemetry|cefsub|subprocess|webview|migrat|register|assistant|pingsender|maintenance).*");
  private static final Pattern quoted= Pattern.compile("\\s*\"([^\"]+)\".*");
  private Optional<Path> sample(String extension){
    try{
      var res= Files.createDirectories(ownFolder().resolve("samples")).resolve("sample."+extension);
      if (!Files.exists(res)){ Files.write(res, new byte[0]); }
      return Optional.of(res);
    }
    catch (InvalidPathException | IOException _){ return Optional.empty(); }
  }
  @Override public Image typeIcon(String extension, int size){ return sample(extension).map(f -> icon(f, size)).orElseGet(() -> blank(size)); }
  @Override public String typeName(String extension){ return Windows.asked(3, "."+extension).orElse(""); }
  private static Image blank(int size){ return new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB); }
  private static Image icon(Path file, int size){ return Windows.icon(file, size).filter(i -> !isFramed(i)).or(() -> Windows.icon(file, 48)).<Image>map(i -> i).orElseGet(() -> blank(size)); }
  private static boolean isFramed(BufferedImage i){
    var w= i.getWidth();
    return i.getRGB(w/2, 0) >>> 24 > 0 && IntStream.range(4, w - 4).allMatch(n -> Stream.of(i.getRGB(n, 4), i.getRGB(4, n), i.getRGB(n, w - 5), i.getRGB(w - 5, n)).allMatch(c -> c >>> 24 == 0));
  }
  private static Path real(Path program){ return isAlias(program) ? Windows.aliased(program).orElse(program) : program; }
  private static boolean isAlias(Path program){ return aliases.equals(program.getParent()); }
  private static boolean isPackaged(Path program){ return Stream.iterate(program, p -> p != null, Path::getParent).anyMatch(p -> p.getFileName() != null && p.getFileName().toString().equalsIgnoreCase("WindowsApps")); }
  @Override public Image programIcon(Path program, int size){
    var real= real(program);
    if (!Files.exists(real)){ return Pic.of("symbol/question").at(size); }
    return home(real).flatMap(h -> logo(h, element(h, real))).map(f -> Picture.shown(f, size)).orElseGet(() -> icon(real, size));
  }
  private static Optional<Path> logo(Path home, String element){
    return matched("Square44x44Logo=\"([^\"]+)\"", element).flatMap(l -> {
      var file= home.resolve(l);
      var start= file.getFileName().toString().replaceFirst("[.][^.]*$", "").toLowerCase(Locale.ROOT);
      var there= entries(file.getParent()).stream().collect(Collectors.toMap(p -> p.getFileName().toString().toLowerCase(Locale.ROOT), p -> p));
      return Stream.of(".targetsize-256_altform-unplated", ".targetsize-256", ".scale-400", ".scale-200", ".targetsize-48_altform-unplated", ".targetsize-48", ".scale-100", "").map(e -> there.get(start+e+".png")).filter(p -> p != null).findFirst();
    });
  }
  @Override public String programName(Path program){
    var real= real(program);
    return home(real).flatMap(h -> storeName(h, real)).or(() -> Windows.about(real.toString(), "FileDescription")).filter(d -> !d.isBlank() && d.length() < 60).orElseGet(() -> plain(program));
  }
  @Override public Optional<String> openerName(String through){
    var dll= Windows.text(Windows.classes+through+"\\shell\\open\\command", "").map(Windows::expanded).flatMap(c -> matched("(?i)rundll32.*?([a-z]:\\\\[^\"]+?[.]dll)", c));
    return dll.flatMap(f -> Windows.about(f, "FileDescription")).or(() -> Windows.asked(4, through));
  }
  @Override public Path present(Path program, String through){
    var id= Windows.text(Windows.classes+through+"\\shell\\open", "PackageId");
    return home(program).flatMap(h -> id.map(i -> h.resolveSibling(i).resolve(h.relativize(program)))).orElse(program);
  }
  private static String plain(Path file){ return file.getFileName().toString().replaceFirst("[.][^.]*$", ""); }
  private static Optional<Path> home(Path program){ return Stream.iterate(program, p -> p.getParent() != null, Path::getParent).filter(p -> p.getParent().getFileName() != null && p.getParent().getFileName().toString().equalsIgnoreCase("WindowsApps")).findFirst(); }
  private static String manifest(Path home){
    try{ return Files.readString(home.resolve("AppxManifest.xml")); }
    catch (IOException _){ return ""; }
  }
  private static String element(Path home, Path program){
    var place= home.relativize(program).toString();
    return Pattern.compile("(?s)<Application\\b.*?</Application>").matcher(manifest(home)).results().map(m -> m.group()).filter(e -> matched("Executable=\"([^\"]+)\"", e).filter(x -> x.replace('/', '\\').equalsIgnoreCase(place)).isPresent()).findFirst().orElse("");
  }
  private static Optional<String> storeName(Path home, Path program){
    var fullName= home.getFileName().toString();
    return matched("(?s)VisualElements\\b[^>]*?\\bDisplayName=\"([^\"]+)\"", element(home, program)).flatMap(n -> named(fullName, n)).or(() -> matched("<DisplayName>([^<]+)</DisplayName>", manifest(home)).flatMap(n -> named(fullName, n)));
  }
  private static Optional<String> named(String fullName, String name){
    if (!name.startsWith("ms-resource:")){ return Optional.of(name); }
    var key= name.substring("ms-resource:".length());
    var place= key.startsWith("//") ? key : "//"+fullName.replaceFirst("_.*", "")+(key.contains("/") ? "/" : "/Resources/")+key;
    return Windows.resource("@{"+fullName+"?ms-resource:"+place+"}");
  }
  private static Optional<String> matched(String regex, String text){
    var m= Pattern.compile(regex).matcher(text);
    return m.find() ? Optional.of(m.group(1)) : Optional.empty();
  }
  @Override public Path pickable(Path program){
    if (Types.extension(program).equals("lnk")){ return target(program).orElse(program); }
    if (isAlias(program) || !isPackaged(program)){ return program; }
    return aliasOf.getOrDefault(program, program);
  }
  private static final Map<Path,Path> aliasOf= entries(aliases).stream().filter(p -> isExe(p)).flatMap(a -> Windows.aliased(a).stream().map(t -> Map.entry(t, a))).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a.toString().length() >= b.toString().length() ? a : b));
  @Override public Optional<String> trouble(Path program){
    if (isAlias(program)){ return Files.exists(program, LinkOption.NOFOLLOW_LINKS) ? Optional.empty() : Optional.of("This program is no longer installed."); }
    if (isPackaged(program)){ return Optional.of("This program comes from the Microsoft Store, and Windows does not let other programs start it."); }
    if (!Files.isRegularFile(program)){ return Optional.of("There is no program at this place any more."); }
    if (helpers.contains(Types.base(program))){ return Optional.of("This is a helper program of Windows. It can not open a file by itself."); }
    return Optional.empty();
  }
  @Override public boolean isProgram(Path file){ return isAlias(file) || Files.isRegularFile(file) && Set.of("exe", "com", "bat", "cmd").contains(Types.extension(file)); }
  @Override public Optional<Path> chosenProgram(){ return chosen("Choose a program", "Programs", "*.exe;*.com;*.bat;*.cmd;*.lnk", "0139D44E-6AFE-49F2-8690-3DAFCAE6FFB8"); }
  @Override public Optional<Path> chosenPicture(){ return chosen("Choose a picture", "Pictures", "*.png;*.svg;*.jpg;*.jpeg;*.gif;*.bmp;*.ico;*.tif;*.tiff", "33E28130-4E1E-4676-835A-98395C3BC3BB"); }
  private static Optional<Path> chosen(String title, String kind, String files, String start){
    var loop= Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
    var res= new AtomicReference<Optional<Path>>();
    var dialog= Thread.ofPlatform().unstarted(() -> {
      try{ res.set(Windows.chosen(title, kind+"\0"+files+"\0", Windows.folder(start).map(Path::toString).orElse(""))); }
      finally{ loop.exit(); }
    });
    EventQueue.invokeLater(dialog::start);
    loop.enter();
    return res.get();
  }
  private static boolean isExe(Path p){ return Types.extension(p).equals("exe"); }
  private static List<Path> entries(Path dir){
    try (var s= Files.list(dir)){ return s.toList(); }
    catch (IOException _){ return List.of(); }
  }
  @Override public void open(Path file){ Windows.open(file.toString(), null); }
  @Override public void openThrough(Path file, String through){ Windows.open(file.toString(), through); }
  @Override public void shown(Path file){ Windows.shown(file); }
  @Override public void openSettings(){ Windows.open("ms-settings:defaultapps", null); }
  @Override public Path example(String extension){
    var image= new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
    var g= image.createGraphics();
    g.setPaint(new GradientPaint(0, 0, new Color(0x3B82F6), 640, 480, new Color(0x9333EA)));
    g.fillRect(0, 0, 640, 480);
    g.drawImage(Pic.of("animal/cat").at(320), 160, 80, null);
    g.dispose();
    try{
      var folder= Files.createDirectories(ownFolder().resolve("example"));
      entries(folder).forEach(p -> p.toFile().delete());
      var res= folder.resolve("example."+extension);
      var isDrawn= ImageIO.write(image, extension, res.toFile()) || Types.kind(extension).name().equals("Pictures") && ImageIO.write(image, "png", res.toFile());
      return isDrawn ? res : Files.write(folder.resolve("empty."+extension), new byte[0]);
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  @Override public Image iconOf(IconAssociation a, int size){ return icon(Path.of(a.icon().toString().replaceFirst(",0$", "")), size); }
  @Override public boolean isSettled(String extension, FamilyId f){ return Windows.asked(20, "."+extension).filter(p -> familyOf(p).equalsIgnoreCase(f.name())).isPresent(); }
  @Override public Path opened(String[] args){ return Path.of(Windows.lastArgument()); }
  @Override public Optional<String> through(IconAssociation a){
    var ext= "."+a.extension();
    var listed= Stream.of(Windows.classes+ext, Windows.user+current+"Explorer\\FileExts\\"+ext).flatMap(k -> Windows.names(k+"\\OpenWithProgids").stream());
    return Stream.concat(Windows.asked(20, ext).stream(), listed).filter(p -> familyOf(p).equalsIgnoreCase(a.familyId().name()) && Windows.has(Windows.classes+p)).findFirst();
  }
  @Override public void openAsked(Path file){ Windows.openAsked(file); }
  @Override public Optional<String> ownQuestion(List<String> extensions){
    var text= "Windows asks you too, for most pictures, songs and videos. In its window, select the line with your new picture, then press \"Always\".";
    return extensions.stream().anyMatch(e -> List.of("Pictures", "Music", "Videos").contains(Types.kind(e).name())) ? Optional.of(text) : Optional.empty();
  }
  private static List<String> places(String extension){ return List.of(Windows.user+software+"Classes\\."+extension, Windows.user+current+"Explorer\\FileExts\\."+extension); }
  private static String familyOf(String progId){ return progId.replaceFirst("(?s)^([.]*[^.]*).*", "$1").toLowerCase(Locale.ROOT); }
  @Override public List<String> lists(String extension){
    var places= places(extension);
    var named= IntStream.range(0, 2).boxed().flatMap(i -> Windows.names(places.get(i)+"\\OpenWithProgids").stream().map(n -> i+n));
    var opens= Windows.asked(20, "."+extension).filter(p -> !p.equals("Unknown")).map(p -> "*"+p);
    return Stream.of(Windows.text(places.getFirst(), "").map(t -> "="+t).stream(), named, opens.stream()).flatMap(s -> s).filter(l -> !familyOf(l.substring(1)).equals(Library.mine.name())).toList();
  }
  private static boolean isOpened(String extension, String line){ return Windows.asked(20, "."+extension).filter(p -> p.equalsIgnoreCase(line.substring(1))).isPresent(); }
  @Override public Optional<String> relist(String extension, List<String> lists){
    var places= places(extension);
    var there= lists.stream().filter(l -> l.matches("[=*01].+") && Windows.has(Windows.classes+l.substring(1))).toList();
    for (var l : there){
      var name= l.substring(1);
      if (l.startsWith("=") && Windows.text(places.getFirst(), "").isEmpty()){ Windows.write(places.getFirst(), "", name); }
      if (l.matches("[01].+")){ Windows.write(places.get(l.charAt(0) - '0')+"\\OpenWithProgids", name, ""); }
    }
    var used= places.getLast()+"\\OpenWithList";
    Windows.names(used).stream().filter(n -> Windows.text(used, n).equals(Optional.of("file_association_opener.exe"))).forEach(n -> {
      Windows.remove(used, n);
      var left= Windows.text(used, "MRUList").orElse("").replace(n, "");
      if (left.isEmpty()){ Windows.remove(used, "MRUList"); }
      else{ Windows.write(used, "MRUList", left); }
    });
    Windows.typesChanged();
    var lost= there.stream().filter(l -> l.startsWith("*") && !isOpened(extension, l)).findFirst();
    lost.ifPresent(l -> {
      Windows.write(places.getFirst(), "", l.substring(1));
      Windows.typesChanged();
    });
    return lost.filter(l -> !isOpened(extension, l)).map(l -> familyOf(l.substring(1)));
  }
  @Override public Set<Path> personalFolders(){
    return Stream.of("B4BFCC3A-DB2C-424C-B029-7FE99A87C641", "FDD39AD0-238F-46AF-ADB4-6C85480369C7", "374DE290-123F-4565-9164-39C4925E467B", "33E28130-4E1E-4676-835A-98395C3BC3BB", "4BD8D571-6D19-48D3-BE97-422220080E43", "18989B1D-99B5-455B-841C-AB7C74E4DDFC")
      .flatMap(i -> Windows.folder(i).stream()).collect(Collectors.toCollection(LinkedHashSet::new));
  }
  @Override public Path ownFolder(){ return local.resolve("FileAssociationManager"); }
  @Override public boolean prefersDark(){ return Windows.number(Windows.user+current+"Themes\\Personalize", "AppsUseLightTheme").equals(Optional.of(0)); }
  @Override public boolean prefersStill(){ return !Windows.isAnimated(); }
  @Override public void dressed(JFrame frame){
    var title= frame.getTitle();
    var name= title+" "+java.util.UUID.randomUUID();
    frame.setTitle(name);
    Windows.title(name, 20, Look.dark ? 1 : 0);
    Windows.title(name, 35, Integer.reverseBytes(Look.t.top().getRGB()) >>> 8);
    Windows.title(name, 36, Integer.reverseBytes(Look.t.soft().getRGB()) >>> 8);
    frame.setTitle(title);
  }
  private static final class Found{
    final Path path;
    final List<String> names= new ArrayList<>();
    final Set<Clue> clues= EnumSet.noneOf(Clue.class);
    final Set<String> claims= new TreeSet<>();
    int uses;
    Found(Path path){ this.path = path; }
  }
  @Override public List<Program> programs(List<IconAssociation> associations){
    var res= new ConcurrentHashMap<Path,Found>();
    associations.forEach(a -> a.program().ifPresent(p -> {
      var known= found(res, aliasOf.getOrDefault(p.javaPath(), p.javaPath()), Clue.opensFiles);
      known.claims.add(a.extension().name());
      if (aliasOf.containsKey(p.javaPath())){ known.clues.add(Clue.store); }
    }));
    declared(res);
    shortcuts().forEach((name, target) -> found(res, target, Clue.menu).names.add(name));
    Stream.concat(known("App Paths", ""), known("Uninstall", "DisplayIcon")).flatMap(t -> started(t).stream()).forEach(p -> found(res, p, Clue.installed));
    ProcessHandle.allProcesses().flatMap(p -> p.info().command().stream()).flatMap(c -> path(c).stream()).distinct().forEach(p -> found(res, aliasOf.getOrDefault(p, p), Clue.running));
    used(res);
    alone(inFolders(), res.keySet()).forEach(p -> found(res, p, Clue.folder));
    var inUse= associations.stream().collect(Collectors.toMap(IconAssociation::extension, IconAssociation::program, (a, _) -> a)).values().stream().flatMap(p -> p.stream()).map(p -> aliasOf.getOrDefault(p.javaPath(), p.javaPath())).collect(Collectors.toSet());
    return distinct(inUse, res.values().parallelStream().filter(this::useful).map(f -> new Program(f.path, clean(f.names.stream().min(Comparator.comparingInt(String::length)).orElseGet(() -> programName(f.path))), Set.copyOf(f.clues), Set.copyOf(f.claims), f.uses)).toList());
  }
  private static String clean(String name){ return name.replaceAll("(?i) - shortcut|[(](r|tm)[)]|[\\u00AE\\u2122]| executable$", "").strip(); }
  private static List<Program> distinct(Set<Path> inUse, List<Program> all){
    var evidence= Comparator.comparingInt((Program p) -> p.clues().size() + p.claims().size() + p.uses());
    var named= all.stream().collect(Collectors.groupingBy(p -> p.name().toLowerCase(Locale.ROOT))).values();
    return named.stream().flatMap(l -> l.stream().anyMatch(p -> inUse.contains(p.path())) ? l.stream().filter(p -> inUse.contains(p.path())) : l.stream().max(evidence).stream()).toList();
  }
  private static List<Path> alone(List<Path> programs, Set<Path> known){
    var homes= known.stream().map(Path::getParent).filter(p -> p != null && p.getNameCount() > 1).collect(Collectors.toSet());
    var others= programs.stream().filter(p -> Stream.iterate(p.getParent(), q -> q != null, Path::getParent).noneMatch(homes::contains) && homes.stream().noneMatch(h -> p.getParent().getNameCount() > 1 && h.startsWith(p.getParent())));
    var main= others.filter(p -> !service.matcher(Types.base(p)).matches()).collect(Collectors.groupingBy(Path::getParent, Collectors.maxBy(Comparator.comparingLong(p -> p.toFile().length()))));
    return main.values().stream().flatMap(Optional::stream).filter(p -> !isMicrosoft(p)).toList();
  }
  private static boolean isMicrosoft(Path program){ return Windows.about(program.toString(), "CompanyName").filter(c -> c.startsWith("Microsoft")).isPresent(); }
  private static Found found(Map<Path,Found> all, Path program, Clue clue){
    var res= all.computeIfAbsent(program, Found::new);
    res.clues.add(clue);
    return res;
  }
  private boolean useful(Found f){
    if (trouble(f.path).isPresent() || Set.of("file_association_opener", "file_association_manager", "iexplore").contains(Types.base(f.path))){ return false; }
    var opens= f.claims.stream().filter(c -> !Types.isReserved(c)).toList();
    if (f.path.startsWith(system)){ return opens.stream().anyMatch(Types.types::containsKey); }
    if (!opens.isEmpty()){ return true; }
    var isService= service.matcher(Types.base(f.path)).matches() || f.clues.equals(Set.of(Clue.running)) || f.clues.equals(Set.of(Clue.installed)) && isMicrosoft(f.path);
    return !isService && !isAlias(f.path) && isExe(f.path) && hasWindows(f.path);
  }
  private static boolean hasWindows(Path exe){
    try (var file= FileChannel.open(exe)){
      var start= ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
      file.read(start, 0);
      var header= start.getInt(0x3C);
      if (header < 0 || header + 94 > start.position()){ return false; }
      return start.getInt(header) == 0x4550 && start.getShort(header + 92) == 2;
    }
    catch (IOException _){ return false; }
  }
  private static Optional<Path> path(String text){
    try{ return Optional.of(Path.of(text)).filter(Path::isAbsolute); }
    catch (InvalidPathException _){ return Optional.empty(); }
  }
  private static Optional<Path> started(String command){
    var text= Windows.expanded(command);
    var quote= quoted.matcher(text);
    if (quote.matches()){ return path(quote.group(1)); }
    var end= text.toLowerCase(Locale.ROOT).indexOf(".exe");
    return end < 0 ? Optional.empty() : path(text.substring(0, end + 4).strip());
  }
  private static Optional<Path> opener(String progId){ return Windows.text(Windows.classes+progId+"\\shell\\open\\command", "").flatMap(WindowsDesk::started); }
  private static void declared(Map<Path,Found> all){
    for (var root : List.of(Windows.machine, Windows.user)){
      for (var name : Windows.names(root+software+"RegisteredApplications")){
        var place= Windows.text(root+software+"RegisteredApplications", name).map(p -> root+p+"\\FileAssociations").orElse(root);
        Windows.names(place).forEach(ext -> Windows.text(place, ext).flatMap(WindowsDesk::opener).ifPresent(p -> found(all, p, Clue.declared).claims.add(name(ext))));
      }
    }
    for (var name : Windows.keys(Windows.classes+"Applications")){
      opener("Applications\\"+name).ifPresent(p -> Windows.names(Windows.classes+"Applications\\"+name+"\\SupportedTypes").forEach(ext -> found(all, p, Clue.declared).claims.add(name(ext))));
    }
  }
  private static String name(String ext){ return ext.replaceFirst("^[.]", "").toLowerCase(Locale.ROOT); }
  private static Map<String,Path> shortcuts(){
    var places= Stream.of("A77F5D77-2E2B-44C3-A6A2-ABA601054A51", "0139D44E-6AFE-49F2-8690-3DAFCAE6FFB8", "B4BFCC3A-DB2C-424C-B029-7FE99A87C641", "C4AA340D-F20F-4863-AFEF-F87EF2E6BA25", "9E3995AB-1F9C-4F13-B827-48B24B6C7174").flatMap(i -> Windows.folder(i).stream());
    var end= System.nanoTime() + 4_000_000_000L;
    var links= places.flatMap(p -> below(p, 5, "lnk", end).stream()).toList();
    return links.stream().flatMap(l -> Shortcut.read(l).filter(Shortcut::plain).filter(s -> isExe(s.target())).stream().map(s -> Map.entry(plain(l), s.target()))).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a));
  }
  private static Stream<String> known(String list, String value){
    return Stream.of(Windows.machine+software, Windows.machine+software+"WOW6432Node\\", Windows.user+software).map(root -> root+"Microsoft\\Windows\\CurrentVersion\\"+list).flatMap(key -> Windows.keys(key).stream().flatMap(k -> Windows.text(key+"\\"+k, value).stream()));
  }
  private static void used(Map<Path,Found> all){
    var root= Windows.user+current+"Explorer\\UserAssist\\";
    for (var k : Windows.keys(root.substring(0, root.length() - 1))){
      for (var name : Windows.names(root+k+"\\Count")){
        var uses= Windows.bytes(root+k+"\\Count", name).filter(b -> b.length >= 72).map(b -> MemorySegment.ofArray(b).get(ValueLayout.JAVA_INT_UNALIGNED, 4)).orElse(0);
        var plain= name.chars().map(WindowsDesk::turned).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
        var known= plain.matches("[{][0-9A-Fa-f-]{36}[}]\\\\.*") ? Windows.folder(plain.substring(1, 37)).map(f -> f+plain.substring(38)) : Optional.of(plain);
        known.flatMap(WindowsDesk::path).ifPresent(p -> (Types.extension(p).equals("lnk") ? target(p) : Optional.of(p)).filter(t -> isExe(t)).ifPresent(t -> {
          var f= found(all, aliasOf.getOrDefault(t, t), Clue.used);
          f.uses = Math.max(f.uses, uses);
        }));
      }
    }
  }
  private static Optional<Path> target(Path link){ return Files.isRegularFile(link) ? Shortcut.read(link).map(Shortcut::target) : Optional.empty(); }
  private static int turned(int c){
    if (c >= 'a' && c <= 'z'){ return 'a' + (c - 'a' + 13)%26; }
    return c >= 'A' && c <= 'Z' ? 'A' + (c - 'A' + 13)%26 : c;
  }
  private static List<Path> inFolders(){
    var program= Stream.of("905E63B6-C1BF-494E-B29C-65B732D3D21A", "7C5A40EF-A0FB-4BFC-874A-C0F2E0B9FA8E", "5CD7AEE2-2219-4A67-B85D-6C9CE15660CB", "374DE290-123F-4565-9164-39C4925E467B", "B4BFCC3A-DB2C-424C-B029-7FE99A87C641").flatMap(i -> Windows.folder(i).stream()).toList();
    var users= Path.of(System.getProperty("user.home"));
    var drives= StreamSupport.stream(FileSystems.getDefault().getRootDirectories().spliterator(), false).filter(d -> Windows.isFixed(d.toString()));
    var tops= drives.flatMap(d -> entries(d).stream()).filter(p -> !p.startsWith(system) && !users.startsWith(p) && program.stream().noneMatch(q -> q.startsWith(p))).filter(p -> !hidden(p)).toList();
    var places= known("Uninstall", "InstallLocation").map(t -> Windows.expanded(t).replace("\"", "")).flatMap(t -> path(t).stream()).filter(p -> p.getNameCount() > 0 && !p.startsWith(system)).toList();
    var downloads= Windows.folder("374DE290-123F-4565-9164-39C4925E467B");
    var end= System.nanoTime() + 6_000_000_000L;
    return Stream.of(program, tops, places, List.of(users.resolve("scoop").resolve("apps"))).flatMap(List::stream).parallel().flatMap(p -> below(p, 4, "exe", end).stream()).filter(p -> !downloads.equals(Optional.of(p.getParent()))).distinct().toList();
  }
  private static boolean hidden(Path p){
    try{ return Files.isHidden(p) || p.getFileName().toString().startsWith("$"); }
    catch (IOException _){ return true; }
  }
  static List<Path> below(Path top, int depth, String extension, long end){
    var res= new ArrayList<Path>();
    try{
      Files.walkFileTree(top, Set.of(), depth, new SimpleFileVisitor<Path>(){
        @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes){
          if (Types.extension(file).equals(extension) && attributes.isRegularFile()){ res.add(file); }
          return System.nanoTime() < end ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
        }
        @Override public FileVisitResult visitFileFailed(Path file, IOException e){ return FileVisitResult.CONTINUE; }
        @Override public FileVisitResult postVisitDirectory(Path dir, IOException e){ return FileVisitResult.CONTINUE; }
      });
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return res;
  }
}

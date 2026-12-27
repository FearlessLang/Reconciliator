package fileassociationmanager;

import java.awt.Desktop;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.desktop.QuitStrategy;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.JFrame;

import fileassociations.FamilyId;
import fileassociations.IconAssociation;

import fileassociationmanager.Program.Clue;

final class MacDesk implements Desk{
  private static final Path home= Path.of(System.getProperty("user.home"));
  private static final Path system= Path.of("/System");
  private static final Path shared= Path.of("/Applications");
  private static final Map<Path,Optional<Path>> apps= new ConcurrentHashMap<>();
  private static boolean isApp(Path file){ return Types.extension(file).equals("app"); }
  private static Optional<Path> app(Path program){
    return apps.computeIfAbsent(program, _ -> Stream.iterate(program, p -> p != null, Path::getParent).filter(MacDesk::isApp).findFirst().filter(a -> Mac.executable(a).equals(Optional.of(program))));
  }
  private static Path shell(Path program){ return app(program).orElse(program); }
  @Override public Image typeIcon(String extension, int size){ return Mac.typeIcon(extension, size); }
  @Override public String typeName(String extension){ return Mac.typeName(extension).orElse("Document"); }
  @Override public Image programIcon(Path program, int size){
    var icon= Types.extension(program).equals("ico") ? Mac.picture(program, size) : Optional.of(shell(program)).filter(Files::exists).map(p -> Mac.icon(p, size));
    return icon.<Image>map(i -> i).orElseGet(() -> Pic.of("symbol/question").at(size));
  }
  @Override public String programName(Path program){ return Mac.name(shell(program)).replaceFirst("[.]app$", ""); }
  @Override public Optional<String> openerName(String through){ return Optional.empty(); }
  @Override public Path present(Path program, String through){ return program; }
  @Override public Path pickable(Path program){ return isApp(program) ? Mac.executable(program).orElse(program) : program; }
  @Override public Optional<String> through(Path program){ return app(program).filter(a -> Mac.declares(a, "CFBundleDocumentTypes")).map(Path::toString); }
  @Override public Optional<String> through(IconAssociation a){ return through(a.program().orElseThrow().javaPath()); }
  @Override public Optional<String> trouble(Path program){
    if (!Files.isRegularFile(program)){ return Optional.of("There is no program at this place any more."); }
    return through(program).map(_ -> "Only macOS gives files to this app. The packaged File Association Manager can ask macOS to do so.");
  }
  @Override public boolean isProgram(Path file){
    if (!Files.isRegularFile(file) || !Files.isExecutable(file)){ return false; }
    try (var in= Files.newInputStream(file)){
      var start= ByteBuffer.allocate(4).put(in.readNBytes(4)).getInt(0);
      return start >>> 16 == 0x2321 || Set.of(0xCAFEBABE, 0xCFFAEDFE, 0xCEFAEDFE).contains(start);
    }
    catch (IOException _){ return false; }
  }
  @Override public Optional<Path> chosenProgram(){ return chosen("Choose a program", shared, (_, _) -> true); }
  @Override public Optional<Path> chosenPicture(){ return chosen("Choose a picture", home.resolve("Pictures"), (_, n) -> Set.of("png", "svg", "jpg", "jpeg", "gif", "bmp", "ico", "tif", "tiff").contains(Types.extension(Path.of(n)))); }
  private static Optional<Path> chosen(String title, Path start, FilenameFilter filter){
    System.setProperty("apple.awt.use-file-dialog-packages", "true");
    var dialog= new FileDialog(Frame.getFrames()[0], title);
    dialog.setDirectory(start.toString());
    dialog.setFilenameFilter(filter);
    dialog.setVisible(true);
    dialog.dispose();
    return Stream.of(dialog.getFiles()).map(f -> f.toPath()).findFirst();
  }
  private static void run(String... command){
    try{ new ProcessBuilder(command).inheritIO().start(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static String answer(String... command){
    try{ return new String(new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start().getInputStream().readAllBytes(), StandardCharsets.UTF_8); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  @Override public void open(Path file){ run("/usr/bin/open", file.toString()); }
  @Override public void openThrough(Path file, String through){ run("/usr/bin/open", "-a", through, file.toString()); }
  @Override public void shown(Path file){ run("/usr/bin/open", "-R", file.toString()); }
  @Override public void openAsked(Path file){
    run("/usr/bin/osascript", "-e", "on run {f}", "-e", "set a to choose application with prompt \"Which program opens this file?\" as alias", "-e", "do shell script \"/usr/bin/open -a \" & quoted form of POSIX path of a & \" \" & quoted form of f", "-e", "end run", file.toString());
  }
  @Override public Image iconOf(IconAssociation a, int size){ return typeIcon(a.extension().name(), size); }
  @Override public Path opened(String[] args){ return Path.of(args[0]); }
  @Override public Path ownFolder(){ return home.resolve("Library", "Application Support", "FileAssociationManager"); }
  @Override public void examples() throws IOException{
    for (var v : List.of("_v1", "_v2", "_v3")){ for (var kind : List.of("text_viewer", "byte_viewer")){ Demo.viewer(kind, Demo.program(kind+v)); } }
    Demo.viewer("text_viewer", Demo.program("other_viewer_v3"));
  }
  @Override public void folders(Rectangle where){
    var high= where.height*56/100;
    var bottom= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getBounds().height - where.y - where.height;
    MacFolders.write(Demo.folder, Map.of(Demo.files.getFileName().toString(), new Rectangle(where.x, bottom + where.height - high, where.width, high), Demo.programs.getFileName().toString(), new Rectangle(where.x, bottom, where.width, where.height - high)));
    answer("/usr/bin/open", Demo.programs.toString(), Demo.files.toString());
    Desktop.getDesktop().requestForeground(false);
  }
  @Override public void foldersClosed(){
    var finders= ProcessHandle.allProcesses().filter(p -> p.info().command().equals(Optional.of("/System/Library/CoreServices/Finder.app/Contents/MacOS/Finder"))).toList();
    Thread.startVirtualThread(() -> {
      while (Files.exists(Demo.folder) && finders.stream().anyMatch(ProcessHandle::isAlive)){ LockSupport.parkNanos(5_000_000L); }
      Demo.gone(Demo.folder);
    });
  }
  @Override public boolean asksToo(String extension){ return false; }
  private MacUndo undoing(){ return new MacUndo(ownFolder().resolve("kept")); }
  @Override public List<String> keep(Draft d, List<IconAssociation> all){ return undoing().keep(d, all); }
  @Override public void settled(List<String> kept){ undoing().settled(kept); }
  @Override public void back(List<String> kept){ undoing().back(kept); }
  @Override public boolean isKept(){ return !undoing().kept().isEmpty(); }
  @Override public void undo(){
    ProcessHandle.allProcesses().filter(p -> p.info().command().map(Path::of).filter(Demo::isExample).isPresent()).forEach(ProcessHandle::destroyForcibly);
    foldersClosed();
    undoing().undo();
  }
  @Override public boolean prefersDark(){ return Mac.isDark(); }
  @Override public boolean prefersStill(){ return Mac.isStill(); }
  @Override public void dressed(JFrame frame){
    frame.getRootPane().putClientProperty("apple.awt.transparentTitleBar", true);
    frame.getRootPane().putClientProperty("apple.awt.windowTitleVisible", false);
    frame.setBackground(Look.t.top());
    Desktop.getDesktop().setQuitStrategy(QuitStrategy.CLOSE_ALL_WINDOWS);
  }
  @Override public List<Program> programs(List<IconAssociation> associations){
    var claims= associations.stream().filter(a -> a.program().isPresent()).collect(Collectors.groupingBy(a -> a.program().get().javaPath(), Collectors.mapping(a -> a.extension().name(), Collectors.toSet())));
    var installed= Stream.of(shared, home.resolve("Applications")).flatMap(p -> appsIn(p, 4)).flatMap(a -> Mac.executable(a).stream()).collect(Collectors.toSet());
    var running= ProcessHandle.allProcesses().flatMap(p -> p.info().command().stream()).map(c -> Path.of(c)).collect(Collectors.toSet());
    var all= Stream.concat(claims.keySet().stream(), installed.stream()).distinct().toList().parallelStream().filter(p -> isUseful(p, claims.getOrDefault(p, Set.of())));
    return distinct(all.map(p -> program(p, claims.getOrDefault(p, Set.of()), installed.contains(p), running.contains(p))).toList());
  }
  private Program program(Path path, Set<String> claims, boolean installed, boolean running){
    var uses= app(path).map(Mac::uses).orElse(0);
    var clues= EnumSet.noneOf(Clue.class);
    if (!claims.isEmpty()){ clues.add(Clue.declared); }
    if (installed){ clues.add(Clue.installed); }
    if (running){ clues.add(Clue.running); }
    if (uses > 0){ clues.add(Clue.used); }
    return new Program(path, programName(path), clues, claims, uses);
  }
  private static boolean isUseful(Path program, Set<String> claims){
    if (!Files.isRegularFile(program) || Set.of("file_association_opener", "file_association_manager").contains(Types.base(program))){ return false; }
    if (claims.stream().anyMatch(c -> Types.types.containsKey(c) && !Types.isReserved(c))){ return true; }
    return !program.startsWith(system) && (!claims.isEmpty() || !Mac.declares(shell(program), "LSUIElement") && !Mac.declares(shell(program), "LSBackgroundOnly"));
  }
  private static List<Program> distinct(List<Program> all){
    var named= all.stream().collect(Collectors.groupingBy(Program::name)).values();
    return named.stream().flatMap(l -> l.stream().filter(p -> !p.claims().isEmpty() || l.stream().allMatch(q -> q.claims().isEmpty()))).toList();
  }
  private static Stream<Path> appsIn(Path folder, int depth){
    if (isApp(folder)){ return Stream.of(folder); }
    if (depth == 0 || !Files.isDirectory(folder)){ return Stream.of(); }
    try (var s= Files.list(folder)){ return s.toList().stream().flatMap(p -> appsIn(p, depth - 1)); }
    catch (IOException _){ return Stream.of(); }
  }
}

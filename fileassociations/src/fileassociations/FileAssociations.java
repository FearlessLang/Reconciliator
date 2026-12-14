package fileassociations;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

public record FileAssociations(
    Refused refused,
    NotAble notAble,
    ReservedExtension reservedExtension,
    NoProgram noProgram,
    NoPicture noPicture,
    BiFunction<Path,Integer,Optional<byte[]>> svgToPng,
    Predicate<List<Objective>> ask){
  public interface Refused{ RuntimeException of(FamilyId familyId, List<Objective> asked); }
  public interface NotAble{ RuntimeException of(FamilyId familyId, List<Objective> objectives, List<Path> notWritable, List<Extension> blocked); }
  public interface ReservedExtension{ RuntimeException of(FamilyId familyId, Objective objective); }
  public interface NoProgram{ RuntimeException of(FamilyId familyId, Objective objective); }
  public interface NoPicture{ RuntimeException of(FamilyId familyId, Objective objective, String wrong); }
  public static final String openedByDesk= "OpenedByDesk";
  public static final List<Extension> reservedExtensions= Stream.of("http", "https", "htm", "html", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "app", "pkg", "mpkg", "desktop", "sh", "run", "appimage", "deb", "rpm", "snap", "flatpak", "flatpakref").map(Extension::new).toList();
  static Path lockFile= Util.isLinux() ? Path.of(Optional.ofNullable(System.getenv("XDG_RUNTIME_DIR")).orElseThrow(() -> new Error("Broken Environment")), "fileassociations.lock")
    : Util.isWindows() ? Path.of(System.getenv("LOCALAPPDATA"), "fileassociations.lock") : Path.of(System.getProperty("user.home"), "Library", "Caches", "fileassociations.lock");
  static final Desk desk= Util.isWindows() ? new WindowsAssociations() : Util.isLinux() ? new LinuxAssociations() : new MacAssociations();
  private static final Object monitor= new Object();
  public static FamilyId familyId(String name){
    Util.check(name.matches("[a-z]{1,24}"), "The FamilyId \""+name+"\" is not valid: a FamilyId is 1 to 24 lowercase letters from a to z.");
    return new FamilyId(name);
  }
  public FileAssociations{ if (GraphicsEnvironment.isHeadless()){ throw new Error("FileAssociations needs a desk with a screen, and this Java runtime is headless."); } }
  public void setExtensions(FamilyId familyId, List<Objective> silent, List<Objective> asked){
    var all= Util.push(silent, asked);
    distinct(all.stream().map(Objective::extension).toList());
    var icons= locked(() -> todo(familyId, made(familyId, all)));
    if (icons.isEmpty()){ return; }
    var question= asked.stream().filter(icons::containsKey).toList();
    if (!question.isEmpty() && !ask.test(question)){ throw refused.of(familyId, question); }
    locked(() -> able(familyId, List.copyOf(icons.keySet()), desk.commit(familyId, icons)));
  }
  private Map<Objective,List<byte[]>> made(FamilyId familyId, List<Objective> objectives){
    objectives.stream().filter(o -> reservedExtensions.contains(o.extension())).findFirst().ifPresent(o -> { throw reservedExtension.of(familyId, o); });
    objectives.stream().filter(o -> !runnable(o.program())).findFirst().ifPresent(o -> { throw noProgram.of(familyId, o); });
    var res= new LinkedHashMap<Objective,List<byte[]>>();
    for (var o : objectives){
      var icon= desk.madeIcon(this, o.picture());
      if (icon.isEmpty()){ throw noPicture.of(familyId, o, Images.wrong(o.picture()).orElse("can not be turned into an icon")); }
      res.put(o, icon.get());
    }
    return res;
  }
  private Map<Objective,List<byte[]>> todo(FamilyId familyId, Map<Objective,List<byte[]>> made){
    var inEffect= desk.inEffect(familyId);
    var icons= new LinkedHashMap<>(made);
    icons.keySet().removeIf(o -> inEffect.contains(Kept.of(o)) && Arrays.equals(Util.joined(made.get(o)), desk.icon(familyId, Kept.of(o))));
    if (!icons.isEmpty()){ able(familyId, List.copyOf(icons.keySet()), desk.obstacles(familyId, icons)); }
    return icons;
  }
  private static boolean runnable(Path program){ return Files.isRegularFile(program) && Files.isExecutable(program); }
  private List<Objective> able(FamilyId familyId, List<Objective> objectives, Desk.Obstacles obstacles){
    if (!obstacles.none()){ throw notAble.of(familyId, objectives, obstacles.notWritable(), obstacles.blocked().stream().flatMap(b -> Extension.read(b).stream()).toList()); }
    return objectives;
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    var names= extensions.stream().map(Extension::name).toList();
    locked(() -> able(familyId, under(familyId, names::contains), desk.release(familyId, names::contains)));
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> able(familyId, under(familyId, _ -> true), desk.eradicate(familyId))); }
  private static List<Objective> under(FamilyId familyId, Predicate<String> gone){
    return desk.stored(familyId).stream().filter(k -> gone.test(k.extension())).flatMap(k -> Extension.read(k.extension()).map(e -> new Objective(e, k.program(), k.picture())).stream()).sorted(Comparator.comparing(Objective::extension)).toList();
  }
  public List<IconAssociation> associations(){ return locked(() -> desk.families().stream().flatMap(FileAssociations::iconAssociations).toList()); }
  private static Stream<IconAssociation> iconAssociations(FamilyId f){
    return desk.inEffect(f).stream().sorted(Comparator.comparing(Kept::extension)).map(k -> new IconAssociation(f, k.extension(), k.program(), new AbstractIcon(desk.icon(f, k))));
  }
  private static void distinct(List<Extension> extensions){
    var twice= extensions.stream().filter(e -> extensions.indexOf(e) != extensions.lastIndexOf(e)).findFirst();
    twice.ifPresent(e -> { throw new IllegalArgumentException("The extension \""+e.name()+"\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once."); });
  }
  static <T> T locked(Supplier<T> body){
    synchronized (monitor){
      try (var ch= FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE); var _= ch.lock()){ return body.get(); }
      catch (IOException e){ throw new UncheckedIOException(e); }
    }
  }
}

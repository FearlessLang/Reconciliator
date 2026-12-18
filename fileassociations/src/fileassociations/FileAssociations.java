package fileassociations;

import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

public record FileAssociations(
    Refused refused,
    NotAble notAble,
    ReservedExtension reservedExtension,
    NoPicture noPicture,
    NoScreen noScreen,
    Function<Path,Optional<Svg>> svg,
    Predicate<List<Objective>> ask){
  public interface Refused{ RuntimeException of(FamilyId familyId, List<Objective> asked); }
  public interface NotAble{ RuntimeException of(FamilyId familyId, List<Path> notWritable, List<String> blocked); }
  public interface ReservedExtension{ RuntimeException of(FamilyId familyId, Objective objective); }
  public interface NoPicture{ RuntimeException of(FamilyId familyId, Objective objective, Wrong wrong); }
  public enum Wrong{ missing, unreadable, neitherSvgNorPng, undecodable, notSquare }
  public interface NoScreen{ RuntimeException of(); }
  public record Svg(double width, double height, IntFunction<byte[]> png){}
  public static final String openedByDesk= "OpenedByDesk";
  public static final List<Extension> reservedExtensions= Stream.of("http", "https", "htm", "html", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "app", "pkg", "mpkg", "desktop", "sh", "run", "appimage", "deb", "rpm", "snap", "flatpak", "flatpakref").map(Extension::new).toList();
  static final Desk desk= Util.isWindows() ? new WindowsAssociations() : Util.isLinux() ? new LinuxAssociations() : new MacAssociations();
  private static final Object monitor= new Object();
  public static FilePath path(Path javaPath){ return new FilePath(Util.bytes(javaPath)); }
  public static FamilyId familyId(String name){
    Util.check(name.matches("[a-z]{1,24}"), "The FamilyId \""+name+"\" is not valid: a FamilyId is 1 to 24 lowercase letters from a to z.");
    return new FamilyId(name);
  }
  public void setExtensions(FamilyId familyId, List<Objective> silent, List<Objective> asked){
    var all= Util.push(silent, asked);
    distinct(all.stream().map(Objective::extension).toList());
    locked(() -> set(familyId, all, asked));
  }
  private Desk.Obstacles set(FamilyId familyId, List<Objective> all, List<Objective> asked){
    var icons= todo(familyId, made(familyId, all));
    if (icons.isEmpty()){ return null; }
    var question= asked.stream().filter(icons::containsKey).toList();
    if (!question.isEmpty() && !ask.test(question)){ throw refused.of(familyId, question); }
    return able(familyId, desk.commit(familyId, icons));
  }
  private Map<Objective,List<byte[]>> made(FamilyId familyId, List<Objective> objectives){
    objectives.stream().filter(o -> reservedExtensions.contains(o.extension())).findFirst().ifPresent(o -> { throw reservedExtension.of(familyId, o); });
    var res= new LinkedHashMap<Objective,List<byte[]>>();
    for (var o : objectives){
      var icon= desk.madeIcon(this, o.picture().javaPath());
      if (icon.isEmpty()){ throw noPicture.of(familyId, o, Images.wrong(this, o.picture().javaPath()).orElseThrow()); }
      res.put(o, icon.get());
    }
    return res;
  }
  private Map<Objective,List<byte[]>> todo(FamilyId familyId, Map<Objective,List<byte[]>> made){
    var inEffect= desk.inEffect(familyId);
    var icons= new LinkedHashMap<>(made);
    icons.keySet().removeIf(o -> inEffect.contains(Kept.of(o)) && Arrays.equals(Util.joined(made.get(o)), desk.icon(familyId, Kept.of(o))));
    if (!icons.isEmpty()){ able(familyId, desk.obstacles(familyId, icons)); }
    return icons;
  }
  private Desk.Obstacles able(FamilyId familyId, Desk.Obstacles obstacles){
    if (!obstacles.none()){ throw notAble.of(familyId, obstacles.notWritable(), obstacles.blocked()); }
    return obstacles;
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    var names= extensions.stream().map(Extension::name).toList();
    locked(() -> able(familyId, desk.release(familyId, names::contains)));
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> able(familyId, desk.eradicate(familyId))); }
  public List<IconAssociation> associations(){ return locked(() -> desk.families().stream().sorted(Comparator.comparing(FamilyId::name)).flatMap(FileAssociations::iconAssociations).toList()); }
  private static Stream<IconAssociation> iconAssociations(FamilyId f){
    return desk.inEffect(f).stream().sorted(Comparator.comparing(Kept::extension)).map(k -> new IconAssociation(f, k.extension(), k.program(), new AbstractIcon(desk.icon(f, k))));
  }
  private static void distinct(List<Extension> extensions){
    var twice= extensions.stream().filter(e -> extensions.indexOf(e) != extensions.lastIndexOf(e)).findFirst();
    twice.ifPresent(e -> { throw new IllegalArgumentException("The extension \""+e.name()+"\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once."); });
  }
  <T> T locked(Supplier<T> body){
    if (GraphicsEnvironment.isHeadless()){ throw noScreen.of(); }
    synchronized (monitor){ return body.get(); }
  }
}

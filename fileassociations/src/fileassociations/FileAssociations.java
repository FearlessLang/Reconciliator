package fileassociations;

import java.awt.GraphicsEnvironment;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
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
    NoOpener noOpener,
    Function<Path,Optional<Svg>> svg,
    Predicate<List<Objective>> ask){
  public interface Refused{ RuntimeException of(FamilyId familyId, List<Objective> asked); }
  public interface NotAble{ RuntimeException of(FamilyId familyId, List<Path> notWritable, List<String> blocked); }
  public interface ReservedExtension{ RuntimeException of(FamilyId familyId, Objective objective); }
  public interface NoPicture{ RuntimeException of(FamilyId familyId, Objective objective, Wrong wrong); }
  public enum Wrong{ missing, unreadable, neitherSvgNorPng, undecodable, notSquare }
  public interface NoScreen{ RuntimeException of(); }
  public interface NoOpener{ RuntimeException of(); }
  public record Svg(double width, double height, IntFunction<byte[]> png){}
  public static final List<Extension> reservedExtensions= Stream.of("http", "https", "htm", "html", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "app", "pkg", "mpkg", "desktop", "sh", "run", "appimage", "deb", "rpm", "snap", "flatpak", "flatpakref", "exe", "com", "bat", "cmd", "lnk", "pif", "scr", "cpl", "msi", "msix", "msixbundle", "appx", "appxbundle", "appinstaller", "ps1", "vbs", "vbe", "js", "jse", "wsf", "wsh", "hta", "msc", "msp", "msu", "application", "diagcab", "xbap", "psc1", "url", "website", "scf", "reg", "webloc", "inetloc", "fileloc", "afploc", "ftploc", "mailloc", "newsloc", "vncloc", "textclipping", "pictclipping", "sndclipping", "command", "tool", "terminal", "ipa").map(Extension::new).toList();
  static final Desk desk= Util.isWindows() ? new WindowsAssociations() : Util.isLinux() ? new LinuxAssociations() : new MacAssociations();
  private static final Object monitor= new Object();
  static Supplier<Optional<Map<String,String>>> opener= desk::opener;
  private static final List<String> reservedNames= List.of("dyn", "public", "activatableclasses", "allfilesystemobjects", "appid", "applications", "audiocd", "clsid", "desktopbackground", "directory", "drive", "dvd", "extensions", "folder", "installer", "interface", "libraryfolder", "mime", "netserver", "netshare", "network", "packagedcom", "printers", "protocols", "record", "systemfileassociations", "typelib", "unknown", "virtualstore");
  public static FilePath path(Path javaPath){ return new FilePath(Util.bytes(javaPath)); }
  public static FamilyId familyId(String name){
    Util.check(name.matches("[a-z]+") && !reservedNames.contains(name));
    return new FamilyId(name);
  }
  public static Extension extension(String name){
    Util.check(name.matches("[a-z0-9]+"));
    return new Extension(name);
  }
  public void setExtensions(FamilyId familyId, List<Objective> silent, List<Objective> asked){
    var all= Util.push(silent, asked);
    distinct(all.stream().map(Objective::extension).toList());
    locked(() -> set(familyId, all, asked));
  }
  private Desk.Change set(FamilyId familyId, List<Objective> all, List<Objective> asked){
    var icons= made(familyId, all);
    var inEffect= desk.inEffect(familyId);
    icons.keySet().removeIf(o -> inEffect.contains(new Desk.Shown(o.extension().name(), o.program(), ByteBuffer.wrap(Util.joined(icons.get(o))))));
    if (icons.isEmpty()){ return null; }
    var change= able(familyId, desk.toSet(familyId, icons));
    var question= asked.stream().filter(icons::containsKey).toList();
    confirmed(familyId, icons.keySet().stream().filter(o -> !question.contains(o) && desk.needsPerson(familyId, o)).map(o -> o.extension().name()).toList());
    if (question.isEmpty()){ return change.done(); }
    if (!ask.test(question)){ throw refused.of(familyId, question); }
    var permitted= able(familyId, desk.toSet(familyId, icons));
    confirmed(familyId, desk.unconfirmed(familyId, icons));
    return permitted.done();
  }
  private void confirmed(FamilyId familyId, List<String> not){ if (!not.isEmpty()){ throw notAble.of(familyId, List.of(), not); } }
  private Map<Objective,List<byte[]>> made(FamilyId familyId, List<Objective> objectives){
    objectives.stream().filter(o -> reservedExtensions.contains(o.extension())).findFirst().ifPresent(o -> { throw reservedExtension.of(familyId, o); });
    var icons= new HashMap<FilePath,List<byte[]>>();
    var res= new LinkedHashMap<Objective,List<byte[]>>();
    objectives.forEach(o -> res.put(o, icons.computeIfAbsent(o.picture(), p -> desk.madeIcon(Images.drawn(svg, p.javaPath(), wrong -> noPicture.of(familyId, o, wrong))))));
    return res;
  }
  private Desk.Change able(FamilyId familyId, Desk.Change change){
    if (!change.able()){ throw notAble.of(familyId, change.notWritable(), change.blocked()); }
    return change;
  }
  public void releaseExtensions(FamilyId familyId, List<Extension> extensions){
    distinct(extensions);
    var names= extensions.stream().map(Extension::name).toList();
    locked(() -> able(familyId, desk.toRelease(familyId, names::contains, false)).done());
  }
  public void eradicateAll(FamilyId familyId){ locked(() -> able(familyId, desk.toRelease(familyId, _ -> true, true)).done()); }
  public List<IconAssociation> associations(){ return locked(() -> desk.associations().stream().sorted(Comparator.comparing(a -> a.extension().name())).toList()); }
  public List<Extension> knownExtensions(){ return associations().stream().map(IconAssociation::extension).distinct().toList(); }
  private static void distinct(List<Extension> extensions){ Util.check(extensions.stream().distinct().count() == extensions.size()); }
  <T> T locked(Supplier<T> body){
    if (GraphicsEnvironment.isHeadless()){ throw noScreen.of(); }
    synchronized (monitor){ return desk.call(opener.get().orElseThrow(noOpener::of), body); }
  }
}

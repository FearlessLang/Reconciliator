package fileassociations;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import fileassociations.Desk.Change;
import fileassociations.Desk.Shown;

final class LinuxData{
  static final List<Integer> sizes= List.of(16, 22, 24, 32, 48, 64, 128, 256);
  private static final String header= "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\">\n";
  private static final String defaults= "[Default Applications]";
  private static final Pattern ownEntry= Pattern.compile("(.+)_[0-9a-f]{16}[.]desktop");
  private static final Pattern globElement= Pattern.compile("<glob\\b[^>]*>");
  private static final Pattern iconElement= Pattern.compile("<(generic-)?icon\\b[^>]*?\\bname=[\"']([^\"']*)[\"'][^>]*>");
  private static final Pattern packaged= Pattern.compile("[ \\t]*(<mime-type\\b[^>]*/>|<mime-type\\b(?:(?!<mime-type\\b|</mime-info>).)*?(?:</mime-type>|(?=<mime-type\\b|</mime-info>)))[ \\t]*\\n?", Pattern.DOTALL);
  record Glob(int weight, String type, String pattern, boolean suffix){
    static Optional<Glob> of(int weight, String type, String desk, boolean exact){
      var pattern= Util.lower(desk);
      if (exact && !pattern.equals(desk)){ return Optional.empty(); }
      var suffix= pattern.startsWith("*") && pattern.chars().skip(1).noneMatch(c -> "*?[".indexOf(c) >= 0);
      return Optional.of(new Glob(weight, type, suffix ? pattern.substring(1) : pattern, suffix));
    }
    static Stream<Glob> built(String line){
      var g= List.of(line.strip().split(":"));
      if (line.startsWith("#") || g.size() < 3 || !g.get(0).matches("100|[1-9]?[0-9]")){ return Stream.empty(); }
      return of(Integer.parseInt(g.get(0)), g.get(1), decoded(g.get(2)), true).stream();
    }
    boolean matches(String e){
      var name= "x."+e;
      return suffix ? name.endsWith(pattern) : compiled().filter(p -> p.matcher(name).matches()).isPresent();
    }
    private Optional<Pattern> compiled(){
      try{ return Optional.of(Pattern.compile(regex())); }
      catch (PatternSyntaxException _){ return Optional.empty(); }
    }
    private String regex(){
      var res= new StringBuilder();
      for (var c : pattern.replace("[!", "[^").toCharArray()){ res.append(wildcard(c)); }
      return res.toString();
    }
    private static String wildcard(char c){
      return switch (c){
        case '*' -> ".*";
        case '?' -> ".";
        case '[', ']', '-', '^' -> String.valueOf(c);
        default -> Character.isLetterOrDigit(c) ? String.valueOf(c) : "\\"+c;
      };
    }
    Optional<String> extension(){ return Optional.of(pattern).filter(p -> suffix && p.length() > 1 && p.startsWith(".")).map(p -> p.substring(1)); }
  }
  record Rule(Glob glob, Optional<Path> pack){
    boolean removable(String e){ return pack.isPresent() && glob.extension().equals(Optional.of(e)); }
  }
  record Choice(Path file, String section, String line, String key){
    List<String> values(){ return line.indexOf('=') < 0 ? List.of() : split(line.substring(line.indexOf('=') + 1).strip()).toList(); }
    String written(){ return line.substring(0, Math.max(line.indexOf('='), 0)).strip(); }
    boolean names(){ return section.equals(defaults) || section.equals("[Added Associations]"); }
    String of(List<String> values){ return line.substring(0, line.indexOf('=')).strip()+"="+Util.join(values, ";", line.strip().endsWith(";") ? ";" : ""); }
    Optional<String> without(Predicate<String> gone){
      if (values().stream().noneMatch(gone)){ return Optional.of(line); }
      return Optional.of(values().stream().filter(gone.negate()).toList()).filter(l -> !l.isEmpty()).map(this::of);
    }
  }
  record Item(String extension, FilePath program, String type, String icon, Path entry){}
  record Offer(String id, int level, int weight){
    Offer above(){ return new Offer(id, onKde5() ? 1 : level + 1, weight); }
    Offer with(Offer o){ return new Offer(id, level, Math.max(weight, o.weight)); }
  }

  final Map<Path,byte[]> write= new LinkedHashMap<>();
  final Set<Path> delete= new LinkedHashSet<>();
  final Map<Path,Path> links= new LinkedHashMap<>();
  final Map<Path,byte[]> launchers= new LinkedHashMap<>();
  private final Set<String> blocked= new LinkedHashSet<>();
  private final List<Path> appDirs= appDirs();
  private final List<Path> choiceFiles= choiceFiles();
  private final Map<String,Boolean> starts= new LinkedHashMap<>();
  private Map<String,Path> ids= null;
  private Map<String,Path> masks= null;
  private Map<String,Path> offered= null;
  private Map<List<Object>,List<String>> listed= null;
  private Map<String,List<String>> typesOf= null;
  private final Map<String,List<Offer>> offers= new LinkedHashMap<>();
  private Map<String,List<String>> parents= null;
  private List<Choice> choices= null;
  private List<Choice> heeded= null;
  private Map<List<Object>,List<Choice>> heard= null;
  private List<Rule> rules= null;
  private Map<String,String> aliases= null;
  private Set<String> declared= null;
  private final Map<Path,List<String>> icons= new LinkedHashMap<>();

  private byte[] content(Path p){ return delete.contains(p) ? new byte[0] : Optional.ofNullable(write.get(p)).orElseGet(() -> Util.content(p)); }
  private String text(Path p){ return new String(content(p), StandardCharsets.ISO_8859_1); }
  private List<String> lines(Path p){ return text(p).lines().toList(); }
  private boolean exists(Path p){ return write.containsKey(p) || !delete.contains(p) && Files.exists(p, LinkOption.NOFOLLOW_LINKS); }
  private void put(Path p, byte[] bytes){
    delete.remove(p);
    write.remove(p);
    if (!Files.exists(p) || !Arrays.equals(Util.content(p), bytes)){ write.put(p, bytes); }
    changed();
  }
  private void put(Path p, String text){ put(p, latin(text)); }
  private void gone(Path p){
    write.remove(p);
    links.remove(p);
    if (Files.exists(p, LinkOption.NOFOLLOW_LINKS)){ delete.add(p); }
    changed();
  }
  private void changed(){ ids= null; offered= null; listed= null; offers.clear(); starts.clear(); choices= null; heeded= null; heard= null; rules= null; }

  Change change(FamilyId f, Runnable commit){
    var unread= Stream.of(places(f), Stream.of(data("applications/mimeinfo.cache")), write.keySet().stream()).flatMap(x -> x).filter(LinuxData::closed);
    if (write.isEmpty() && delete.isEmpty() && links.isEmpty() && launchers.isEmpty()){ return new Change(unread.toList(), List.copyOf(blocked), commit); }
    var fixed= Stream.concat(mimes().stream().flatMap(m -> Stream.of(m, m.resolve("application"))), Stream.of(data("applications/mimeinfo.cache")));
    var paths= Stream.of(write.keySet(), delete, links.keySet()).flatMap(Set::stream).flatMap(p -> Stream.of(p, p.getParent()));
    var starts= launchers.keySet().stream().filter(l -> Files.exists(l) ? !Arrays.equals(Util.content(l), launchers.get(l)) || !Files.isExecutable(l) : !Util.changeable(l));
    var tooLong= Stream.concat(write.keySet().stream(), links.keySet().stream()).filter(p -> fileName(p).length() > 255);
    return new Change(Stream.of(Stream.concat(fixed, paths).filter(p -> !Util.changeable(p)), starts, unread, tooLong).flatMap(x -> x).distinct().toList(), List.copyOf(blocked), commit);
  }
  private Stream<Path> places(FamilyId f){
    var folders= Stream.of("mime/packages", "applications").map(LinuxData::data);
    var icons= Stream.concat(sizes.stream().map(s -> iconFile(s, "x")), themed("x").keySet().stream()).map(Path::getParent);
    var files= Stream.concat(Stream.of(packageFile(f)), Stream.concat(entriesOf(f).stream(), choiceFiles.stream()).filter(p -> p.startsWith(dataHome()) || p.startsWith(configHome())));
    return Stream.of(folders, icons, files).flatMap(x -> x);
  }
  private static boolean closed(Path p){
    var there= Stream.iterate(p, Path::getParent).filter(Files::exists).findFirst().orElseThrow();
    return there.equals(p) ? !Files.isReadable(p) : Files.isDirectory(there) && !Files.isExecutable(there);
  }
  boolean unchanged(){ return write.isEmpty() && delete.isEmpty() && links.isEmpty() && launchers.keySet().stream().allMatch(Files::exists); }
  List<Path> mimes(){ return mimeDirs().stream().filter(m -> m.equals(data("mime")) || Stream.concat(write.keySet().stream(), delete.stream()).anyMatch(p -> p.getParent().equals(m.resolve("packages")))).toList(); }

  LinuxData set(FamilyId f, Map<Objective,List<byte[]>> pictures){
    var before= opened(planned());
    for (var o : pictures.keySet()){
      var type= only(f, o.extension().name()).filter(t -> whole(t, o, pictures));
      if (type.isEmpty()){ blocked.add(o.extension().name()); continue; }
      associate(f, o, pictures.get(o), type.get());
    }
    unused();
    var set= pictures.keySet().stream().map(o -> o.extension().name()).toList();
    var moved= unstable(before, set::contains, new HashSet<>());
    var after= opened(planned());
    set.stream().filter(e -> after.containsKey(e) && rivalled(after.get(e).getLast(), id -> nameOf(id).equals(f.stored))).forEach(blocked::add);
    moved.forEach(e -> {
      var same= set.stream().filter(x -> after.get(x).getFirst().equals(after.get(e).getFirst())).toList();
      blocked.addAll(same.isEmpty() ? set : same);
    });
    return this;
  }
  private List<Glob> planned(){ return rules().stream().map(Rule::glob).toList(); }
  private Stream<String> moved(Map<String,List<String>> before, Map<String,List<String>> after, Predicate<String> named){
    return before.keySet().stream().filter(e -> !named.test(e) && !e.contains(".") && after.containsKey(e) && !after.get(e).getFirst().equals(before.get(e).getFirst()));
  }
  private List<String> unstable(Map<String,List<String>> before, Predicate<String> named, Set<String> pinned){
    var moved= moved(before, opened(planned()), named).toList();
    var next= moved.stream().filter(e -> !pinned.contains(e) && pinned(before.get(e))).toList();
    pinned.addAll(next);
    return next.isEmpty() ? moved : unstable(before, named, pinned);
  }
  private boolean pinned(List<String> opener){
    var there= ids().containsKey(opener.getFirst());
    if (there){ choose(opener.getLast(), List.of(opener.getFirst())); }
    return there;
  }
  private void unpinned(Set<String> types, Predicate<String> freed){
    var before= opened(planned());
    for (var c : List.copyOf(heeded())){
      var type= shared(c.key());
      if (c.values().size() != 1 || c.line().strip().endsWith(";") || !c.section().equals(defaults) || !c.file().startsWith(configHome()) || chain(type).stream().skip(1).noneMatch(t -> types.stream().map(this::shared).anyMatch(t::equals))){ continue; }
      var id= c.values().getFirst();
      if (ranked(type).stream().filter(n -> !n.equals(id)).anyMatch(this::starts) || appDirs.stream().flatMap(d -> offering(d, type)).anyMatch(id::equals)){ continue; }
      var text= text(c.file());
      rewrite(x -> x.equals(c) ? Optional.empty() : Optional.of(x.line()));
      if (moved(before, opened(planned()), freed).findAny().isEmpty()){ unpinned(types, freed); return; }
      put(c.file(), text);
    }
  }
  private Optional<String> only(FamilyId f, String e){
    var all= rules().stream().filter(r -> r.glob().matches(e)).toList();
    var fixed= all.stream().filter(r -> !r.removable(e)).toList();
    var kept= (fixed.isEmpty() ? all : fixed).stream().map(Rule::glob).toList();
    var found= winner(kept).or(() -> fixed.isEmpty() ? kept.stream().max(Comparator.comparingInt(Glob::weight)).map(Glob::type) : Optional.empty());
    if (found.isEmpty() && !fixed.isEmpty()){ return found; }
    all.stream().filter(r -> r.removable(e) && !found.equals(Optional.of(r.glob().type()))).forEach(r -> withoutGlob(r.pack().get(), r.glob().type(), e));
    if (found.isEmpty()){ add(packageFile(f), element(typeOf(f, e), glob(e), "")); return Optional.of(typeOf(f, e)); }
    return fixed.isEmpty() && extensions(found.get()).size() > 1 ? Optional.of(apart(found.get(), e)) : found;
  }
  private boolean whole(String type, Objective o, Map<Objective,List<byte[]>> pictures){
    Predicate<Objective> same= x -> x.program().equals(o.program()) && Arrays.equals(pictures.get(x).getLast(), pictures.get(o).getLast());
    return extensions(type).stream().allMatch(e -> pictures.keySet().stream().filter(x -> x.extension().name().equals(e)).anyMatch(same));
  }
  private String apart(String type, String e){
    var packs= rules().stream().filter(r -> r.glob().type().equals(type) && r.removable(e)).map(r -> r.pack().get()).distinct().toList();
    var pack= packs.getFirst();
    var res= typeOf(family(packName(pack)), e);
    var opening= ranked(type);
    var icon= iconOf(pack, type).orElseGet(() -> iconName(type));
    packs.forEach(p -> withoutGlob(p, type, e));
    add(pack, element(res, glob(e)+"<sub-class-of type=\""+type+"\"/>", icon));
    if (!opening.isEmpty()){ choose(res, opening); }
    return res;
  }
  private void associate(FamilyId f, Objective o, List<byte[]> pngs, String type){
    var e= Stream.concat(extensions(type).stream(), Stream.of(o.extension().name())).min(Comparator.naturalOrder()).get();
    var picture= Util.hash(pngs.getLast());
    var icon= inName(f.stored)+"_"+inName(e)+"_"+picture;
    var pack= packageFile(f);
    var earlier= iconOf(pack, type).filter(n -> extensionOf(f, n+".png").equals(Optional.of(e)));
    if (iconsIn(pack).containsKey(type)){ edit(pack, type, x -> withIcon(x, icon)); }
    else{ add(pack, element(type, "", icon)); }
    var entry= child(data("applications"), inName(f.stored)+"_"+Util.hash(Util.joined(List.of(o.program().bytes(), latin(picture))))+".desktop");
    entriesOf(f).stream().filter(x -> !x.equals(entry) && ownEntry.matcher(fileName(x)).matches()).forEach(x -> untyped(x, type::equals));
    var types= Stream.concat(raw(entry).filter(t -> !named(t).equals(type)), Stream.of(type)).distinct().sorted().toList();
    put(entry, entryText(o.program(), entry, types, iconOf(pack, named(types.getFirst())).orElse(icon)));
    if (!execable(o.program().bytes())){ launchers.put(launcher(entry), Util.launcher(o.program(), "\"$@\"")); }
    var mine= idsOf(f);
    rewrite(c -> c.key().equals(type) ? c.without(mine::contains) : Optional.of(c.line()));
    choose(type, List.of(fileName(entry)));
    var names= Stream.concat(Stream.of(icon), earlier.stream()).distinct().toList();
    var used= Stream.concat(names.stream(), iconsIn(pack).values().stream().flatMap(Optional::stream)).collect(Collectors.toSet());
    iconFiles(f).filter(p -> extensionOf(f, fileName(p)).equals(Optional.of(e)) && !used.contains(fileName(p).replaceFirst("[.]png$", ""))).forEach(this::gone);
    names.forEach(n -> pictured(n, pngs));
    active(type);
  }
  private void pictured(String icon, List<byte[]> pngs){
    sizes.forEach(s -> put(iconFile(s, icon), pngs.get(sizes.indexOf(s))));
    themed(icon).forEach((link, target) -> { delete.remove(link); if (!linked(link, target)){ links.put(link, target); } });
  }
  private static boolean linked(Path link, Path target){ return Files.isSymbolicLink(link) && Util.of(() -> Files.readSymbolicLink(link)).equals(target); }

  LinuxData release(FamilyId f, Predicate<String> gone, boolean everything){
    var packs= mimeDirs().stream().map(m -> child(m.resolve("packages"), f.stored+".xml")).filter(this::exists).toList();
    var entries= entriesOf(f);
    var mine= idsOf(f);
    var chosen= choices().stream().filter(c -> c.values().stream().anyMatch(mine::contains)).map(Choice::key);
    Predicate<String> ours= t -> t.startsWith(typesOf(f));
    var own= Stream.concat(packs.stream().flatMap(p -> elements(p).map(LinuxData::typeIn)), choices().stream().map(Choice::key).filter(ours));
    var before= opened(planned());
    var types= Stream.of(own, entries.stream().flatMap(this::types), chosen).flatMap(t -> t).map(this::named).distinct().toList();
    for (var t : types){
      var known= Stream.concat(extensions(t).stream(), Stream.of(t).filter(ours).map(x -> Util.lower(fromName(x.substring(typesOf(f).length()))))).distinct().toList();
      var exts= known.isEmpty() ? packs.stream().flatMap(p -> iconOf(p, t).stream()).flatMap(n -> extensionOf(f, n+".png").stream()).distinct().toList() : known;
      var made= ours.test(t) || known.isEmpty() && exts.stream().anyMatch(e -> t.matches("application/x-[^.]+[.]"+inName(e)));
      if (everything || !exts.isEmpty() && exts.stream().allMatch(gone)){ dropped(f, t, packs, entries, mine, made); continue; }
      var some= exts.stream().filter(gone).toList();
      var used= entries.stream().anyMatch(p -> types(p).anyMatch(t::equals)) || choices().stream().anyMatch(c -> c.names() && c.key().equals(t) && c.values().stream().anyMatch(mine::contains));
      if (used){ blocked.addAll(some); continue; }
      some.forEach(e -> packs.stream().filter(p -> globsIn(p, t).anyMatch(g -> g.extension().equals(Optional.of(e)))).forEach(p -> { heir(f, t, e); withoutGlob(p, t, e); }));
    }
    unused();
    iconFiles(f).filter(p -> everything || extensionOf(f, fileName(p)).filter(gone).isPresent()).forEach(this::gone);
    if (everything){ erased(f, packs, mine, ours); }
    var freed= before.entrySet().stream().filter(x -> everything ? mine.contains(x.getValue().getFirst()) : gone.test(x.getKey())).map(Map.Entry::getKey).collect(Collectors.toSet());
    unstable(before, freed::contains, new HashSet<>());
    unpinned(new HashSet<>(types), freed::contains);
    opened(planned()).forEach((e, opener) -> { if (gone.test(e) && nameOf(opener.getFirst()).equals(f.stored)){ passed(f, e, opener, gone); } });
    if (!unstable(before, freed::contains, new HashSet<>()).isEmpty()){ blocked.addAll(freed); }
    return this;
  }
  private void passed(FamilyId f, String e, List<String> opener, Predicate<String> gone){
    var type= opener.getLast();
    var next= offers(shared(type)).stream().map(Offer::id).filter(id -> starts(id) && !nameOf(id).equals(f.stored)).findFirst();
    if (next.isEmpty() || !Util.changeable(ids().get(opener.getFirst())) || !extensions(type).stream().allMatch(gone)){ blocked.add(e); return; }
    choose(type, List.of(next.get()));
  }
  private void erased(FamilyId f, List<Path> packs, Set<String> mine, Predicate<String> ours){
    packs.forEach(this::gone);
    entriesOf(f).forEach(this::gone);
    Util.entries(data("applications")).stream().filter(p -> behind(p).isPresent() && nameOf(fileName(p)+".desktop").equals(f.stored)).forEach(this::gone);
    rewrite(c -> ours.test(c.key()) ? Optional.empty() : c.without(mine::contains));
  }
  private void dropped(FamilyId f, String type, List<Path> packs, List<Path> entries, Set<String> mine, boolean made){
    entries.forEach(x -> untyped(x, type::equals));
    rewrite(c -> c.key().equals(type) ? c.without(mine::contains) : Optional.of(c.line()));
    var declared= packs.stream().flatMap(p -> globsIn(p, type)).flatMap(g -> g.extension().stream()).distinct().toList();
    declared.forEach(e -> heir(f, type, e));
    packs.forEach(p -> edit(p, type, _ -> ""));
    if (made){ forgotten(type); }
    active(type);
  }
  private void heir(FamilyId f, String type, String e){
    var opening= ranked(type);
    var next= opening.stream().map(LinuxData::nameOf).filter(n -> !n.equals(f.stored)).findFirst().map(LinuxData::family);
    if (next.isEmpty() || rules().stream().anyMatch(r -> r.glob().type().equals(type) && r.glob().matches(e) && r.pack().map(LinuxData::packName).filter(f.stored::equals).isEmpty())){ return; }
    var pack= packageFile(next.get());
    var moved= typeOf(next.get(), e);
    var icon= iconOf(pack, type).orElseGet(() -> copied(next.get(), e, iconName(type)));
    edit(pack, type, _ -> "");
    edit(pack, moved, _ -> "");
    add(pack, element(moved, glob(e), icon));
    packs(data("mime")).stream().filter(p -> Util.changeable(p) && !p.equals(pack) && !p.equals(packageFile(f))).forEach(p -> iconOf(p, type).ifPresent(n -> { edit(p, moved, _ -> ""); add(p, hidden(element(moved, "", n))); }));
    ids().values().stream().filter(x -> Util.changeable(x) && types(x).anyMatch(type::equals)).toList().forEach(x -> typed(x, Util.push(raw(x).toList(), List.of(moved))));
    choose(moved, opening);
  }
  private String copied(FamilyId f, String e, String icon){
    if (iconContent(sizes.getLast(), icon).length == 0){ return icon; }
    var res= inName(f.stored)+"_"+inName(e)+"_"+Util.hash(iconContent(sizes.getLast(), icon));
    pictured(res, sizes.stream().map(s -> iconContent(s, icon)).toList());
    return res;
  }
  private void forgotten(String type){
    ids().values().stream().filter(x -> Util.changeable(x) && types(x).anyMatch(type::equals)).toList().forEach(x -> untyped(x, type::equals));
    rewrite(c -> c.key().equals(type) ? Optional.empty() : Optional.of(c.line()));
    packs(data("mime")).stream().filter(Util::changeable).forEach(p -> edit(p, type, x -> globsIn(x).findAny().isPresent() ? x : ""));
  }
  private void active(String type){
    var packs= packs(data("mime")).stream().filter(p -> Util.changeable(p) && elements(p).anyMatch(x -> typeIn(x).equals(type))).toList();
    var first= ranked(type).stream().findFirst().map(LinuxData::nameOf).stream().flatMap(n -> packs.stream().filter(p -> packName(p).equals(n) && iconOf(p, type).isPresent())).findFirst();
    var chosen= first.or(() -> packs.stream().filter(p -> globsIn(p, type).findAny().isPresent()).findFirst()).or(() -> packs.stream().filter(p -> ranked(type).stream().map(LinuxData::nameOf).noneMatch(packName(p)::equals)).reduce((_, p) -> p));
    packs.forEach(p -> edit(p, type, x -> Optional.of(p).equals(chosen) ? shown(x) : hidden(x)));
  }
  private static String shown(String element){
    var icon= iconIn(element);
    return icon.isEmpty() || iconElement.matcher(element).results().anyMatch(r -> r.group(1) == null) ? element : withIcon(element, icon.get());
  }
  private static String hidden(String element){
    var icons= iconElement.matcher(element).results().toList();
    var icon= icons.stream().filter(r -> r.group(1) == null).findFirst();
    if (icon.isEmpty()){ return element; }
    var generic= icons.stream().anyMatch(r -> r.group(1) != null && r.group(2).equals(icon.get().group(2)));
    return element.replace(icon.get().group(), generic ? "" : "<generic-icon name=\""+icon.get().group(2)+"\"/>");
  }

  private List<Rule> rules(){
    if (rules != null){ return rules; }
    var res= new ArrayList<Rule>();
    for (var m : mimeDirs()){
      var home= m.equals(data("mime"));
      var open= home || Util.changeable(m.resolve("packages")) && Util.changeable(m.resolve("globs2"));
      var packs= open ? packs(m) : List.<Path>of();
      for (var p : packs){
        var pack= Optional.of(p).filter(Util::changeable);
        elements(p).flatMap(LinuxData::globsIn).forEach(g -> res.add(new Rule(g, pack)));
      }
      if (home){ continue; }
      var known= open ? listed(m.resolve("packages"), ".xml").stream().flatMap(p -> elements(new String(Util.content(p), StandardCharsets.ISO_8859_1))).flatMap(LinuxData::globsIn).map(g -> g.type()+" "+g.pattern()).collect(Collectors.toSet()) : Set.<String>of();
      built(m).filter(g -> !known.contains(g.type()+" "+g.pattern())).forEach(g -> res.add(new Rule(g, Optional.empty())));
    }
    rules= res;
    return res;
  }
  private static Stream<Glob> built(Path mime){ return Util.lines(mime.resolve("globs2")).stream().flatMap(Glob::built); }
  static List<Glob> allGlobs(){ return mimeDirs().stream().flatMap(LinuxData::built).toList(); }
  private static boolean onKde(){ return LinuxAssociations.variables.containsKey("KDE_SESSION_VERSION"); }
  private static boolean onKde5(){ return "5".equals(LinuxAssociations.variables.get("KDE_SESSION_VERSION")); }
  static Optional<String> winner(List<Glob> matching){
    var types= matching.stream().map(Glob::type).distinct().toList();
    if (types.size() == 1){ return Optional.of(types.getFirst()); }
    if (!onKde()){ return Optional.empty(); }
    var top= matching.stream().mapToInt(Glob::weight).max().orElse(0);
    return Optional.of(matching.stream().filter(g -> g.weight() == top).map(Glob::type).distinct().toList()).filter(t -> t.size() == 1).map(List::getFirst);
  }
  private List<String> extensions(String type){ return rules().stream().filter(r -> shared(r.glob().type()).equals(shared(type))).flatMap(r -> r.glob().extension().stream()).distinct().toList(); }

  private List<Path> packs(Path mime){
    var dir= mime.resolve("packages");
    var made= write.keySet().stream().filter(p -> p.getParent().equals(dir));
    return Stream.concat(listed(dir, ".xml").stream().filter(p -> !delete.contains(p)), made).distinct().sorted().toList();
  }
  private Stream<String> elements(Path pack){ return elements(text(pack)); }
  private static Stream<String> elements(String text){ return packaged.matcher(text).results().map(r -> r.group(1)); }
  private static String typeIn(String element){ return Pattern.compile("<mime-type\\b[^>]*?\\btype=[\"']([^\"']*)[\"']").matcher(element).results().map(r -> r.group(1)).findFirst().orElse(""); }
  private static Stream<Glob> globsIn(String element){ return globElement.matcher(element).results().map(MatchResult::group).flatMap(g -> globIn(typeIn(element), g).stream()); }
  private static Optional<Glob> globIn(String type, String glob){
    var weight= attribute(glob, "weight").filter(w -> w.matches("100|[1-9]?[0-9]")).map(Integer::parseInt).orElse(50);
    return attribute(glob, "pattern").flatMap(p -> Glob.of(weight, type, plain(decoded(p)), attribute(glob, "case-sensitive").equals(Optional.of("true"))));
  }
  private static Optional<String> attribute(String element, String name){ return Pattern.compile("\\b"+name+"=[\"']([^\"']*)[\"']").matcher(element).results().map(r -> r.group(1)).findFirst(); }
  private Stream<Glob> globsIn(Path pack, String type){ return elements(pack).filter(x -> typeIn(x).equals(type)).flatMap(LinuxData::globsIn); }
  private static Optional<String> iconIn(String element){
    var icons= iconElement.matcher(element).results().toList();
    return icons.stream().filter(r -> r.group(1) == null).findFirst().or(() -> icons.stream().findFirst()).map(r -> r.group(2)).filter(n -> !n.isEmpty());
  }
  private Map<String,Optional<String>> iconsIn(Path pack){ return elements(pack).collect(Collectors.toMap(LinuxData::typeIn, LinuxData::iconIn, (a, _) -> a, LinkedHashMap::new)); }
  private Optional<String> iconOf(Path pack, String type){ return iconsIn(pack).getOrDefault(type, Optional.empty()); }
  private static String glob(String e){ return "<glob pattern=\"*."+new String(Util.utf8(e.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")), StandardCharsets.ISO_8859_1)+"\"/>"; }
  private static String plain(String xml){ return xml.replace("&apos;", "'").replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&"); }
  private static String decoded(String latin){ return new String(latin(latin), StandardCharsets.UTF_8); }
  private static String element(String type, String body, String icon){ return withIcon("<mime-type type=\""+type+"\">"+body+"</mime-type>", icon); }
  private static String withIcon(String element, String icon){
    var bare= iconElement.matcher(element).replaceAll("");
    var open= bare.endsWith("</mime-type>") ? bare.substring(0, bare.length() - "</mime-type>".length()) : bare.replaceFirst("\\s*/>$", ">");
    return open+(icon.isEmpty() ? "" : "<icon name=\""+icon+"\"/><generic-icon name=\""+icon+"\"/>")+"</mime-type>";
  }
  private void add(Path pack, String element){
    var text= text(pack);
    var base= text.contains("</mime-info>") ? text : header+"</mime-info>\n";
    var at= base.lastIndexOf("</mime-info>");
    put(pack, base.substring(0, at)+"  "+element+"\n"+base.substring(at));
  }
  private void edit(Path pack, String type, UnaryOperator<String> change){
    var text= text(pack);
    var res= packaged.matcher(text).replaceAll(r -> Matcher.quoteReplacement(typeIn(r.group(1)).equals(type) ? changed(r, change.apply(r.group(1))) : r.group()));
    if (res.equals(text)){ return; }
    if (elements(res).findAny().isEmpty()){ gone(pack); return; }
    put(pack, res);
  }
  private static String changed(MatchResult r, String element){ return element.isEmpty() ? "" : r.group().replace(r.group(1), element); }
  private void withoutGlob(Path pack, String type, String e){
    Predicate<String> named= g -> globIn(type, g).flatMap(Glob::extension).equals(Optional.of(e));
    var own= type.equals(typeOf(family(packName(pack)), e));
    edit(pack, type, x -> own ? "" : globElement.matcher(x).replaceAll(r -> Matcher.quoteReplacement(named.test(r.group()) ? "" : r.group())));
    if (own){ forgotten(type); }
  }

  private Map<String,Path> ids(){
    if (ids != null){ return ids; }
    var all= appDirs.stream().flatMap(d -> entries(d).sorted().map(p -> Map.entry(idOf(d, p), p))).filter(x -> !onKde() || !says(x.getValue(), "Hidden", "true") && starts(x.getValue())).toList();
    masks= new LinkedHashMap<>();
    all.forEach(x -> masks.putIfAbsent(x.getKey(), x.getValue()));
    var res= new LinkedHashMap<String,Path>();
    var usable= all.stream().filter(x -> onKde() || says(x.getValue(), "Type", "Application")).toList();
    usable.stream().filter(x -> starts(x.getValue())).forEach(x -> res.putIfAbsent(x.getKey(), x.getValue()));
    usable.forEach(x -> res.putIfAbsent(x.getKey(), x.getValue()));
    ids= res;
    return res;
  }
  private Stream<Path> entries(Path dir){ return Stream.concat(desktopFiles(dir).filter(p -> !delete.contains(p)), write.keySet().stream().filter(p -> p.startsWith(dir) && fileName(p).endsWith(".desktop"))).distinct(); }
  private List<Path> entriesOf(FamilyId f){ return appDirs.stream().flatMap(d -> entries(d).filter(p -> nameOf(idOf(d, p)).equals(f.stored))).toList(); }
  private Map<String,List<String>> index(Path dir){
    Predicate<Path> ours= p -> write.containsKey(p) || p.startsWith(data("applications")) && ownEntry.matcher(fileName(p)).matches();
    var next= entries(dir).filter(ours).sorted().toList();
    var changed= Stream.concat(next.stream(), delete.stream().filter(p -> p.startsWith(dir))).map(p -> idOf(dir, p)).collect(Collectors.toSet());
    var res= new TreeMap<String,List<String>>();
    Util.lines(dir.resolve("mimeinfo.cache")).stream().filter(l -> l.indexOf('=') > 0).forEach(l -> res.put(l.substring(0, l.indexOf('=')).strip(), new ArrayList<>(split(l.substring(l.indexOf('=') + 1).strip()).filter(id -> !changed.contains(id)).toList())));
    next.stream().filter(p -> !says(p, "Hidden", "true")).forEach(p -> raw(p).distinct().forEach(t -> res.computeIfAbsent(t, _ -> new ArrayList<>()).add(idOf(dir, p))));
    res.values().removeIf(List::isEmpty);
    return res;
  }
  Map<Path,String> indexes(){
    var changed= Stream.concat(write.keySet().stream(), delete.stream()).filter(p -> fileName(p).endsWith(".desktop")).toList();
    var dirs= appDirs.stream().filter(d -> changed.stream().anyMatch(p -> p.startsWith(d)) && Files.exists(d.resolve("mimeinfo.cache")));
    return Stream.concat(dirs, Stream.of(data("applications"))).distinct().collect(Collectors.toMap(d -> d.resolve("mimeinfo.cache"), d -> indexText(index(d))));
  }
  static String indexText(Map<String,List<String>> index){ return index.isEmpty() ? "" : index.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", "")); }
  private Set<String> idsOf(FamilyId f){
    var named= choices().stream().flatMap(c -> c.values().stream()).filter(n -> nameOf(n).equals(f.stored));
    return Stream.concat(ids().keySet().stream().filter(n -> nameOf(n).equals(f.stored)), named).collect(Collectors.toUnmodifiableSet());
  }
  private Stream<String> types(Path entry){ return raw(entry).map(this::named); }
  private Stream<String> raw(Path entry){ return value(lines(entry), "MimeType").stream().flatMap(LinuxData::split); }
  private static boolean sets(String line, String key){ return line.indexOf('=') > 0 && line.substring(0, line.indexOf('=')).strip().equals(key); }
  private static Optional<String> value(List<String> entry, String key){
    var res= Optional.<String>empty();
    var sections= new ArrayList<>(List.of(""));
    for (var l : entry){
      if (l.strip().startsWith("[")){ sections.add(l.strip()); }
      if (sections.getLast().equals("[Desktop Entry]") && sets(l, key)){ res= Optional.of(l.substring(l.indexOf('=') + 1).strip()); }
    }
    return res.filter(_ -> onKde() || sections.get(1).equals("[Desktop Entry]"));
  }
  private void untyped(Path entry, Predicate<String> dropped){
    if (types(entry).noneMatch(dropped)){ return; }
    typed(entry, raw(entry).filter(t -> !dropped.test(named(t))).toList());
  }
  private void unused(){
    for (var entry : entries(data("applications")).filter(p -> ownEntry.matcher(fileName(p)).matches() && raw(p).findAny().isEmpty()).toList()){
      if (choices().stream().anyMatch(c -> c.names() && c.values().contains(fileName(entry)))){ continue; }
      gone(entry);
      launchers.remove(launcher(entry));
      if (behind(launcher(entry)).isPresent()){ gone(launcher(entry)); }
    }
  }
  private void typed(Path entry, List<String> types){
    var own= ownEntry.matcher(fileName(entry)).matches();
    var next= own ? types.stream().sorted().toList() : types;
    var icon= own ? next.stream().flatMap(t -> iconOf(packageFile(family(nameOf(fileName(entry)))), named(t)).stream()).findFirst() : Optional.<String>empty();
    var res= lines(entry).stream().map(l -> sets(l, "MimeType") ? "MimeType="+Util.join(next.stream().map(t -> t+";"), "", "") : l.startsWith("Icon=") ? icon.map(n -> "Icon="+n).orElse(l) : l).toList();
    put(entry, Util.join(res, "\n", "\n"));
  }
  private static String entryText(FilePath program, Path entry, List<String> types, String icon){
    var name= new String(program.bytes(), StandardCharsets.UTF_8);
    var start= execable(program.bytes()) ? program.bytes() : Util.bytes(launcher(entry));
    return """
[Desktop Entry]
Type=Application
Name=%s
Icon=%s
NoDisplay=true
Exec=%s %%f
Terminal=false
MimeType=%s
""".formatted(new String(Util.utf8(name.substring(name.lastIndexOf('/') + 1).replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t").replaceFirst("^ ", "\\\\s")), StandardCharsets.ISO_8859_1), icon,
      ("\""+new String(start, StandardCharsets.ISO_8859_1).replaceAll("[\"`$\\\\]", "\\\\$0")+"\"").replace("%", "%%").replace("\\", "\\\\"), Util.join(types.stream().map(t -> t+";"), "", ""));
  }

  List<Choice> choices(){
    if (choices != null){ return choices; }
    var res= new ArrayList<Choice>();
    for (var file : choiceFiles){
      var section= "";
      for (var l : lines(file)){
        if (l.strip().startsWith("[")){ section = l.strip(); }
        res.add(new Choice(file, section, l, named(l.substring(0, Math.max(l.indexOf('='), 0)).strip())));
      }
    }
    choices= res;
    return res;
  }
  private List<Choice> heeded(){
    if (heeded == null){ heeded= List.copyOf(choices().stream().collect(Collectors.toMap(c -> List.of(c.file(), c.section(), c.written()), c -> c, (_, b) -> b, LinkedHashMap::new)).values()); }
    return heeded;
  }
  private void rewrite(Function<Choice,Optional<String>> rewrite){
    var all= choices();
    for (var file : choiceFiles){
      var before= all.stream().filter(c -> c.file().equals(file)).toList();
      var after= before.stream().map(rewrite).flatMap(Optional::stream).toList();
      if (after.equals(before.stream().map(Choice::line).toList())){ continue; }
      var left= Util.join(after, "\n", "\n").replaceAll("(?m)^\\[Default Applications\\][ \\t]*\n(?=\\[|\\z)", "");
      if (left.isBlank() && !Files.isSymbolicLink(file)){ gone(file); continue; }
      put(file, left);
    }
  }
  private boolean rivalled(String type, Predicate<String> own){
    var all= offers(shared(type)).stream().filter(o -> own.test(o.id()) || starts(o.id())).toList();
    var first= all.stream().limit(1).filter(o -> own.test(o.id())).findFirst();
    return first.isEmpty() || onKde() && all.stream().filter(o -> !own.test(o.id())).anyMatch(o -> o.level() == first.get().level() && o.weight() == first.get().weight());
  }
  private void choose(String type, List<String> first){
    var chosen= heeded().stream().filter(c -> c.file().startsWith(configHome()) && c.names() && c.key().equals(type)).map(Choice::file).findFirst();
    choose(type, first, chosen.orElse(configHome().resolve("mimeapps.list")));
    if (onKde() && rivalled(type, first.getFirst()::equals)){ choose(type, first, choiceFiles.getFirst()); }
  }
  private void choose(String type, List<String> first, Path file){
    var chosen= heeded().stream().filter(c -> c.file().equals(file) && c.section().equals(defaults) && c.key().equals(type)).findFirst();
    if (chosen.isPresent()){ rewrite(c -> Optional.of(c == chosen.get() ? c.of(Stream.concat(first.stream(), c.values().stream()).distinct().toList()) : c.line())); return; }
    var res= new ArrayList<>(lines(file));
    var at= res.stream().map(String::strip).toList().indexOf(defaults);
    var made= type+"="+String.join(";", first);
    res.addAll(at < 0 ? res.size() : at + 1, at < 0 ? List.of(defaults, made) : List.of(made));
    put(file, Util.join(res, "\n", "\n"));
  }
  private Map<String,Path> offered(){
    if (offered != null){ return offered; }
    ids();
    offered= new LinkedHashMap<>(masks);
    offered.entrySet().removeIf(x -> says(x.getValue(), "Hidden", "true") || onKde() && !shownOnKde(x.getValue()));
    listed= new LinkedHashMap<>();
    typesOf= new LinkedHashMap<>();
    for (var d : appDirs){
      var here= offered.entrySet().stream().filter(x -> x.getValue().startsWith(d)).collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, _) -> a, LinkedHashMap::new));
      if (onKde()){ here.forEach((id, p) -> highest(types(p).map(this::shared).distinct().toList()).forEach(t -> lists(d, t, id))); continue; }
      index(d).forEach((t, ids) -> ids.stream().filter(here::containsKey).forEach(id -> lists(d, t, id)));
    }
    return offered;
  }
  private Stream<String> highest(List<String> types){ return types.stream().filter(t -> chain(t).stream().skip(1).noneMatch(types::contains)); }
  private boolean shownOnKde(Path entry){
    var desks= List.of(LinuxAssociations.variables.getOrDefault("XDG_CURRENT_DESKTOP", "").split(":"));
    Function<String,List<String>> named= k -> value(lines(entry), k).stream().flatMap(LinuxData::split).toList();
    var only= named.apply("OnlyShowIn");
    return (only.isEmpty() || only.stream().anyMatch(desks::contains)) && named.apply("NotShowIn").stream().noneMatch(desks::contains);
  }
  private void lists(Path dir, String type, String id){
    var ids= listed.computeIfAbsent(List.of(dir, shared(type)), _ -> new ArrayList<>());
    if (ids.contains(id)){ return; }
    ids.add(id);
    typesOf.computeIfAbsent(id, _ -> new ArrayList<>()).add(shared(type));
  }
  private Stream<String> offering(Path dir, String type){
    offered();
    return listed.getOrDefault(List.of(dir, type), List.of()).stream();
  }
  private boolean says(Path entry, String key, String value){ return value(lines(entry), key).equals(Optional.of(value)); }
  private List<String> ranked(String type){ return offers(shared(type)).stream().filter(o -> o.level() == 0).map(Offer::id).toList(); }
  private List<Offer> offers(String type){
    if (!offers.containsKey(type)){
      offers.put(type, List.of());
      offers.put(type, onKde() ? offersOnKde(type) : offersOnGio(type));
    }
    return offers.get(type);
  }
  private List<Offer> offersOnKde(String type){
    var res= new LinkedHashMap<String,Offer>();
    var removed= new HashSet<String>();
    appDirs.stream().flatMap(d -> offering(d, type)).forEach(id -> res.put(id, new Offer(id, 0, onKde5() ? preference(ids().get(id)) : 1)));
    var weight= 1000;
    for (var f : choiceFiles.reversed()){
      var w= weight;
      heard(f, type, "[Added Associations]").forEach(c -> weighed(res, c, w));
      heard(f, type, "[Removed Associations]").filter(c -> c.written().equals(type)).flatMap(c -> c.values().stream()).forEach(id -> { removed.add(id); res.remove(id); });
      heard(f, type, defaults).forEach(c -> weighed(res, c, w + 25));
      weight += 50;
    }
    parents(type).stream().flatMap(p -> offers(p).stream()).filter(o -> !removed.contains(o.id())).forEach(o -> res.merge(o.id(), o.above(), Offer::with));
    return res.values().stream().sorted(Comparator.comparingInt(Offer::level).thenComparing(Comparator.comparingInt(Offer::weight).reversed())).toList();
  }
  private int preference(Path entry){ return value(lines(entry), "InitialPreference").filter(v -> v.matches("[0-9]{1,3}")).map(Integer::parseInt).orElse(1); }
  private void weighed(Map<String,Offer> res, Choice chosen, int weight){
    var known= chosen.values().stream().filter(ids()::containsKey).toList();
    known.forEach(id -> res.merge(id, new Offer(id, 0, weight - known.indexOf(id)), Offer::with));
  }
  private List<Offer> offersOnGio(String type){
    var banned= new HashSet<String>();
    var types= chain(type);
    return types.stream().filter(t -> shared(t).equals(t)).flatMap(t -> offeredOnGio(t, banned).stream().map(id -> new Offer(id, types.indexOf(t), 0))).toList();
  }
  private List<String> offeredOnGio(String type, Set<String> banned){
    var res= new LinkedHashSet<>(choiceFiles.stream().flatMap(f -> values(f, type, defaults)).toList());
    for (var d : choiceFiles.stream().map(Path::getParent).distinct().toList()){
      Predicate<String> masked= id -> Optional.ofNullable(masks.get(id)).filter(p -> appDirs.stream().takeWhile(a -> !a.equals(d)).anyMatch(p::startsWith) && appDirs.contains(d)).isPresent();
      var added= values(d.resolve("mimeapps.list"), type, "[Added Associations]").toList();
      var removed= values(d.resolve("mimeapps.list"), type, "[Removed Associations]").filter(id -> !added.contains(id)).toList();
      Stream.concat(added.stream(), offering(d, type).filter(id -> added.isEmpty() || !removed.contains(id))).filter(id -> !masked.test(id) && !banned.contains(id)).forEach(res::add);
      removed.stream().filter(id -> !masked.test(id) && !res.contains(id)).forEach(banned::add);
    }
    return res.stream().filter(ids()::containsKey).toList();
  }
  private Stream<Choice> heard(Path file, String type, String section){
    if (heard == null){ heard= heeded().stream().filter(c -> c.section().equals(defaults) || fileName(c.file()).equals("mimeapps.list")).collect(Collectors.groupingBy(c -> List.of(c.file(), shared(c.key()), c.section()))); }
    return heard.getOrDefault(List.of(file, type, section), List.of()).stream();
  }
  private Stream<String> values(Path file, String type, String section){ return heard(file, type, section).flatMap(c -> c.values().stream()); }

  private Map<FamilyId,List<Item>> items(List<Glob> globs, Map<String,List<String>> open){
    var byType= globs.stream().filter(g -> g.extension().isPresent()).collect(Collectors.groupingBy(g -> shared(g.type()), LinkedHashMap::new, Collectors.mapping(g -> Map.entry(g.extension().get(), g.type()), Collectors.toCollection(LinkedHashSet::new))));
    var res= new LinkedHashMap<FamilyId,List<Item>>();
    var chosen= choices().stream().filter(Choice::names).flatMap(c -> c.values().stream().map(v -> Map.entry(v, shared(c.key())))).collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    offered();
    for (var x : ids().entrySet()){
      var program= programOf(lines(x.getValue()));
      if (program.isEmpty()){ continue; }
      var f= family(nameOf(x.getKey()));
      var mine= Stream.concat(typesOf.getOrDefault(x.getKey(), List.of()).stream(), chosen.getOrDefault(x.getKey(), List.of()).stream()).distinct().filter(t -> ranked(t).contains(x.getKey()));
      var direct= mine.flatMap(t -> byType.getOrDefault(t, new LinkedHashSet<>()).stream().filter(e -> open.containsKey(e.getKey())));
      var inherited= open.entrySet().stream().filter(o -> o.getValue().equals(List.of(x.getKey(), "inherited", o.getValue().getLast()))).map(o -> Map.entry(o.getKey(), o.getValue().getLast()));
      Stream.concat(direct, inherited).distinct().forEach(o -> res.computeIfAbsent(f, _ -> new ArrayList<>()).add(new Item(o.getKey(), program.get(), o.getValue(), iconOf(packageFile(f), o.getValue()).orElseGet(() -> iconName(o.getValue())), x.getValue())));
    }
    return res;
  }
  private static Stream<List<String>> pairs(String file){ return mimeDirs().stream().flatMap(d -> Util.lines(d.resolve(file)).stream()).map(l -> List.of(l.split(" "))).filter(p -> p.size() == 2); }
  private String named(String type){
    if (declared == null){ declared= allGlobs().stream().map(Glob::type).collect(Collectors.toSet()); }
    return declared.contains(type) ? type : shared(type);
  }
  private String shared(String type){
    if (aliases == null){
      aliases= new LinkedHashMap<>();
      pairs("aliases").filter(p -> !p.getFirst().equals(aliases.get(p.getLast()))).forEach(p -> aliases.putIfAbsent(p.getFirst(), p.getLast()));
    }
    return aliases.getOrDefault(type, type);
  }
  private List<String> parents(String type){
    if (parents == null){ parents= pairs("subclasses").collect(Collectors.groupingBy(List::getFirst, Collectors.mapping(p -> onKde() ? shared(p.getLast()) : p.getLast(), Collectors.toList()))); }
    var res= parents.getOrDefault(shared(type), List.of());
    if (onKde() && !type.equals(Util.lower(type)) && !res.isEmpty()){ return List.of(); }
    if (!onKde() || !res.isEmpty() || type.startsWith("inode/") || type.equals("application/octet-stream")){ return res; }
    return List.of(type.startsWith("text/") && !type.equals("text/plain") ? "text/plain" : "application/octet-stream");
  }
  private List<String> chain(String type){
    var res= new ArrayList<>(List.of(type));
    for (var i= 0; i < res.size(); i += 1){ parents(res.get(i)).stream().filter(p -> !res.contains(p)).forEach(res::add); }
    return res;
  }
  private Map<String,List<String>> opened(List<Glob> all){
    var globs= all.stream().filter(g -> onKde() || g.pattern().chars().allMatch(c -> c < 128)).toList();
    var odd= globs.stream().filter(g -> g.extension().isEmpty()).toList();
    var byExtension= globs.stream().filter(g -> g.extension().isPresent()).collect(Collectors.groupingBy(g -> g.extension().get(), LinkedHashMap::new, Collectors.toCollection(ArrayList::new)));
    byExtension.forEach((e, same) -> odd.stream().filter(g -> g.matches(e)).forEach(same::add));
    var res= new LinkedHashMap<String,List<String>>();
    byExtension.forEach((e, same) -> winner(same).ifPresent(t -> res.put(e, opener(t))));
    return res;
  }
  private List<String> opener(String type){
    var found= offers(shared(type)).stream().filter(o -> starts(o.id())).findFirst();
    return List.of(found.map(Offer::id).orElse(""), found.map(o -> o.level() == 0 ? "direct" : "inherited").orElse("none"), type);
  }
  private boolean starts(String id){ return starts.computeIfAbsent(id, x -> starts(ids().get(x))); }
  private boolean starts(Path entry){
    var text= lines(entry);
    var tried= value(text, "TryExec").map(LinuxAssociations::onPath);
    var executed= Optional.of(programOf(text)).filter(_ -> !onKde() && value(text, "Exec").isPresent());
    return Stream.of(tried, executed).flatMap(Optional::stream).allMatch(p -> p.filter(x -> Files.isExecutable(x.javaPath())).isPresent());
  }
  List<IconAssociation> associations(){
    var globs= allGlobs();
    var open= opened(globs);
    var held= items(globs, open);
    var owners= owners();
    var named= held.entrySet().stream().flatMap(h -> h.getValue().stream().map(i -> Map.entry(i.type(), new IconAssociation(h.getKey(), i.extension(), Optional.of(i.program()), new AbstractIcon(i.icon()), owner(owners, h.getKey(), i)))));
    var none= owners.entrySet().stream().filter(o -> open.containsKey(o.getKey().getValue()) && held.getOrDefault(family(o.getValue()), List.of()).stream().noneMatch(i -> i.type().equals(o.getKey().getKey())))
      .map(o -> Map.entry(o.getKey().getKey(), new IconAssociation(family(o.getValue()), o.getKey().getValue(), Optional.empty(), new AbstractIcon(iconName(o.getKey().getKey())), family(o.getValue()))));
    var byExtension= Stream.concat(named, none).collect(Collectors.groupingBy(a -> a.getValue().extension(), LinkedHashMap::new, Collectors.toList()));
    var res= new LinkedHashMap<List<Object>,IconAssociation>();
    byExtension.values().stream().flatMap(same -> ordered(same, globs)).forEach(a -> res.putIfAbsent(List.of(a.familyId(), a.extension(), a.program(), a.icon().toString(), a.owner()), a));
    return List.copyOf(res.values());
  }
  private Stream<IconAssociation> ordered(List<Map.Entry<String,IconAssociation>> same, List<Glob> globs){
    if (same.size() == 1){ return Stream.of(same.getFirst().getValue()); }
    var e= same.getFirst().getValue().extension().name();
    var types= globs.stream().filter(g -> g.matches(e)).sorted(Comparator.comparingInt(Glob::weight).reversed()).map(Glob::type).distinct().toList();
    var programs= types.stream().collect(Collectors.toMap(t -> t, t -> offers(shared(t)).stream().map(o -> List.of(family(nameOf(o.id())), programOf(lines(ids().get(o.id()))))).toList()));
    Comparator<Map.Entry<String,IconAssociation>> byType= Comparator.comparingInt(a -> rank(types, a.getKey()));
    return same.stream().sorted(byType.thenComparingInt(a -> rank(programs.getOrDefault(a.getKey(), List.of()), List.of(a.getValue().familyId(), a.getValue().program())))).map(Map.Entry::getValue);
  }
  private static <T> int rank(List<T> order, T x){ return order.contains(x) ? order.indexOf(x) : order.size(); }
  private static FamilyId owner(Map<Map.Entry<String,String>,String> owners, FamilyId f, Item i){ return family(owners.getOrDefault(Map.entry(i.type(), i.extension()), f.stored)); }
  private Map<Map.Entry<String,String>,String> owners(){
    var res= new LinkedHashMap<Map.Entry<String,String>,String>();
    mimeDirs().stream().flatMap(m -> packs(m).stream()).forEach(p -> elements(p).flatMap(LinuxData::globsIn).forEach(g -> g.extension().ifPresent(e -> res.putIfAbsent(Map.entry(g.type(), e), packName(p)))));
    return res;
  }
  List<Shown> inEffect(FamilyId f){
    var globs= allGlobs();
    var open= opened(globs);
    Predicate<Item> opens= i -> Optional.ofNullable(ids().get(open.get(i.extension()).getFirst())).flatMap(p -> programOf(lines(p))).equals(Optional.of(i.program()));
    Predicate<Item> shows= i -> open.get(i.extension()).getLast().equals(i.type()) && iconBytes(i.icon()).equals(iconBytes(iconName(i.type())));
    return items(globs, open).getOrDefault(f, List.of()).stream().filter(opens.and(shows).and(i -> written(f, i))).map(i -> new Shown(i.extension(), i.program(), iconBytes(i.icon()))).distinct().toList();
  }
  private boolean written(FamilyId f, Item i){
    if (!ownEntry.matcher(fileName(i.entry())).matches()){ return true; }
    var start= execable(i.program().bytes()) || Files.isExecutable(launcher(i.entry()));
    var types= raw(i.entry()).sorted().toList();
    var icon= types.isEmpty() ? value(lines(i.entry()), "Icon").orElse("") : types.stream().flatMap(t -> iconOf(packageFile(f), named(t)).stream()).findFirst().orElse("");
    var drawn= sizes.stream().allMatch(s -> iconContent(s, i.icon()).length > 0);
    return start && drawn && text(i.entry()).equals(entryText(i.program(), i.entry(), types, icon)) && themed(i.icon()).entrySet().stream().allMatch(l -> linked(l.getKey(), l.getValue()));
  }

  private static Optional<String> extensionOf(FamilyId f, String icon){ return Optional.of(icon).filter(n -> n.matches(inName(f.stored)+"_[^_]+_[0-9a-f]{16}[.]png")).map(n -> fromName(n.substring(inName(f.stored).length() + 1, n.lastIndexOf('_')))); }
  private Stream<Path> iconFiles(FamilyId f){
    var system= dataDirs().stream().filter(d -> !d.equals(dataHome())).flatMap(d -> sizes.stream().flatMap(s -> listed(d.resolve("icons/hicolor/"+s+"x"+s+"/mimetypes"), ".png").stream()));
    var home= Util.entries(data("icons")).stream().filter(t -> !fileName(t).equals("hicolor")).flatMap(t -> Util.entries(t).stream()).flatMap(p -> Util.tree(p).stream());
    var made= Stream.concat(write.keySet().stream(), links.keySet().stream());
    return Stream.of(system, home, hicolor(), made).flatMap(p -> p).filter(p -> extensionOf(f, fileName(p)).isPresent() && !delete.contains(p)).distinct().toList().stream();
  }
  private static Stream<Path> hicolor(){ return sizes.stream().flatMap(s -> listed(iconFile(s, "x").getParent(), ".png").stream()); }
  static Map<Path,Path> themed(String icon){
    var res= new LinkedHashMap<Path,Path>();
    themes().forEach((dir, size) -> res.put(child(dir, icon+".png"), iconFile(sizes.stream().filter(s -> s >= size).findFirst().orElse(sizes.getLast()), icon)));
    return res;
  }
  private static Map<Path,Integer> themes(){
    var res= new LinkedHashMap<Path,Integer>();
    var seen= new HashSet<>(Set.of("hicolor"));
    var roots= Stream.concat(Stream.of(LinuxAssociations.userHome().resolve(".icons")), dataRoots().stream().map(d -> d.resolve("icons")));
    roots.flatMap(r -> Util.entries(r).stream()).filter(t -> Files.isRegularFile(t.resolve("index.theme")) && seen.add(fileName(t))).forEach(t -> mimetypes(t.resolve("index.theme")).forEach((dir, size) -> res.put(child(child(data("icons"), fileName(t)), dir), size)));
    return res;
  }
  private static Map<String,Integer> mimetypes(Path index){
    var res= new LinkedHashMap<String,Integer>();
    var section= "";
    var values= new LinkedHashMap<String,Map<String,String>>();
    for (var l : Util.lines(index)){
      if (l.strip().matches("\\[.+\\]")){ section= l.strip().substring(1, l.strip().length() - 1); continue; }
      if (l.indexOf('=') > 0){ values.computeIfAbsent(section, _ -> new LinkedHashMap<>()).put(l.substring(0, l.indexOf('=')).strip(), l.substring(l.indexOf('=') + 1).strip()); }
    }
    values.forEach((dir, v) -> { if (v.getOrDefault("Context", "").equalsIgnoreCase("MimeTypes") && !dir.startsWith("/") && !dir.contains("..")){ res.put(dir, number(v, "Size", 48) * number(v, "Scale", 1)); } });
    return res;
  }
  private static int number(Map<String,String> values, String key, int fallback){ return Optional.ofNullable(values.get(key)).filter(v -> v.matches("[0-9]{1,4}")).map(Integer::parseInt).orElse(fallback); }
  private ByteBuffer iconBytes(String name){ return ByteBuffer.wrap(Util.joined(sizes.stream().map(s -> iconContent(s, name)).toList())); }
  private byte[] iconContent(int size, String name){ return dataRoots().stream().map(r -> child(r.resolve("icons/hicolor/"+size+"x"+size+"/mimetypes"), name+".png")).map(this::content).filter(c -> c.length > 0).findFirst().orElse(new byte[0]); }
  private String iconName(String type){
    var named= mimeDirs().stream().flatMap(d -> icons.computeIfAbsent(d, x -> Util.lines(x.resolve("icons"))).stream()).filter(l -> l.length() > type.length() && l.charAt(type.length()) == ':' && l.regionMatches(true, 0, type, 0, type.length())).map(l -> l.substring(type.length() + 1));
    return named.findFirst().orElse(type.replace('/', '-'));
  }

  private static FamilyId family(String stored){ return new FamilyId(decoded(stored), stored); }
  static String typesOf(FamilyId f){ return "application/x-"+inName(f.stored)+"."; }
  static String typeOf(FamilyId f, String e){ return typesOf(f)+inName(e); }
  private static String inName(String e){ return Pattern.compile("[^a-z0-9]").matcher(e).replaceAll(r -> Util.join(r.group().chars().mapToObj("-%04x"::formatted), "", "")); }
  private static String fromName(String name){ return Pattern.compile("-([0-9a-f]{4})").matcher(name).replaceAll(r -> Matcher.quoteReplacement(String.valueOf((char)Integer.parseInt(r.group(1), 16)))); }
  static Optional<FilePath> programOf(List<String> text){
    var exec= Pattern.compile("(?:\"((?:[^\"`$\\\\]|\\\\[\"`$\\\\])*)\"|([^ \\t\"]+))(?:[ \\t].*)?");
    var found= value(text, "Exec").map(v -> exec.matcher(v.replace("\\\\", "\\").replace("%%", "%"))).filter(Matcher::matches);
    var target= found.flatMap(m -> LinuxAssociations.onPath(m.group(1) == null ? m.group(2) : m.group(1).replaceAll("\\\\(.)", "$1")));
    return target.map(t -> behind(t.javaPath()).orElse(t));
  }
  private static Path launcher(Path entry){ return child(entry.getParent(), fileName(entry).replaceFirst("[.]desktop$", "")); }
  private static Optional<FilePath> behind(Path launcher){
    if (!fileName(launcher).matches(".+_[0-9a-f]{16}") || !launcher.getParent().equals(data("applications"))){ return Optional.empty(); }
    return Util.launched(Util.content(launcher), "\"$@\"").filter(p -> !execable(p.bytes()));
  }
  private static boolean execable(byte[] b){
    try{ return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).chars().noneMatch(c -> c < 0x20 || c == 0x7f); }
    catch (CharacterCodingException _){ return false; }
  }

  static byte[] latin(String text){ return text.getBytes(StandardCharsets.ISO_8859_1); }
  static String latin(Path p){ return new String(Util.bytes(p), StandardCharsets.ISO_8859_1); }
  static String fileName(Path p){ return latin(p).substring(latin(p).lastIndexOf('/') + 1); }
  static Path child(Path dir, String name){ return Util.path(latin(latin(dir)+"/"+name)).orElseThrow(); }
  private static String packName(Path p){ return fileName(p).replaceFirst("[.]xml$", ""); }
  private static String nameOf(String id){
    var m= ownEntry.matcher(id);
    return m.matches() ? fromName(m.group(1)) : id;
  }
  static String idOf(Path dir, Path entry){ return latin(entry).substring(latin(dir).length() + 1).replace('/', '-'); }
  static Stream<Path> desktopFiles(Path dir){ return Util.entries(dir).stream().flatMap(p -> Files.isDirectory(p) ? desktopFiles(p) : Stream.of(p).filter(q -> fileName(q).endsWith(".desktop"))); }
  private static List<Path> listed(Path dir, String suffix){ return Util.entries(dir).stream().filter(p -> fileName(p).endsWith(suffix)).toList(); }
  private static Stream<String> split(String types){ return Stream.of(types.split(";")).filter(s -> !s.isEmpty()); }
  static Path data(String folder){ return dataHome().resolve(folder); }
  private static Path packageFile(FamilyId f){ return child(data("mime/packages"), f.stored+".xml"); }
  private static Path iconFile(int size, String icon){ return child(data("icons/hicolor/"+size+"x"+size+"/mimetypes"), icon+".png"); }
  private static Path dataHome(){ return dir("XDG_DATA_HOME", LinuxAssociations.userHome().resolve(".local").resolve("share")); }
  private static Path configHome(){ return dir("XDG_CONFIG_HOME", LinuxAssociations.userHome().resolve(".config")); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  private static List<Path> dataRoots(){ return Stream.concat(Stream.of(dataHome()), dataDirs().stream()).distinct().toList(); }
  private static List<Path> mimeDirs(){ return dataRoots().stream().map(d -> d.resolve("mime")).toList(); }
  static List<Path> appDirs(){ return dataRoots().stream().map(d -> d.resolve("applications")).toList(); }
  private static List<Path> choiceFiles(){
    var desks= Stream.of(Objects.requireNonNullElse(LinuxAssociations.variables.get("XDG_CURRENT_DESKTOP"), "").split(":")).filter(de -> !de.isEmpty()).map(de -> Util.lower(de)+"-mimeapps.list");
    var names= Stream.concat(desks, Stream.of("mimeapps.list")).toList();
    var configs= Stream.concat(Stream.of(configHome()), dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))).stream()).flatMap(d -> names.stream().map(d::resolve));
    var older= onKde() ? names : Util.push(names, List.of("defaults.list"));
    return Stream.concat(configs, appDirs().stream().flatMap(d -> older.stream().map(d::resolve))).distinct().toList();
  }
  private static Path dir(String name, Path fallback){ return Optional.ofNullable(LinuxAssociations.variables.get(name)).flatMap(v -> Util.path(latin(v))).orElse(fallback); }
  private static List<Path> dirs(String name, List<Path> fallback){
    var v= LinuxAssociations.variables.get(name);
    if (v == null || v.isBlank()){ return fallback; }
    return Stream.of(v.split(":")).flatMap(d -> Util.path(latin(d)).stream()).toList();
  }
}

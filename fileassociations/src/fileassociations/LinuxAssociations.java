package fileassociations;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class LinuxAssociations implements Desk{
  static Function<String,String> env= System::getenv;
  static Consumer<List<String>> run= Util::req;
  static Consumer<List<String>> start= cmd -> Util.of(() -> Util.processBuilder(cmd).start());
  static final String refreshScript= """
exec >/dev/null 2>&1 9<"$XDG_RUNTIME_DIR"
me=$(id -u)
hm=$(realpath "$HOME")
nl='
'
c=${XDG_CONFIG_HOME:-$HOME/.config}
bus(){ printf '%s\\n' "${1:-unix:path=$XDG_RUNTIME_DIR/bus}" | sed 's/.*\\(path\\|abstract\\)=\\([^,;]*\\).*/\\2/'; }
here=$(bus "$DBUS_SESSION_BUS_ADDRESS")
mine(){ mn=1; for p in $(pgrep -u "$me" "$@"); do [ "$(bus "$(environ $p | sed -n 's/^DBUS_SESSION_BUS_ADDRESS=//p')")" = "$here" ] && { echo $p; mn=0; }; done; return $mn; }
implicit(){ [ -z "$(echo user-db:user | DCONF_PROFILE=/dev/stdin dconf read "$(gsettings list-schemas --print-paths | awk -v s="$1" '$1 == s { print $2 }')$2")" ]; }
back(){ if [ "$4" = unset ]; then gsettings reset "$1" "$2"; else gsettings set "$1" "$2" "$3"; fi; }
idle(){
  for p in $(mine -f '(^|/)(nautilus|io[.]elementary[.]files)( |$)'); do
    q=0; t=0; o=$(awk '{ print $14 + $15 }' /proc/$p/stat)
    while [ $q -lt 3 ] && [ $t -lt 60 ]; do sleep 0.5; n=$(awk '{ print $14 + $15 }' /proc/$p/stat); [ $((n - o)) -gt 12 ] && q=0 || q=$((q+1)); o=$n; t=$((t+1)); done
  done
}
nudge(){
  r=; ws=
  [ -z "$(owner org.gnome.Nautilus)" ] || ws=$(gdbus introspect --session --dest org.gnome.Nautilus --object-path /org/gnome/Nautilus/window | sed -n 's/^ *node \\([0-9]*\\).*/\\1/p')
  for w in $ws; do
    gdbus call --session --dest org.gnome.Nautilus --object-path /org/gnome/Nautilus/window/$w --method org.gtk.Actions.List | grep -q "'reload'" || r=1
  done
  kept=$(command -v dconf >/dev/null && { cat <<END
org.mate.caja.preferences show-backup-files
org.gnome.shell.extensions.ding show-link-emblem
io.elementary.files.preferences show-local-thumbnails
END
  [ -z "$r" ] || echo org.gtk.gtk4.Settings.FileChooser show-hidden; } | while read -r s k; do
    v=$(gsettings get "$s" "$k"); case "$v" in true) o=false;; false) o=true;; *) continue;; esac
    if implicit "$s" "$k"; then u=unset; else u=set; fi
    gsettings set "$s" "$k" "$o"; back "$s" "$k" "$v" $u; echo "$s $k $v $u"
  done)
  dbus-send --session --type=signal /KIconLoader org.kde.KIconLoader.iconChanged int32:0
  for s in $(dbus-send --session --print-reply --dest=org.freedesktop.DBus /org/freedesktop/DBus org.freedesktop.DBus.ListNames | grep -o 'org[.]kde[.]dolphin-[0-9]*'); do
    for n in 1 2 3 4 5 6 7 8 9; do dbus-send --session --print-reply --dest=$s /dolphin/Dolphin_$n org.kde.KMainWindow.activateAction string:view_redisplay; done
  done
  [ -n "$r" ] || for w in $ws; do gdbus call --session --dest org.gnome.Nautilus --object-path /org/gnome/Nautilus/window/$w --method org.gtk.Actions.Activate reload [] {}; done
  [ -z "$kept" ] || { idle; printf '%s\\n' "$kept" | while read -r s k v u; do [ "$(gsettings get "$s" "$k") $(implicit "$s" "$k" && echo unset || echo set)" = "$v $u" ] || back "$s" "$k" "$v" $u; done; }
}
unescaped(){ sed 's/\\\\\\([0-7][0-7][0-7]\\)/\\\\0\\1/g' | while IFS= read -r m; do printf '%b\\n' "$m"; done; }
places(){
  printf '%s\\n' "$HOME" "$HOME/Desktop"
  sed -n 's|^XDG_[A-Z]*_DIR="\\(.*\\)"$|\\1|p' "$c/user-dirs.dirs" | sed "s|^\\$HOME|$HOME|"
  sed -n 's|.*Path("\\(.*\\)").*|\\1|p' "$c/cosmic/com.system76.CosmicFiles/v1/favorites"
  awk '{ for (i=7; $i != "-"; i++); print $(i+2), $5 }' /proc/self/mountinfo | while read v m; do r=/sys/class/block/${v##*/}; [ -e "$r/partition" ] && r=$r/..; [ "$(cat "$r/removable")" = 1 ] && printf '%s\\n' "$m"; done | unescaped
  sed -n 's|^file://\\([^ ]*\\).*|\\1|p' "$c/gtk-3.0/bookmarks" | LC_ALL=C awk 'function h(x){ return index("0123456789abcdef", tolower(x)) - 1 } { s=$0; o=""; while (match(s, /%[0-9A-Fa-f][0-9A-Fa-f]/)){ o=o substr(s, 1, RSTART-1) sprintf("%c", h(substr(s, RSTART+1, 1))*16 + h(substr(s, RSTART+2, 1))); s=substr(s, RSTART+3) } print o s }'
}
watched(){
  for fd in /proc/$1/fd/*; do [ "$(readlink "$fd")" = anon_inode:inotify ] && sed -n 's/^inotify.* ino:\\([0-9a-f]*\\) sdev:\\([0-9a-f]*\\) .*/\\2 \\1/p' "/proc/$1/fdinfo/${fd##*/}"; done | sort -u | awk '{ a[$1]=a[$1] " " $2 } END { for (d in a) print d a[d] }'
}
net='^(nfs4?|cifs|smb3|smbfs|9p|ceph|afs|fuse([.].*)?)$'
mounted(){ awk -v d="$1" -v net="$net" '$3 == d { for (i=7; $i != "-"; i++); if ($(i+1) !~ net) { r[NR]=$4; m[NR]=$5 } } END { for (a in r) { s=0; for (b in r) if (r[b] != r[a] && index(r[a], (r[b] == "/" ? "" : r[b]) "/") == 1) s=1; if (!s) print m[a] } }' /proc/self/mountinfo | unescaped; }
single(){ awk '{ p=substr($0, length($1 " " $2 " ") + 1) } !($1 in d) { d[$1]=$2; f[$1]=p } d[$1] != $2 { bad[$1]=1 } END { for (k in f) if (!(k in bad)) print f[k] }'; }
found(){
  r=$1; x=$2; shift 2; w=$#; set -- $(for v; do echo "-o -inum $v"; done); shift
  sh -c 'echo $$; exec "$@"' sh find "$r" -xdev \\( -name '.?*' -o -path "*$nl*" -o -path "$x" \\) -prune -o -type d -user "$me" \\( "$@" \\) -printf '%i %D %p\\n' | { read -r p; d=$(stat -c %d "$r"); n=0; while IFS= read -r l; do t=${l#* }; [ "${t%% *}" = "$d" ] || continue; printf '%s\\n' "$l"; n=$((n+1)); [ $n = $w ] && { kill $p; break; }; done; }
}
folders(){
  k=$(places | while IFS= read -r p; do timeout 2 realpath -m -- "$p"; done)
  hd=$(findmnt -n -o MAJ:MIN,FSTYPE -T "$hm" | awk -v net="$net" '$2 !~ net { print $1 }')
  a=$(watched $1 | while read d i; do
    n=; for v in $i; do case "$v" in [89a-f]???????????????) ;; *) n="$n $((0x$v))";; esac; done; [ -n "$n" ] || continue
    dv=$((0x$d >> 20)):$((0x$d & 1048575)); ms=$(mounted $dv); h=; x=$nl
    [ "$hd" = "$dv" ] && [ "$(printf '%s\\n' "$ms" | grep -c .)" = 1 ] && { h=$(found "$hm" "$nl" $n); x=$hm; }
    l=$(for v in $n; do printf '%s\\n' "$h" | grep -q "^$v " || echo $v; done)
    { [ -z "$h" ] || printf '%s\\n' "$h"; [ -z "$l" ] || printf '%s\\n' "$ms" | grep . | while IFS= read -r m; do found "$m" "$x" $l; done; } | single
  done)
  printf '%s\\n' "$a" | while IFS= read -r f; do [ -d "$f" ] && ! printf '%s\\n' "$k" | grep -qxF "$f" && printf '%s\\n' "$a" | p="$f/" awk 'index($0, ENVIRON["p"]) == 1 { exit 1 }' || continue; printf '%s\\n' "$f"; done
}
owner(){ dbus-send --session --print-reply --dest=org.freedesktop.DBus /org/freedesktop/DBus org.freedesktop.DBus.GetConnectionUnixProcessID string:$1 | awk '/uint32/ { print $2 }'; }
quitted(){
  while kill -0 $1; do
    [ -z "$2" ] || until [ "$(owner $2)" = $1 ] || ! kill -0 $1; do sleep 0.1; done
    kill -0 $1 && eval "$3" && while kill -0 $1; do sleep 0.1; done
  done
}
started(){
  n=$1; e=$2; a=$3; set --
  while IFS= read -r v; do case "$v" in [A-Za-z_]*=*) set -- "$@" "$v";; esac; done <<END
$e
END
  set -- "$@" "$n"
  while IFS= read -r v; do [ -n "$v" ] && set -- "$@" "$v"; done <<END
$a
END
  setsid env -i "$@" </dev/null 9<&- &
}
environ(){ tr '\\0' '\\n' < /proc/$1/environ; }
arguments(){ tr '\\0' '\\n' < /proc/$1/cmdline | sed -n '2,$p'; }
restarted(){
  for p in $(mine -x "$1"); do
    e=$(environ $p); a=$(arguments $p); quitted $p "$2" "$3"
    mine -x "$1" || started "$1" "$e" "$a"
  done
}
tree(){
  case "$1" in
    thunar) xfconf-query -c thunar -p /last-side-pane | grep -qxE 'ThunarTreePane|THUNAR_SIDEPANE_TYPE_TREE';;
    nemo) [ "$(gsettings get org.nemo.window-state start-with-sidebar)" = true ] && [ "$(gsettings get org.nemo.window-state side-pane-view)" = "'tree'" ];;
    pcmanfm-qt) for t in "$c"/pcmanfm-qt/*/settings.conf; do grep -qx SidePaneMode=dirtree "$t" && grep -qx SidePaneVisible=true "$t" && return 0; done; return 1;;
    *) return 1;;
  esac
}
reopened(){
  e=; f=
  for p in $(mine -xi "$1"); do e=$(environ $p); a=$(arguments $p | grep '^-'); f=$(printf '%s\\n' "$f" "$(folders $p)" | grep .); done
  [ -n "$e" ] || return; tree "$1" && f=
  for p in $(mine -xi "$1"); do quitted $p "$2" "$3"; done
  [ -n "$a" ] && { started "$1" "$e" "$a"; sleep 2; }
  [ -n "$f" ] && started "$1" "$e" "$f"
}
forget(){
  k=${XDG_STATE_HOME:-$HOME/.local/state}/kickerstaterc
  for n in $1; do
    grep -qF "$n" "$k" || continue
    awk -v n="$n" -v g="[Application][$n]" '/^\\[/{skip=($0==g)} skip{next} /^InstalledApps=/{r=""; m=split(substr($0,15),a,","); for(i=1;i<=m;i++) if(a[i]!=n) r=r (r==""?"":",") a[i]; print "InstalledApps=" r; next} {print}' "$k" > "$k.new" && cat "$k.new" > "$k"; rm -f "$k.new"
  done
}
refresh(){
  nudge
  reopened thunar org.xfce.Thunar 'thunar --quit'; reopened nemo org.Nemo 'nemo --quit'; restarted nemo-desktop org.NemoDesktop 'nemo-desktop --quit'
  for p in $(mine -x cosmic-files-ap); do quitted $p '' 'kill $p'; done; reopened cosmic-files '' 'kill $p'
  if mine -x xfdesktop; then
    case "$(xfdesktop --version | head -n 1)" in
      *" 4.1"[0-8].*) restarted xfdesktop org.xfce.xfdesktop 'xfdesktop --quit';;
      *) xfdesktop --reload;;
    esac
  fi
  if mine -x pcmanfm-qt; then reopened pcmanfm-qt org.pcmanfm.PCManFM 'pcmanfm-qt --quit'; sleep 2; for p in $(mine -x picom); do kill -USR1 $p; done; fi
  s=$(systemctl --user is-active plasma-plasmashell.service); p=
  for p in $(mine -x plasmashell); do e=$(environ $p); a=$(arguments $p); quitted $p org.kde.plasmashell 'kquitapp6 plasmashell || kquitapp5 plasmashell'; done
  forget "$1"
  [ -n "$p" ] || return
  k=$XDG_RUNTIME_DIR/fileassociations.stage; : > "$k"
  dbus-monitor --session "type='method_call',interface='org.kde.KSplash',member='setStage'" > "$k" 9<&- & m=$!
  until [ -s "$k" ] || ! kill -0 $m; do sleep 0.1; done
  if [ "$s" = active ]; then systemctl --user reset-failed plasma-plasmashell.service; systemctl --user start plasma-plasmashell.service; n=$(systemctl --user show -p MainPID --value plasma-plasmashell.service); else started plasmashell "$e" "$a"; n=$!; fi
  until grep -q setStage "$k" || ! kill -0 ${n#0} || ! kill -0 $m; do sleep 0.1; done
  kill $m; rm -f "$k"
}
latest(){ [ "$(cat "$queue")" = "$ticket" ]; }
queue=$XDG_RUNTIME_DIR/fileassociations.refresh; ticket="$$ $(date +%s%N)"; echo "$ticket" > "$queue"
flock 9
latest && refresh "$1"
flock -u 9
sleep 6; flock 9; latest && nudge; forget "$1"; flock -u 9
if [ -n "$1" ]; then sleep 30; flock 9; forget "$1"; flock -u 9; fi
""";
  static final List<Integer> sizes= List.of(16, 22, 24, 32, 48, 64, 128, 256);
  private static final String library= "fileassociations";
  private static final String programKey= "X-FileAssociations-Program=";
  private static final String pictureKey= "X-FileAssociations-Picture-";
  private static final Pattern packaged= Pattern.compile("[ \\t]*(<mime-type\\b[^>]*/>|<mime-type\\b.*?</mime-type>)[ \\t]*\\n?", Pattern.DOTALL);
  private static final Pattern typeAttribute= Pattern.compile("<mime-type type=[\"']([^\"']*)[\"']");
  private static final Pattern iconAttribute= Pattern.compile("<icon name=\"([^\"]*)\"");
  private static final Pattern weightAttribute= Pattern.compile(" weight=\"(100|[1-9]?[0-9])\"");
  private static final Pattern programLine= Pattern.compile(Pattern.quote(programKey)+"((?:[0-9a-f]{2})+)");
  private static final Pattern pictureLine= Pattern.compile(Pattern.quote(pictureKey)+"([^=]+)=((?:[0-9a-f]{2})+)");
  private static final Pattern familyFile= Pattern.compile("([a-z]+)[.]xml");
  record Glob(int weight, String type, String pattern, boolean suffix){
    static Glob of(int weight, String type, String desk){
      var pattern= Util.lower(desk);
      var suffix= pattern.startsWith("*") && pattern.chars().skip(1).noneMatch(c -> "*?[".indexOf(c) >= 0);
      return new Glob(weight, Util.lower(type), suffix ? pattern.substring(1) : pattern, suffix);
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
  record Item(Kept kept, String type, String iconName, String line){
    String key(){ return Util.lower(type); }
  }
  record Choice(Path file, String section, String line){
    String key(){ return Util.lower(line.substring(0, Math.max(line.indexOf('='), 0)).strip()); }
    List<String> values(){ return line.indexOf('=') < 0 ? List.of() : split(line.substring(line.indexOf('=') + 1)).toList(); }
    boolean names(){ return section.equals("[Default Applications]") || section.equals("[Added Associations]"); }
    Optional<String> without(Set<String> names){
      if (values().stream().noneMatch(names::contains)){ return Optional.of(line); }
      var left= values().stream().filter(n -> !names.contains(n)).toList();
      if (left.isEmpty()){ return Optional.empty(); }
      return Optional.of(line.substring(0, line.indexOf('=')).strip()+"="+String.join(";", left)+";");
    }
  }
  record Plan(Map<Path,byte[]> write, List<Path> delete, List<Extension> blocked){}
  public List<Kept> inEffect(FamilyId f){
    var shown= families().stream().flatMap(g -> winning(g).stream()).toList();
    return declared(f).stream().filter(i -> shown.stream().anyMatch(w -> w.kept().equals(i.kept()) && Arrays.equals(iconBytes(w), iconBytes(i)))).map(Item::kept).toList();
  }
  private static List<Item> winning(FamilyId f){
    var globs= others(f);
    var items= declared(f);
    return items.stream().filter(i -> inEffect(f, i, items, globs)).toList();
  }
  private static byte[] iconBytes(Item i){ return Util.joined(sizes.stream().map(s -> Util.content(iconFile(s, i.iconName()))).toList()); }
  private static boolean inEffect(FamilyId f, Item i, List<Item> items, List<Glob> globs){
    var o= i.kept();
    var name= entryName(f, o.program());
    var weight= weightOf(i.line());
    var wins= globs.stream().filter(g -> g.matches(o.extension())).allMatch(g -> g.weight() < weight);
    var built= Util.lines(data("mime/globs2")).contains(weight+":"+i.type()+":*."+o.extension());
    var inIndex= indexed(i.type()).contains(name);
    var chosen= choices().stream().allMatch(c -> keeps(c, i.key(), name));
    var shown= !i.iconName().isEmpty() && sizes.stream().allMatch(s -> Util.content(iconFile(s, i.iconName())).length > 0);
    return wins && built && inIndex && chosen && shown && written(f, o.program(), items);
  }
  private static boolean written(FamilyId f, Path program, List<Item> items){
    return Arrays.equals(Util.content(entryFile(f, program)), Util.utf8(entry(f, program, items))) && Arrays.equals(Util.content(launcher(f, program)), launcherText(program)) && Files.isExecutable(launcher(f, program));
  }
  private static boolean keeps(Choice c, String type, String entry){ return !c.key().equals(type) || c.names() && c.values().equals(List.of(entry)); }
  public byte[] icon(FamilyId f, Kept k){ return iconBytes(Util.one(declared(f).stream().filter(i -> i.kept().equals(k)))); }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.pngs(fa, picture, sizes); }
  private static Stream<Path> desktopFiles(Path dir){ return Util.entries(dir).stream().flatMap(p -> Files.isDirectory(p) ? desktopFiles(p) : Stream.of(p).filter(q -> q.getFileName().toString().endsWith(".desktop"))); }
  static Optional<Path> programOf(List<String> text){ return text.stream().map(programLine::matcher).filter(Matcher::matches).findFirst().flatMap(m -> Util.unhex(m.group(1))); }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){ return obstacles(commitPlan(f, icons)); }
  private static Obstacles obstacles(Plan plan){
    var fixed= Stream.of(data("mime"), data("mime/application"), data("applications/mimeinfo.cache"));
    var paths= Stream.concat(plan.write().keySet().stream(), plan.delete().stream()).flatMap(p -> Stream.of(p, p.getParent()));
    return new Obstacles(Stream.concat(fixed, paths).filter(p -> !Util.changeable(p)).distinct().toList(), plan.blocked());
  }
  public Obstacles commit(FamilyId f, Map<Objective,List<byte[]>> icons){ return carried(commitPlan(f, icons), List.of()); }
  public Obstacles release(FamilyId f, Predicate<String> gone){ return released(releasePlan(f, gone), systemFiles(f).stream().filter(p -> releases(f, p, gone)).toList()); }
  public Obstacles eradicate(FamilyId f){
    var named= chosenEntries(f);
    var edits= rewritten(c -> c.key().startsWith(typesOf(f)) ? Optional.empty() : c.without(named));
    return released(plan(f, List.of(), Map.of(), edits, List.of()), systemFiles(f));
  }
  private static Obstacles released(Plan plan, List<Path> system){
    if (plan.write().isEmpty() && plan.delete().isEmpty() && system.isEmpty()){ return new Obstacles(List.of(), List.of()); }
    return carried(plan, system);
  }
  private static Obstacles carried(Plan plan, List<Path> system){
    var found= obstacles(plan);
    var res= new Obstacles(Stream.concat(system.stream(), found.notWritable().stream()).toList(), found.blocked());
    if (res.none()){ applied(plan); }
    return res;
  }
  private static List<Path> systemFiles(FamilyId f){
    var dirs= dataDirs().stream().filter(d -> !d.equals(dataHome())).toList();
    var packages= dirs.stream().map(d -> d.resolve("mime/packages").resolve(f.name()+".xml")).filter(Files::exists);
    var entries= dirs.stream().flatMap(d -> listed(d.resolve("applications"), ".desktop").stream()).filter(p -> entryOf(f, p.getFileName().toString()));
    var icons= dirs.stream().flatMap(d -> sizes.stream().flatMap(s -> listed(d.resolve("icons/hicolor/"+s+"x"+s+"/mimetypes"), ".png").stream())).filter(p -> iconOf(f, p.getFileName().toString()).isPresent());
    return Stream.of(packages, entries, icons).flatMap(s -> s).toList();
  }
  private static boolean releases(FamilyId f, Path file, Predicate<String> gone){
    var names= Stream.concat(iconOf(f, file.getFileName().toString()).stream(), Util.lines(file).stream().flatMap(l -> named(f, l))).toList();
    return names.stream().anyMatch(gone);
  }
  private static Optional<String> iconOf(FamilyId f, String name){ return Optional.of(name).filter(n -> n.matches(Pattern.quote(f.name())+"_.+_[0-9a-f]{16}[.]png")).map(n -> Util.lower(n.substring(f.name().length() + 1, n.lastIndexOf('_')))); }
  private static Plan commitPlan(FamilyId f, Map<Objective,List<byte[]>> icons){
    var objectives= List.copyOf(icons.keySet());
    var current= declared(f);
    var globs= others(f);
    var exts= objectives.stream().map(o -> o.extension().name()).toList();
    var iconFiles= new LinkedHashMap<Path,byte[]>();
    var next= new ArrayList<>(current.stream().filter(i -> !exts.contains(i.kept().extension())).toList());
    for (var o : objectives){
      var pngs= icons.get(o);
      var iconName= f.name()+"_"+o.extension().name()+"_"+Util.hash(pngs.getLast());
      var earlier= current.stream().filter(i -> i.kept().extension().equals(o.extension().name()) && !i.iconName().equals(iconName)).map(Item::iconName).filter(n -> n.matches(f.name()+"_"+o.extension().name()+"_[0-9a-f]{16}"));
      for (var n : Stream.concat(Stream.of(iconName), earlier).toList()){ sizes.forEach(s -> iconFiles.put(iconFile(s, n), pngs.get(sizes.indexOf(s)))); }
      next.add(new Item(Kept.of(o), typeOf(f, o.extension().name()), iconName, mimeType(f, o.extension().name(), iconName, globs)));
    }
    var leaving= departing(f, next);
    var entries= objectives.stream().collect(Collectors.toMap(o -> typeOf(f, o.extension().name()), o -> entryName(f, o.program())));
    var edits= rewritten(c -> chosenLine(c, leaving, entries));
    var blocked= objectives.stream().map(Objective::extension).filter(e -> globs.stream().anyMatch(g -> g.weight() >= 100 && g.matches(e.name()))).toList();
    return plan(f, next, iconFiles, edits, blocked);
  }
  private static Optional<String> chosenLine(Choice c, Set<String> leaving, Map<String,String> entries){
    var stays= !leaving.contains(c.key()) && (!entries.containsKey(c.key()) || keeps(c, c.key(), entries.get(c.key())));
    return Optional.of(c.line()).filter(_ -> stays);
  }
  private static Plan releasePlan(FamilyId f, Predicate<String> gone){
    var current= declared(f);
    var globs= others(f);
    Predicate<String> ours= t -> named(f, t).anyMatch(gone);
    var strays= strays(f, gone);
    var named= chosenEntries(f);
    var chosen= choices().stream().filter(c -> c.names() && c.values().stream().anyMatch(named::contains)).map(Choice::key);
    var exts= Stream.concat(current.stream().map(i -> i.kept().extension()).filter(gone), chosen.flatMap(t -> extensionsOf(t, globs).stream()).filter(gone)).distinct().toList();
    var systemTypes= globs.stream().filter(g -> exts.stream().anyMatch(g::matches)).map(Glob::type).collect(Collectors.toUnmodifiableSet());
    var entriesLeft= strays.keySet().stream().filter(p -> p.getParent().equals(data("applications"))).map(p -> p.getFileName().toString()).collect(Collectors.toUnmodifiableSet());
    var deleted= named.stream().filter(n -> !entriesLeft.contains(n)).collect(Collectors.toUnmodifiableSet());
    Predicate<String> system= t -> systemTypes.contains(t) || !extensionsOf(t, globs).isEmpty() && extensionsOf(t, globs).stream().allMatch(gone);
    Function<Choice,Optional<String>> unchosen= c -> unchosen(c, ours, system, named, deleted);
    var dropped= choices().stream().filter(c -> c.names() && system.test(c.key()) && !unchosen.apply(c).equals(Optional.of(c.line()))).map(Choice::key).collect(Collectors.toUnmodifiableSet());
    Predicate<String> stuck= t -> dropped.contains(t) && !extensionsOf(t, globs).stream().allMatch(gone);
    var blocked= exts.stream().filter(e -> globs.stream().filter(g -> g.matches(e)).map(Glob::type).anyMatch(stuck)).map(Extension::new).toList();
    return plan(f, List.of(), strays, rewritten(unchosen), blocked);
  }
  private static Set<String> chosenEntries(FamilyId f){ return choices().stream().flatMap(c -> c.values().stream()).filter(n -> entryOf(f, n)).collect(Collectors.toUnmodifiableSet()); }
  private static Map<Path,byte[]> strays(FamilyId f, Predicate<String> gone){
    var res= new LinkedHashMap<Path,byte[]>();
    var stays= Stream.concat(Stream.of(packageFile(f)), entryFiles(f).stream()).flatMap(p -> Util.lines(p).stream()).flatMap(l -> named(f, l)).filter(gone.negate()).distinct().toList();
    if (stays.isEmpty()){ return res; }
    res.put(packageFile(f), latin(packaged.matcher(new String(Util.content(packageFile(f)), StandardCharsets.ISO_8859_1)).replaceAll(r -> released(f, r.group(), gone) ? "" : Matcher.quoteReplacement(r.group()))));
    for (var e : entryFiles(f)){
      var lines= Util.lines(e);
      var names= lines.stream().flatMap(l -> named(f, l)).toList();
      if (!names.isEmpty() && names.stream().allMatch(gone)){ continue; }
      var text= lines.stream().filter(l -> l.startsWith("MimeType=") || named(f, l).noneMatch(gone)).map(l -> l.startsWith("MimeType=") ? "MimeType="+Util.join(split(l.substring("MimeType=".length())).filter(t -> named(f, t).noneMatch(gone)).map(t -> t+";"), "", "") : l).toList();
      res.put(e, text.equals(lines) ? Util.content(e) : latin(Util.join(text, "\n", "\n")));
      var l= own().resolve(e.getFileName().toString().replace(".desktop", ""));
      res.put(l, Util.content(l));
    }
    filesOf(f).stream().filter(p -> stays.stream().anyMatch(x -> p.getFileName().toString().startsWith(f.name()+"_"+x+"_"))).forEach(p -> res.put(p, Util.content(p)));
    return res;
  }
  private static boolean released(FamilyId f, String element, Predicate<String> gone){
    var names= named(f, element).toList();
    return !names.isEmpty() && names.stream().allMatch(gone);
  }
  private static Optional<String> unchosen(Choice c, Predicate<String> ours, Predicate<String> system, Set<String> named, Set<String> deleted){
    if (ours.test(c.key())){ return Optional.empty(); }
    if (!system.test(c.key())){ return Optional.of(c.line()); }
    return c.without(c.names() ? named : deleted);
  }
  private static Set<String> departing(FamilyId f, List<Item> items){
    var remaining= items.stream().map(Item::key).collect(Collectors.toUnmodifiableSet());
    return declared(f).stream().map(Item::key).filter(t -> !remaining.contains(t)).collect(Collectors.toUnmodifiableSet());
  }
  public List<FamilyId> families(){
    var names= Util.entries(data("mime/packages")).stream().map(p -> familyFile.matcher(p.getFileName().toString()));
    return names.filter(Matcher::matches).map(m -> new FamilyId(m.group(1))).distinct().toList();
  }
  private static Plan plan(FamilyId f, List<Item> items, Map<Path,byte[]> icons, Map<Path,byte[]> edits, List<Extension> blocked){
    var wanted= new LinkedHashMap<Path,byte[]>(files(f, items));
    wanted.putAll(icons);
    var keep= items.stream().flatMap(i -> sizes.stream().map(s -> iconFile(s, i.iconName()))).collect(Collectors.toUnmodifiableSet());
    var write= new LinkedHashMap<Path,byte[]>(edits);
    wanted.entrySet().stream().filter(e -> !Arrays.equals(Util.content(e.getKey()), e.getValue()) || e.getKey().getParent().equals(own()) && !Files.isExecutable(e.getKey())).forEach(e -> write.put(e.getKey(), e.getValue()));
    var delete= filesOf(f).stream().filter(p -> !wanted.containsKey(p) && !keep.contains(p)).toList();
    return new Plan(write, delete, blocked);
  }
  private static Map<Path,byte[]> files(FamilyId f, List<Item> items){
    var next= items.stream().sorted(Comparator.comparing(i -> i.kept().extension())).toList();
    var res= new LinkedHashMap<Path,byte[]>();
    if (!next.isEmpty()){ res.put(packageFile(f), Util.utf8(packageText(next))); }
    for (var p : next.stream().map(i -> i.kept().program()).toList()){
      res.put(entryFile(f, p), Util.utf8(entry(f, p, next)));
      res.put(launcher(f, p), launcherText(p));
    }
    return res;
  }
  private static void applied(Plan plan){
    Predicate<Path> early= p -> p.startsWith(data("mime")) || p.startsWith(data("icons"));
    plan.delete().stream().filter(early).forEach(p -> Util.ofV(() -> Files.delete(p)));
    plan.write().keySet().forEach(p -> Util.ofV(() -> Files.createDirectories(p.getParent())));
    plan.write().forEach((p, b) -> { if (early.test(p)){ Util.write(p, b); } });
    Util.ofV(() -> Files.createDirectories(data("mime/packages")));
    run.accept(List.of("update-mime-database", data("mime").toString()));
    var theme= data("icons/hicolor");
    if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    plan.delete().stream().filter(early.negate()).forEach(p -> Util.ofV(() -> Files.delete(p)));
    plan.write().forEach((p, b) -> { if (!early.test(p)){ Util.write(p, b); } });
    plan.write().keySet().stream().filter(p -> p.getParent().equals(own())).forEach(p -> Util.ofV(() -> Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwx------"))));
    var deleted= plan.delete().stream().filter(p -> p.getParent().equals(data("applications"))).map(p -> p.getFileName().toString()).toList();
    reindexed();
    kde().ifPresent(k -> run.accept(List.of(k)));
    start.accept(List.of("setsid", "sh", "-c", refreshScript, "sh", String.join(" ", deleted)));
  }
  private static Optional<String> kde(){ return Optional.ofNullable(env.apply("KDE_SESSION_VERSION")).map(v -> "kbuildsycoca"+v); }
  private static Map<Path,byte[]> rewritten(Function<Choice,Optional<String>> rewrite){
    var res= new LinkedHashMap<Path,byte[]>();
    var all= choices();
    for (var file : choiceFiles()){
      var before= all.stream().filter(c -> c.file().equals(file)).toList();
      var after= before.stream().map(rewrite).flatMap(Optional::stream).toList();
      if (!after.equals(before.stream().map(Choice::line).toList())){ res.put(file, latin(Util.join(after, "\n", "\n"))); }
    }
    return res;
  }
  private static List<String> extensionsOf(String type, List<Glob> globs){ return globs.stream().filter(g -> g.type().equals(type)).flatMap(g -> g.extension().stream()).toList(); }
  private static String packageText(List<Item> items){
    return """
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
%s</mime-info>
""".formatted(Util.join(items.stream().map(i -> i.line()+"\n"), "", ""));
  }
  public List<Kept> stored(FamilyId f){ return declared(f).stream().map(Item::kept).toList(); }
  private static List<Item> declared(FamilyId f){
    var types= declaredTypes(f);
    var res= new LinkedHashMap<String,Item>();
    for (var file : entryFiles(f)){
      var text= Util.lines(file);
      var program= programOf(text);
      for (var m : program.isEmpty() ? List.<Matcher>of() : text.stream().map(pictureLine::matcher).filter(Matcher::matches).toList()){
        var e= Util.lower(m.group(1));
        var picture= Util.unhex(m.group(2));
        if (types.containsKey(e) && picture.isPresent()){ res.put(e, item(new Kept(e, program.get(), picture.get()), types.get(e))); }
      }
    }
    return List.copyOf(res.values());
  }
  private static Item item(Kept k, Map.Entry<String,String> declared){
    var line= declared.getValue();
    return new Item(k, declared.getKey(), iconAttribute.matcher(line).results().map(r -> r.group(1)).findFirst().orElse(""), line);
  }
  private static Map<String,Map.Entry<String,String>> declaredTypes(FamilyId f){
    var res= new LinkedHashMap<String,Map.Entry<String,String>>();
    for (var l : packaged.matcher(Util.join(Util.lines(packageFile(f)), "\n", "")).results().map(r -> "  "+r.group(1)).toList()){
      typeAttribute.matcher(l).results().map(r -> r.group(1)).filter(t -> Util.lower(t).startsWith(typesOf(f)) && t.length() > typesOf(f).length()).forEach(t -> res.put(Util.lower(t).substring(typesOf(f).length()), Map.entry(t, l)));
    }
    return res;
  }
  private static Stream<String> named(FamilyId f, String line){
    var types= Pattern.compile("(?i)"+Pattern.quote(typesOf(f))+"([^;\"'\\s=]+)").matcher(line).results().map(r -> r.group(1));
    var pictures= pictureLine.matcher(line).results().map(r -> r.group(1));
    return Stream.concat(types, pictures).map(Util::lower);
  }
  private static byte[] latin(String text){ return text.getBytes(StandardCharsets.ISO_8859_1); }
  private static int weightOf(String line){ return weightAttribute.matcher(line).results().map(r -> Integer.parseInt(r.group(1))).findFirst().orElse(0); }
  private static List<Path> entryFiles(FamilyId f){
    return listed(data("applications"), ".desktop").stream().filter(p -> entryOf(f, p.getFileName().toString())).toList();
  }
  private static boolean entryOf(FamilyId f, String name){ return name.matches(f.name()+"_[0-9a-f]{16}[.]desktop"); }
  private static List<Path> filesOf(FamilyId f){
    var icons= sizes.stream().flatMap(s -> listed(iconFile(s, "x").getParent(), ".png").stream()).filter(p -> p.getFileName().toString().matches(Pattern.quote(f.name())+"_.+_[0-9a-f]{16}[.]png"));
    var launchers= listed(own(), "").stream().filter(p -> p.getFileName().toString().matches(f.name()+"_[0-9a-f]{16}"));
    return Stream.of(Stream.of(packageFile(f)).filter(Files::exists), entryFiles(f).stream(), icons, launchers).flatMap(s -> s).toList();
  }
  static List<Glob> allGlobs(){
    var res= new ArrayList<Glob>();
    var cleared= new HashSet<String>();
    for (var dir : mimeDirs()){
      var here= fields(dir.resolve("globs2")).filter(g -> g.size() > 2 && g.get(0).matches("100|[1-9]?[0-9]") && !cleared.contains(g.get(1))).toList();
      here.forEach(g -> res.add(Glob.of(Integer.parseInt(g.get(0)), g.get(1), g.get(2))));
      here.stream().filter(g -> g.get(2).equals("__NOGLOBS__")).forEach(g -> cleared.add(g.get(1)));
    }
    return List.copyOf(res);
  }
  private static List<Glob> others(FamilyId f){ return allGlobs().stream().filter(g -> !g.type().startsWith(typesOf(f))).toList(); }
  private static Stream<List<String>> fields(Path file){
    return Util.lines(file).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> List.of(l.strip().split(":")));
  }
  private static Stream<String> opens(Path entry){
    return Util.lines(entry).stream().filter(l -> l.startsWith("MimeType=")).findFirst().stream().flatMap(l -> split(l.substring("MimeType=".length())));
  }
  private static Path data(String folder){ return dataHome().resolve(folder); }
  private static Path own(){ return data(library); }
  private static Path packageFile(FamilyId f){ return data("mime/packages").resolve(f.name()+".xml"); }
  private static String entryName(FamilyId f, Path program){ return entryFile(f, program).getFileName().toString(); }
  private static Path entryFile(FamilyId f, Path program){ return data("applications").resolve(f.name()+"_"+Util.hash(Util.bytes(program))+".desktop"); }
  private static Path launcher(FamilyId f, Path program){ return own().resolve(f.name()+"_"+Util.hash(Util.bytes(program))); }
  private static byte[] launcherText(Path program){ return Util.launcher(program, "\"$@\""); }
  private static Path iconFile(int size, String iconName){ return data("icons/hicolor/"+size+"x"+size+"/mimetypes").resolve(iconName+".png"); }
  private static String typesOf(FamilyId f){ return "application/x-"+f.name()+"."; }
  private static String typeOf(FamilyId f, String e){ return typesOf(f)+e; }
  private static String mimeType(FamilyId f, String e, String iconName, List<Glob> globs){
    var matching= globs.stream().filter(g -> g.matches(e)).toList();
    var weight= 1 + matching.stream().mapToInt(Glob::weight).max().orElse(49);
    var subclass= Util.join(matching.stream().map(Glob::type).filter(t -> !ancestors(t).contains(typeOf(f, e))).distinct().map(t -> "<sub-class-of type=\"%s\"/>".formatted(t)), "", "");
    return "  <mime-type type=\"%s\"><glob pattern=\"*.%s\" weight=\"%s\"/>%s<icon name=\"%s\"/><generic-icon name=\"%s\"/></mime-type>"
      .formatted(typeOf(f, e), e, weight, subclass, iconName, iconName);
  }
  private static Set<String> ancestors(String type){
    var parents= mimeDirs().stream().flatMap(d -> Util.lines(d.resolve("subclasses")).stream()).map(l -> List.of(Util.lower(l).split(" "))).filter(p -> p.size() == 2).toList();
    var res= new HashSet<>(Set.of(type));
    for (var size= 0; size != res.size();){
      size = res.size();
      parents.stream().filter(p -> res.contains(p.get(0))).forEach(p -> res.add(p.get(1)));
    }
    return res;
  }
  private static String entry(FamilyId f, Path program, List<Item> items){
    var mine= items.stream().filter(i -> i.kept().program().equals(program)).toList();
    return """
[Desktop Entry]
Type=Application
Name=%s
NoDisplay=true
Exec=%s %%f
Terminal=false
MimeType=%s
%s%s
%s""".formatted(f.name(), execArg(launcher(f, program).toString()), Util.join(mine.stream().map(i -> i.type()+";"), "", ""), programKey, Util.hex(program),
      Util.join(mine.stream().map(i -> pictureKey+i.kept().extension()+"="+Util.hex(i.kept().picture())+"\n"), "", ""));
  }
  private static String execArg(String s){
    return ("\""+s.replaceAll("[\"`$\\\\]", "\\\\$0")+"\"").replace("%", "%%").replace("\\", "\\\\");
  }
  private static List<Path> mimeDirs(){ return dataRoots().stream().map(d -> d.resolve("mime")).toList(); }
  private static List<Path> dataRoots(){ return Util.<Path>push(List.of(dataHome()), dataDirs()); }
  private static Stream<String> split(String types){ return Stream.of(types.split(";")).filter(s -> !s.isEmpty()); }
  private static List<Path> listed(Path dir, String suffix){ return Util.entries(dir).stream().filter(p -> p.getFileName().toString().endsWith(suffix)).toList(); }
  private static Path dataHome(){ return dir("XDG_DATA_HOME", userHome().resolve(".local").resolve("share")); }
  private static Path configHome(){ return dir("XDG_CONFIG_HOME", userHome().resolve(".config")); }
  private static Path userHome(){ return Path.of(env.apply("HOME")); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  private static List<Path> configDirs(){ return dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))); }
  static List<Path> appDirs(){ return dataRoots().stream().map(d -> d.resolve("applications")).toList(); }
  private static List<String> listNames(){
    var desktops= Stream.of(Objects.requireNonNullElse(env.apply("XDG_CURRENT_DESKTOP"), "").split(":"));
    return Util.push(desktops.map(de -> Util.lower(de)+"-mimeapps.list").toList(), "mimeapps.list");
  }
  private static List<Path> choiceFiles(){
    return Stream.of(List.of(configHome()), configDirs(), appDirs()).flatMap(List::stream).flatMap(root -> listNames().stream().map(root::resolve)).distinct().toList();
  }
  static List<Choice> choices(){
    var res= new ArrayList<Choice>();
    for (var file : choiceFiles()){
      var section= "";
      for (var l : Util.lines(file)){
        if (l.strip().startsWith("[")){ section = l.strip(); }
        res.add(new Choice(file, section, l));
      }
    }
    return List.copyOf(res);
  }
  private static Path dir(String name, Path fallback){
    var v= env.apply(name);
    if (v == null){ return fallback; }
    var res= Path.of(v);
    return res.isAbsolute() ? res : fallback;
  }
  private static List<Path> dirs(String name, List<Path> fallback){
    var v= env.apply(name);
    if (v == null || v.isBlank()){ return fallback; }
    return Stream.of(v.split(":")).map(Path::of).filter(Path::isAbsolute).toList();
  }
  private static List<String> indexed(String type){
    return Util.lines(data("applications/mimeinfo.cache")).stream().filter(l -> l.startsWith(type+"=")).flatMap(l -> split(l.substring(type.length() + 1))).toList();
  }
  private static void reindexed(){
    var dir= data("applications");
    var byType= new TreeMap<String,ArrayList<String>>();
    for (var f : desktopFiles(dir).sorted().toList()){
      var id= dir.relativize(f).toString().replace('/', '-');
      opens(f).forEach(t -> byType.computeIfAbsent(t, _ -> new ArrayList<>()).add(id));
    }
    Util.write(dir.resolve("mimeinfo.cache"), byType.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", "")));
  }
}

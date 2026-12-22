package fileassociations;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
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
import java.util.function.Supplier;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

final class LinuxAssociations implements Desk{
  static Consumer<List<String>> run= cmd -> Util.req(process(cmd));
  static Consumer<List<String>> start= cmd -> Util.of(process(cmd)::start);
  private static final Set<String> openers= Set.of("nautilus", "io.elementary.files", "caja", "dolphin", "thunar", "nemo", "nemo-desktop", "cosmic-files", "cosmic-files-applet", "xfdesktop", "pcmanfm", "pcmanfm-qt", "plasmashell");
  private static Map<String,String> variables= Map.of();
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
  mine -x xfdesktop && case "$(xfdesktop --version | head -n 1)" in *" 4.1"[0-8].*) ;; *) xfdesktop --reload;; esac
  [ -n "$r" ] || for w in $ws; do gdbus call --session --dest org.gnome.Nautilus --object-path /org/gnome/Nautilus/window/$w --method org.gtk.Actions.Activate reload [] {}; done
  [ -z "$kept" ] || { idle; printf '%s\\n' "$kept" | while read -r s k v u; do [ "$(gsettings get "$s" "$k") $(implicit "$s" "$k" && echo unset || echo set)" = "$v $u" ] || back "$s" "$k" "$v" $u; done; }
}
unescaped(){ sed 's/\\\\\\([0-7][0-7][0-7]\\)/\\\\0\\1/g' | while IFS= read -r m; do printf '%b\\n' "$m"; done; }
places(){
  printf '%s\\n' "$HOME"
  grep -q '^XDG_DESKTOP_DIR="' "$c/user-dirs.dirs" || printf '%s\\n' "$HOME/Desktop"
  x='[A-Z]*'; [ "$1" = pcmanfm-qt ] && x=DESKTOP
  sed -n 's|^XDG_'"$x"'_DIR="\\(.*\\)"$|\\1|p' "$c/user-dirs.dirs" | sed "s|^\\$HOME|$HOME|"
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
  sh -c 'echo $$; exec "$@"' sh find "$r" -xdev \\( -name '.?*' -o -path "*$nl*" -o -path "$x" \\) -prune -o -type d -user "$me" \\( "$@" \\) -exec stat -c '%i %d %n' {} + | { read -r p; d=$(stat -c %d "$r"); n=0; while IFS= read -r l; do t=${l#* }; [ "${t%% *}" = "$d" ] || continue; printf '%s\\n' "$l"; n=$((n+1)); [ $n = $w ] && { kill $p; break; }; done; }
}
folders(){
  k=$(places "$2" | while IFS= read -r p; do timeout 2 realpath "$p"; done)
  hd=$(printf '%s/\\n' "$hm" | sed 's/\\\\/\\\\134/g; s/ /\\\\040/g; s/\\t/\\\\011/g' | { IFS= read -r h; h=$h awk -v net="$net" '{ for (i=7; $i != "-"; i++); m=($5 == "/" ? "/" : $5 "/") } index(ENVIRON["h"], m) == 1 && length(m) >= l { l=length(m); d=$3; t=$(i+1) } END { if (t !~ net) print d }' /proc/self/mountinfo; })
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
    pcmanfm) grep -qsx side_pane_mode=dirtree "$c"/pcmanfm/*/pcmanfm.conf;;
    pcmanfm-qt) for t in "$c"/pcmanfm-qt/*/settings.conf; do grep -qx SidePaneMode=dirtree "$t" && grep -qx SidePaneVisible=true "$t" && return 0; done; return 1;;
    *) return 1;;
  esac
}
reopened(){
  e=; f=
  for p in $(mine -xi "$1"); do e=$(environ $p); a=$(arguments $p | grep -Ev '^/|^[a-z][a-z0-9+.-]*:'); f=$(printf '%s\\n' "$f" "$(folders $p "$1")" | grep .); done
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
  reopened pcmanfm '' 'kill $p'
  mine -x xfdesktop && case "$(xfdesktop --version | head -n 1)" in *" 4.1"[0-8].*) restarted xfdesktop org.xfce.xfdesktop 'xfdesktop --quit';; esac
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
flock 9; latest && rm "$queue"; flock -u 9
""";
  static final List<Integer> sizes= List.of(16, 22, 24, 32, 48, 64, 128, 256);
  private static final String header= "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\">\n";
  private static final Pattern ownEntry= Pattern.compile("(.+)_[0-9a-f]{16}[.]desktop");
  private static final Pattern globElement= Pattern.compile("<glob\\b[^>]*?\\bpattern=[\"']([^\"']*)[\"'][^>]*>");
  private static final Pattern packaged= Pattern.compile("[ \\t]*(<mime-type\\b[^>]*/>|<mime-type\\b.*?</mime-type>)[ \\t]*\\n?", Pattern.DOTALL);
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
  record Item(Kept kept, String type, String iconName, String line){}
  record Choice(Path file, String section, String line){
    String key(){ return Util.lower(line.substring(0, Math.max(line.indexOf('='), 0)).strip()); }
    List<String> values(){ return line.indexOf('=') < 0 ? List.of() : split(line.substring(line.indexOf('=') + 1).strip()).toList(); }
    boolean names(){ return section.equals("[Default Applications]") || section.equals("[Added Associations]"); }
    Optional<String> without(Set<String> names){
      if (values().stream().noneMatch(names::contains)){ return Optional.of(line); }
      var left= values().stream().filter(n -> !names.contains(n)).toList();
      if (left.isEmpty()){ return Optional.empty(); }
      return Optional.of(line.substring(0, line.indexOf('=')).strip()+"="+String.join(";", left)+";");
    }
  }
  record Plan(Map<Path,byte[]> write, List<Path> delete, List<String> blocked, Map<Path,byte[]> launchers){}
  public Optional<Map<String,String>> opener(){ return Util.mine(LinuxAssociations::opens).flatMap(p -> environ(p.pid()).stream()).findFirst(); }
  @Override public <T> T call(Map<String,String> environment, Supplier<T> body){
    var outer= variables;
    variables= environment;
    try{ return body.get(); }
    finally{ variables= outer; }
  }
  static boolean opens(ProcessHandle.Info i){ return Util.named(i, openers) || i.arguments().filter(a -> a.length > 0 && a[0].endsWith("/ding.js")).isPresent(); }
  static Optional<Map<String,String>> environ(long pid){
    byte[] bytes;
    try{ bytes= Files.readAllBytes(Path.of("/proc/"+pid+"/environ")); }
    catch (IOException _){ return Optional.empty(); }
    var all= new String(bytes, StandardCharsets.ISO_8859_1).split("\0");
    return Optional.of(Stream.of(all).filter(v -> v.indexOf('=') > 0).collect(Collectors.toMap(v -> v.substring(0, v.indexOf('=')), v -> v.substring(v.indexOf('=') + 1), (a, _) -> a)));
  }
  static ProcessBuilder process(List<String> cmd){ return own(Util.push(scope(), Util.push(List.of(found(cmd.getFirst())), cmd.subList(1, cmd.size())))); }
  private static ProcessBuilder own(List<String> cmd){
    var assigned= variables.entrySet().stream().map(e -> e.getKey()+"="+e.getValue());
    var args= Stream.of(Stream.of("/usr/bin/env", "-i"), assigned, cmd.stream()).flatMap(s -> s).map(LinuxAssociations::octal);
    var res= new ProcessBuilder(Util.push(List.of("/bin/sh", "-c", "for a; do shift; v=$(printf '%bx' \"$a\"); set -- \"$@\" \"${v%x}\"; done; exec \"$@\"", "sh"), args.toList()));
    res.environment().clear();
    return res;
  }
  private static String octal(String text){ return text.chars().mapToObj(c -> Character.isLetterOrDigit(c) && c < 128 || "/._-".indexOf(c) >= 0 ? String.valueOf((char)c) : "\\0%03o".formatted(c)).collect(Collectors.joining()); }
  private static String found(String program){ return new String(onPath(program).orElseThrow().bytes(), StandardCharsets.ISO_8859_1); }
  private static List<String> scope(){
    if (!Files.isDirectory(Path.of("/run/systemd/system"))){ return List.of(); }
    var run= found("systemd-run");
    var version= new String(Util.req(own(List.of(run, "--version"))), StandardCharsets.UTF_8);
    var literal= Integer.parseInt(version.split("[^0-9]+")[1]) < 254 ? List.of("--") : List.of("--expand-environment=no", "--");
    return Util.push(List.of(run, "--user", "--scope", "--quiet", "--collect"), literal);
  }
  public List<Shown> inEffect(FamilyId f){
    var effective= effective();
    return items(f).stream().map(i -> new Shown(i.kept(), iconBytes(i.iconName()))).distinct().filter(effective::contains).toList();
  }
  public List<IconAssociation> associations(){
    var globs= allGlobs();
    var owners= owners();
    var programs= new LinkedHashMap<String,List<FilePath>>();
    ranked().forEach((t, files) -> programs.put(t, files.stream().flatMap(p -> programOf(Util.lines(p)).stream()).toList()));
    var held= new LinkedHashMap<FamilyId,List<Item>>();
    Stream.concat(names().stream(), owners.values().stream()).map(FamilyId::new).forEach(f -> held.computeIfAbsent(f, LinuxAssociations::items));
    var named= held.entrySet().stream().flatMap(h -> h.getValue().stream().map(i -> Map.entry(Util.lower(i.type()), i.kept().association(h.getKey(), i.iconName(), owner(owners, h.getKey(), i)))));
    var none= owners.entrySet().stream().filter(o -> held.get(new FamilyId(o.getValue())).stream().noneMatch(i -> Util.lower(i.type()).equals(o.getKey().getKey()))).map(o -> Map.entry(o.getKey().getKey(), new IconAssociation(new FamilyId(o.getValue()), o.getKey().getValue(), Optional.empty(), new AbstractIcon(iconName(o.getKey().getKey())), new FamilyId(o.getValue()))));
    var byExtension= Stream.concat(named, none).collect(Collectors.groupingBy(a -> a.getValue().extension(), LinkedHashMap::new, Collectors.toList()));
    var res= new LinkedHashMap<List<Object>,IconAssociation>();
    byExtension.values().stream().flatMap(same -> ordered(same, globs, programs)).forEach(a -> res.putIfAbsent(List.of(a.familyId(), a.extension(), a.program(), a.icon().toString(), a.owner()), a));
    return List.copyOf(res.values());
  }
  private static Stream<IconAssociation> ordered(List<Map.Entry<String,IconAssociation>> same, List<Glob> globs, Map<String,List<FilePath>> programs){
    var e= same.getFirst().getValue().extension();
    var types= globs.stream().filter(g -> g.matches(e)).sorted(Comparator.comparingInt(Glob::weight).reversed()).map(Glob::type).distinct().toList();
    Comparator<Map.Entry<String,IconAssociation>> byType= Comparator.comparingInt(a -> rank(types, a.getKey()));
    var byProgram= byType.thenComparingInt(a -> a.getValue().program().map(p -> rank(programs.getOrDefault(a.getKey(), List.of()), p)).orElse(Integer.MAX_VALUE));
    return same.stream().sorted(byProgram).map(Map.Entry::getValue);
  }
  private static <T> int rank(List<T> order, T x){ return order.contains(x) ? order.indexOf(x) : order.size(); }
  private static FamilyId owner(Map<Map.Entry<String,String>,String> owners, FamilyId f, Item i){ return new FamilyId(owners.getOrDefault(Map.entry(Util.lower(i.type()), i.kept().extension()), f.name())); }
  private static Map<Map.Entry<String,String>,String> owners(){
    var res= new LinkedHashMap<Map.Entry<String,String>,String>();
    for (var d : mimeDirs()){
      for (var n : packageNames(d)){
        var elements= packaged.matcher(textOf(child(d.resolve("packages"), n+".xml"))).results().map(MatchResult::group);
        elements.forEach(m -> declares(m).map(Util::lower).forEach(t -> extensionsIn(m).forEach(e -> res.putIfAbsent(Map.entry(t, e), n))));
      }
    }
    return res;
  }
  private static Stream<String> extensionsIn(String element){ return globElement.matcher(element).results().flatMap(r -> Glob.of(0, "", r.group(1)).extension().stream()); }
  private static Optional<String> winner(String e, List<Glob> globs){
    var matching= globs.stream().filter(g -> g.matches(e)).toList();
    var top= matching.stream().mapToInt(Glob::weight).max().orElseThrow();
    var types= matching.stream().filter(g -> g.weight() == top).map(Glob::type).distinct().toList();
    return Optional.of(types).filter(t -> t.size() == 1).map(List::getFirst);
  }
  private static List<Shown> effective(){
    var own= packageNames(data("mime")).stream().map(FamilyId::new).flatMap(g -> declared(g).stream().filter(i -> inEffect(g, i))).map(i -> new Shown(i.kept(), iconBytes(i.iconName())));
    var globs= allGlobs();
    var ranked= ranked();
    var foreign= globs.stream().flatMap(g -> g.extension().stream()).distinct().flatMap(e -> shown(e, globs, ranked).stream());
    return Stream.concat(own, foreign).toList();
  }
  private static Optional<Shown> shown(String e, List<Glob> globs, Map<String,List<Path>> ranked){
    var type= winner(e, globs);
    var first= type.flatMap(t -> ranked.getOrDefault(t, List.of()).stream().findFirst());
    return first.filter(p -> !ownEntry.matcher(fileName(p)).matches() || !holds(new FamilyId(nameOf(fileName(p)))).test(type.get())).flatMap(p -> programOf(Util.lines(p))).map(p -> new Shown(new Kept(e, p), iconBytes(iconName(type.get()))));
  }
  private static Map<String,List<Path>> ranked(){
    var files= new LinkedHashMap<String,Path>();
    appDirs().forEach(d -> ids(d).forEach(e -> files.putIfAbsent(e.getKey(), e.getValue())));
    var listed= new LinkedHashMap<String,List<String>>();
    files.forEach((id, p) -> types(p).map(Util::lower).distinct().forEach(t -> listed.computeIfAbsent(t, _ -> new ArrayList<>()).add(id)));
    var all= choices();
    var types= Stream.concat(listed.keySet().stream(), all.stream().filter(Choice::names).map(Choice::key)).distinct();
    return types.collect(Collectors.toMap(t -> t, t -> ranked(t, files, listed, all)));
  }
  private static List<Path> ranked(String type, Map<String,Path> files, Map<String,List<String>> listed, List<Choice> all){
    var removed= values(all, type, "[Removed Associations]").toList();
    var chosen= Stream.concat(values(all, type, "[Default Applications]"), values(all, type, "[Added Associations]"));
    return Stream.concat(chosen, listed.getOrDefault(type, List.of()).stream().filter(n -> !removed.contains(n))).filter(files::containsKey).distinct().map(files::get).toList();
  }
  private static Stream<String> values(List<Choice> all, String type, String section){ return all.stream().filter(c -> c.key().equals(type) && c.section().equals(section)).flatMap(c -> c.values().stream()); }
  private static List<Item> items(FamilyId f){ return Stream.concat(declared(f).stream(), foreignItems(f).stream()).toList(); }
  private static List<Item> foreignItems(FamilyId f){
    var globs= allGlobs();
    var foreign= foreignFiles(f, appDirs()).stream().flatMap(p -> items(p, Stream.concat(types(p).map(Util::lower), chosen(f.name())), globs));
    var own= entryFiles(f).stream().flatMap(p -> items(p, chosen(fileName(p)).filter(holds(f).negate()), globs));
    return Stream.concat(foreign, own).toList();
  }
  private static Stream<String> chosen(String id){ return choices().stream().filter(c -> c.names() && c.values().contains(id)).map(Choice::key); }
  private static Stream<Item> items(Path entry, Stream<String> types, List<Glob> globs){ return programOf(Util.lines(entry)).stream().flatMap(program -> types.distinct().flatMap(t -> extensionsOf(t, globs).stream().map(e -> new Item(new Kept(e, program), t, iconName(t), "")))); }
  private static List<Path> foreignFiles(FamilyId f, List<Path> dirs){ return dirs.stream().flatMap(LinuxAssociations::ids).filter(e -> e.getKey().equals(f.name()) && !ownEntry.matcher(e.getKey()).matches()).map(Map.Entry::getValue).toList(); }
  private static Stream<Map.Entry<String,Path>> ids(Path dir){ return desktopFiles(dir).sorted().map(p -> Map.entry(text(p).substring(text(dir).length() + 1).replace('/', '-'), p)); }
  private static String nameOf(String id){
    var m= ownEntry.matcher(id);
    return m.matches() ? m.group(1) : id;
  }
  private static List<String> names(){
    var named= appDirs().stream().flatMap(LinuxAssociations::ids).map(e -> nameOf(e.getKey()));
    return Stream.concat(packageNames(data("mime")).stream(), named).distinct().toList();
  }
  private static List<String> packageNames(Path mime){ return listed(mime.resolve("packages"), ".xml").stream().map(LinuxAssociations::fileName).map(n -> n.substring(0, n.length() - ".xml".length())).toList(); }
  private static String text(Path p){ return new String(Util.bytes(p), StandardCharsets.ISO_8859_1); }
  private static String fileName(Path p){ return text(p).substring(text(p).lastIndexOf('/') + 1); }
  private static Path child(Path dir, String name){ return Util.path(latin(text(dir)+"/"+name)).orElseThrow(); }
  private static ByteBuffer iconBytes(String name){ return ByteBuffer.wrap(Util.joined(sizes.stream().map(s -> iconContent(s, name)).toList())); }
  private static byte[] iconContent(int size, String name){ return dataRoots().stream().map(r -> child(r.resolve("icons/hicolor/"+size+"x"+size+"/mimetypes"), name+".png")).filter(Files::isRegularFile).findFirst().map(Util::content).orElse(new byte[0]); }
  private static String iconName(String type){
    var named= mimeDirs().stream().flatMap(d -> Util.lines(d.resolve("icons")).stream()).filter(l -> Util.lower(l).startsWith(type+":")).map(l -> l.substring(type.length() + 1));
    return named.findFirst().orElse(type.replace('/', '-'));
  }
  private static boolean inEffect(FamilyId f, Item i){
    var o= i.kept();
    var name= entryName(f, o.program());
    var weight= Pattern.compile(" weight=\"(100|[1-9]?[0-9])\"").matcher(i.line()).results().map(r -> Integer.parseInt(r.group(1))).findFirst().orElse(0);
    var wins= others(f).stream().filter(g -> g.matches(o.extension())).allMatch(g -> g.weight() < weight);
    var built= Util.lines(data("mime/globs2")).contains(weight+":"+i.type()+":*."+o.extension());
    var inIndex= Util.lines(data("applications/mimeinfo.cache")).stream().filter(l -> l.startsWith(i.type()+"=")).flatMap(l -> split(l.substring(i.type().length() + 1)).limit(1)).anyMatch(name::equals);
    var mine= choices().stream().filter(c -> c.key().equals(Util.lower(i.type()))).toList();
    var chosen= mine.stream().allMatch(c -> keeps(c, name));
    var shown= !i.iconName().isEmpty() && sizes.stream().allMatch(s -> Util.content(iconFile(s, i.iconName())).length > 0);
    var written= Arrays.equals(Util.content(entryFile(f, o.program())), latin(entry(f, o.program(), declared(f)))) && launcher(f, o.program()).map(Files::isExecutable).orElse(true);
    return wins && built && (inIndex || !mine.isEmpty()) && chosen && shown && written;
  }
  private static boolean preceded(FamilyId f, Objective o){
    var type= typeOf(f, o.extension().name());
    var mine= choices().stream().filter(c -> c.key().equals(type)).toList();
    var listed= desktopFiles(data("applications")).anyMatch(p -> p.compareTo(entryFile(f, o.program())) < 0 && !entryOf(f, fileName(p)) && types(p).map(Util::lower).anyMatch(type::equals));
    return listed && mine.stream().noneMatch(c -> keeps(c, entryName(f, o.program())));
  }
  private static boolean keeps(Choice c, String entry){ return c.names() && c.values().equals(List.of(entry)); }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.pngs(fa, picture, sizes); }
  private static Stream<Path> desktopFiles(Path dir){ return Util.entries(dir).stream().flatMap(p -> Files.isDirectory(p) ? desktopFiles(p) : Stream.of(p).filter(q -> q.getFileName().toString().endsWith(".desktop"))); }
  static Optional<FilePath> programOf(List<String> text){
    var exec= Pattern.compile("Exec[ \\t]*=[ \\t]*(?:\"((?:[^\"`$\\\\]|\\\\[\"`$\\\\])*)\"|([^ \\t\"]+))(?:[ \\t].*)?");
    var found= text.stream().map(l -> exec.matcher(l.replace("\\\\", "\\").replace("%%", "%"))).filter(Matcher::matches).findFirst();
    var target= found.flatMap(m -> onPath(m.group(1) == null ? m.group(2) : m.group(1).replaceAll("\\\\(.)", "$1")));
    return target.map(t -> behind(t.javaPath()).orElse(t));
  }
  private static Optional<FilePath> onPath(String program){
    if (program.startsWith("/")){ return Util.filePath(latin(program)); }
    var dirs= Stream.of(variables.getOrDefault("PATH", "").split(":")).flatMap(d -> Util.path(latin(d)).stream());
    var all= dirs.flatMap(d -> Util.filePath(Util.joined(List.of(Util.bytes(d), latin("/"+program)))).stream()).toList();
    return all.stream().filter(p -> Files.isRegularFile(p.javaPath()) && Files.isExecutable(p.javaPath())).findFirst().or(() -> all.stream().findFirst());
  }
  private static Optional<FilePath> behind(Path launcher){
    var m= Pattern.compile("(.+)_((?:[0-9a-f]{2})+)").matcher(fileName(launcher));
    if (!m.matches()){ return Optional.empty(); }
    var b= Util.bytes(launcher);
    var cut= b.length - fileName(launcher).length();
    var program= Util.filePath(Util.joined(List.of(Arrays.copyOf(b, cut), HexFormat.of().parseHex(m.group(2)))));
    return program.filter(p -> launcher(new FamilyId(m.group(1)), p).equals(Optional.of(launcher)) && Arrays.equals(Util.content(launcher), launcherText(p)));
  }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){ return obstacles(commitPlan(f, icons)); }
  private static Obstacles obstacles(Plan plan){
    var fixed= Stream.of(data("mime"), data("mime/application"), data("applications/mimeinfo.cache"));
    var paths= Stream.concat(plan.write().keySet().stream(), plan.delete().stream()).flatMap(p -> Stream.of(p, p.getParent()));
    var launchers= plan.launchers().keySet().stream().filter(l -> Files.exists(l) ? !Arrays.equals(Util.content(l), plan.launchers().get(l)) || !Files.isExecutable(l) : !Util.changeable(l));
    var unread= Stream.concat(Stream.of(data("applications/mimeinfo.cache")), plan.write().keySet().stream()).filter(p -> Files.exists(p) && !Files.isReadable(p));
    var tooLong= Stream.concat(plan.write().keySet().stream(), plan.launchers().keySet().stream()).filter(p -> fileName(p).length() > 255);
    return new Obstacles(Stream.of(Stream.concat(fixed, paths).filter(p -> !Util.changeable(p)), launchers, unread, tooLong).flatMap(x -> x).distinct().toList(), plan.blocked());
  }
  public Obstacles commit(FamilyId f, Map<Objective,List<byte[]>> icons){ return carried(commitPlan(f, icons), List.of()); }
  public Obstacles release(FamilyId f, Predicate<String> gone){
    var globs= allGlobs();
    Predicate<Path> typed= p -> types(p).map(Util::lower).anyMatch(t -> extensionsOf(t, globs).stream().anyMatch(gone));
    return released(releasePlan(f, gone), systemFiles(f).stream().filter(p -> iconOf(f, fileName(p)).map(gone::test).orElseGet(() -> typed.test(p) || Util.lines(p).stream().flatMap(l -> named(f, l)).anyMatch(gone) || extensionsIn(textOf(p)).anyMatch(gone))).toList());
  }
  public Obstacles eradicate(FamilyId f){
    var named= chosenEntries(f);
    var ours= holds(f);
    var edits= rewritten(c -> ours.test(c.key()) ? Optional.empty() : c.without(named));
    return released(plan(f, List.of(), Map.of(), evicted(f, users(f, _ -> true), edits), List.of()), systemFiles(f));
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
    var packages= dirs.stream().map(d -> child(d.resolve("mime/packages"), f.name()+".xml")).filter(Files::exists);
    var entries= dirs.stream().flatMap(d -> ids(d.resolve("applications"))).filter(e -> nameOf(e.getKey()).equals(f.name())).map(Map.Entry::getValue);
    var icons= dirs.stream().flatMap(d -> sizes.stream().flatMap(s -> listed(d.resolve("icons/hicolor/"+s+"x"+s+"/mimetypes"), ".png").stream())).filter(p -> iconOf(f, fileName(p)).isPresent());
    return Stream.of(packages, entries, icons).flatMap(s -> s).toList();
  }
  private static Optional<String> iconOf(FamilyId f, String name){ return Optional.of(name).filter(n -> n.matches(Pattern.quote(f.name())+"_[^_]+_[0-9a-f]{16}[.]png")).map(n -> Util.lower(n.substring(f.name().length() + 1, n.lastIndexOf('_')))); }
  private static Plan commitPlan(FamilyId f, Map<Objective,List<byte[]>> icons){
    var objectives= List.copyOf(icons.keySet());
    var current= declared(f);
    var exts= objectives.stream().map(o -> o.extension().name()).toList();
    var users= users(f, exts::contains);
    var globs= Util.push(others(f), users.stream().map(a -> moved(f, a)).toList());
    var iconFiles= new LinkedHashMap<Path,byte[]>();
    var next= new ArrayList<>(current.stream().filter(i -> !exts.contains(i.kept().extension())).toList());
    for (var o : objectives){
      var pngs= icons.get(o);
      var iconName= f.name()+"_"+o.extension().name()+"_"+Util.hash(pngs.getLast());
      var earlier= current.stream().filter(i -> i.kept().extension().equals(o.extension().name()) && !i.iconName().equals(iconName)).map(Item::iconName).filter(n -> n.matches(Pattern.quote(f.name()+"_"+o.extension().name())+"_[0-9a-f]{16}"));
      for (var n : Stream.concat(Stream.of(iconName), earlier).toList()){ sizes.forEach(s -> iconFiles.put(iconFile(s, n), pngs.get(sizes.indexOf(s)))); }
      next.add(new Item(Kept.of(o), typeOf(f, o.extension().name()), iconName, mimeType(f, o.extension().name(), iconName, globs)));
    }
    foreignFiles(f, List.of(data("applications"))).forEach(p -> iconFiles.put(p, Util.content(p)));
    var entries= objectives.stream().collect(Collectors.toMap(o -> typeOf(f, o.extension().name()), o -> entryName(f, o.program())));
    var edits= rewritten(c -> Optional.of(c.line()).filter(_ -> !entries.containsKey(c.key()) || keeps(c, entries.get(c.key()))));
    var blocked= objectives.stream().filter(o -> globs.stream().anyMatch(g -> g.weight() >= 100 && g.matches(o.extension().name()))).map(o -> o.extension().name()).toList();
    var defaults= objectives.stream().filter(o -> preceded(f, o)).map(o -> typeOf(f, o.extension().name())+"="+entryName(f, o.program())).toList();
    return plan(f, next, iconFiles, defaulted(evicted(f, users, edits), defaults), blocked);
  }
  private static List<IconAssociation> users(FamilyId f, Predicate<String> affected){
    var effective= effective();
    var owners= owners();
    var others= names().stream().map(FamilyId::new).filter(g -> !g.equals(f));
    Predicate<Map.Entry<FamilyId,Item>> using= u -> owner(owners, u.getKey(), u.getValue()).equals(f) && affected.test(u.getValue().kept().extension()) && effective.contains(new Shown(u.getValue().kept(), iconBytes(u.getValue().iconName())));
    return others.flatMap(g -> items(g).stream().distinct().map(i -> Map.entry(g, i))).filter(using).map(u -> u.getValue().kept().association(u.getKey(), u.getValue().iconName(), f)).toList();
  }
  private static List<Glob> outside(FamilyId f, FamilyId g){
    var theirs= holds(g);
    return others(f).stream().filter(x -> !theirs.test(x.type())).toList();
  }
  private static Glob moved(FamilyId f, IconAssociation a){ return new Glob(weight(a.extension(), outside(f, a.familyId())), typeOf(a.familyId(), a.extension()), "."+a.extension(), true); }
  private static Map<Path,byte[]> evicted(FamilyId f, List<IconAssociation> users, Map<Path,byte[]> edits){
    var res= new LinkedHashMap<>(edits);
    var defaults= new ArrayList<String>();
    for (var a : users){
      var g= a.familyId();
      var e= a.extension();
      var type= typeOf(g, e);
      var old= a.icon().toString();
      var iconName= g.name()+"_"+e+"_"+Util.hash(iconContent(sizes.getLast(), old));
      sizes.stream().filter(s -> iconContent(s, old).length > 0).forEach(s -> res.put(iconFile(s, iconName), iconContent(s, old)));
      var file= packageFile(g);
      var text= new String(res.containsKey(file) ? res.get(file) : Util.content(file), StandardCharsets.ISO_8859_1);
      var kept= packaged.matcher(text.contains("</mime-info>") ? text : header+"</mime-info>\n").replaceAll(r -> declares(r.group()).map(Util::lower).anyMatch(type::equals) ? "" : Matcher.quoteReplacement(r.group()));
      var at= kept.lastIndexOf("</mime-info>");
      res.put(file, latin(kept.substring(0, at)+mimeType(g, e, iconName, outside(f, g))+"\n"+kept.substring(at)));
      var entry= entryFile(g, a.program().orElseThrow());
      for (var x : entryFiles(g)){
        var before= new String(res.containsKey(x) ? res.get(x) : Util.content(x), StandardCharsets.ISO_8859_1);
        var after= before.replaceFirst("(?m)^(MimeType=(.*;)?)"+Pattern.quote(type+";"), "$1").replaceFirst("(?m)^MimeType=.*$", x.equals(entry) ? "$0"+Matcher.quoteReplacement(type+";") : "$0");
        if (!after.equals(before)){ res.put(x, latin(after)); }
      }
      defaults.add(type+"="+(Files.exists(entry) ? fileName(entry) : g.name()));
    }
    return defaulted(res, defaults);
  }
  private static Map<Path,byte[]> defaulted(Map<Path,byte[]> edits, List<String> defaults){
    if (defaults.isEmpty()){ return edits; }
    var file= dir("XDG_CONFIG_HOME", userHome().resolve(".config")).resolve("mimeapps.list");
    var lines= new ArrayList<>(new String(edits.containsKey(file) ? edits.get(file) : Util.content(file), StandardCharsets.ISO_8859_1).lines().toList());
    var at= lines.stream().map(String::strip).toList().indexOf("[Default Applications]");
    lines.addAll(at < 0 ? lines.size() : at + 1, at < 0 ? Util.push(List.of("[Default Applications]"), defaults) : defaults);
    var res= new LinkedHashMap<>(edits);
    res.put(file, latin(Util.join(lines, "\n", "\n")));
    return res;
  }
  private static Plan releasePlan(FamilyId f, Predicate<String> gone){
    var current= declared(f);
    var globs= others(f);
    Predicate<String> ours= t -> named(f, t).anyMatch(gone);
    var strays= strays(f, gone);
    var named= chosenEntries(f);
    var foreign= foreignFiles(f, List.of(data("applications")));
    var listed= foreign.stream().flatMap(p -> types(p).map(Util::lower)).toList();
    var chosen= Stream.concat(choices().stream().filter(c -> c.names() && c.values().stream().anyMatch(named::contains)).map(Choice::key), listed.stream());
    var exts= Stream.concat(current.stream().map(i -> i.kept().extension()).filter(gone), chosen.flatMap(t -> extensionsOf(t, globs).stream()).filter(gone)).distinct().toList();
    var systemTypes= globs.stream().filter(g -> exts.stream().anyMatch(g::matches)).map(Glob::type).collect(Collectors.toUnmodifiableSet());
    Predicate<String> system= t -> systemTypes.contains(t) || !extensionsOf(t, globs).isEmpty() && extensionsOf(t, globs).stream().allMatch(gone);
    Function<Choice,Optional<String>> unchosen= c -> unchosen(c, ours, system, named);
    var changed= choices().stream().filter(c -> c.names() && system.test(c.key()) && !unchosen.apply(c).equals(Optional.of(c.line()))).map(Choice::key);
    var dropped= Stream.concat(changed, listed.stream().filter(system)).collect(Collectors.toUnmodifiableSet());
    foreign.forEach(p -> strays.put(p, retyped(p, t -> ours.test(t) || system.test(t))));
    Predicate<String> stuck= t -> dropped.contains(t) && !extensionsOf(t, globs).stream().allMatch(gone);
    var blocked= exts.stream().filter(e -> globs.stream().filter(g -> g.matches(e)).map(Glob::type).anyMatch(stuck)).toList();
    return plan(f, List.of(), strays, evicted(f, users(f, gone), rewritten(unchosen)), blocked);
  }
  private static Set<String> chosenEntries(FamilyId f){ return choices().stream().flatMap(c -> c.values().stream()).filter(n -> nameOf(n).equals(f.name())).collect(Collectors.toUnmodifiableSet()); }
  private static LinkedHashMap<Path,byte[]> strays(FamilyId f, Predicate<String> gone){
    var res= new LinkedHashMap<Path,byte[]>();
    var text= new String(Util.content(packageFile(f)), StandardCharsets.ISO_8859_1);
    var pack= packaged.matcher(text).replaceAll(r -> released(f, r.group(), gone) ? "" : Matcher.quoteReplacement(unglobbed(r.group(), gone)));
    if (!(!pack.equals(text) && !pack.contains("<mime-type") || released(f, pack, gone))){ res.put(packageFile(f), latin(pack)); }
    for (var e : entryFiles(f).stream().filter(e -> !released(f, textOf(e), gone)).toList()){
      var lines= Util.lines(e);
      var edited= lines.stream().filter(l -> l.startsWith("MimeType=") || named(f, l).noneMatch(gone)).map(l -> l.startsWith("MimeType=") && named(f, l).anyMatch(gone) ? "MimeType="+Util.join(split(l.substring("MimeType=".length())).filter(t -> named(f, t).noneMatch(gone)).map(t -> t+";"), "", "") : l).toList();
      res.put(e, edited.equals(lines) ? Util.content(e) : latin(Util.join(edited, "\n", "\n")));
      programOf(lines).flatMap(q -> launcher(f, q)).filter(Files::exists).ifPresent(l -> res.put(l, Util.content(l)));
    }
    filesOf(f).stream().filter(p -> iconOf(f, fileName(p)).filter(e -> !gone.test(e)).isPresent()).forEach(p -> res.put(p, Util.content(p)));
    return res;
  }
  private static String unglobbed(String element, Predicate<String> gone){ return globElement.matcher(element).replaceAll(g -> Glob.of(0, "", g.group(1)).extension().filter(gone).isPresent() ? "" : Matcher.quoteReplacement(g.group())); }
  private static String textOf(Path file){ return String.join("\n", Util.lines(file)); }
  private static boolean released(FamilyId f, String element, Predicate<String> gone){
    var names= named(f, element).toList();
    return !names.isEmpty() && names.stream().allMatch(gone);
  }
  private static Optional<String> unchosen(Choice c, Predicate<String> ours, Predicate<String> system, Set<String> named){
    if (ours.test(c.key())){ return Optional.empty(); }
    if (!system.test(c.key())){ return Optional.of(c.line()); }
    return c.without(named);
  }
  private static Plan plan(FamilyId f, List<Item> items, Map<Path,byte[]> icons, Map<Path,byte[]> edits, List<String> blocked){
    var next= items.stream().sorted(Comparator.comparing(i -> i.kept().extension())).toList();
    var programs= next.stream().map(i -> i.kept().program()).distinct().toList();
    var staying= next.isEmpty() ? List.<String>of() : stayingLines(f, next);
    var wanted= new LinkedHashMap<Path,byte[]>();
    if (!next.isEmpty()){ wanted.put(packageFile(f), latin(header+Util.join(Stream.concat(next.stream().map(Item::line), staying.stream()).map(l -> l+"\n"), "", "")+"</mime-info>\n")); }
    programs.forEach(p -> wanted.put(entryFile(f, p), latin(entry(f, p, next))));
    wanted.putAll(icons);
    var launchers= new LinkedHashMap<Path,byte[]>();
    programs.forEach(p -> launcher(f, p).ifPresent(l -> launchers.put(l, launcherText(p))));
    var iconNames= Stream.concat(items.stream().map(Item::iconName), staying.stream().map(LinuxAssociations::iconIn));
    var keep= Stream.concat(iconNames.flatMap(n -> sizes.stream().map(s -> iconFile(s, n))), launchers.keySet().stream()).collect(Collectors.toUnmodifiableSet());
    var write= new LinkedHashMap<Path,byte[]>(edits);
    wanted.entrySet().stream().filter(e -> !Arrays.equals(Util.content(e.getKey()), e.getValue())).forEach(e -> write.put(e.getKey(), e.getValue()));
    var delete= filesOf(f).stream().filter(p -> !wanted.containsKey(p) && !keep.contains(p)).toList();
    return new Plan(write, delete, blocked, launchers);
  }
  private static List<String> stayingLines(FamilyId f, List<Item> next){
    var chosen= choices().stream().filter(c -> c.names() && c.values().contains(f.name())).map(Choice::key).toList();
    var library= declaredTypes(f).values().stream().filter(d -> chosen.contains(Util.lower(d.getKey())) && next.stream().noneMatch(i -> i.type().equalsIgnoreCase(d.getKey()))).map(Map.Entry::getValue);
    var foreign= packaged.matcher(textOf(packageFile(f))).results().map(r -> "  "+r.group(1)).filter(l -> declares(l).map(Util::lower).noneMatch(t -> t.startsWith(typesOf(f))));
    return Stream.concat(library, foreign).toList();
  }
  private static String iconIn(String line){ return Pattern.compile("<icon name=\"([^\"]*)\"").matcher(line).results().map(r -> r.group(1)).findFirst().orElse(""); }
  private static void applied(Plan plan){
    Predicate<Path> early= p -> p.startsWith(data("mime")) || p.startsWith(data("icons"));
    plan.delete().stream().filter(early).forEach(p -> Util.ofV(() -> Files.delete(p)));
    plan.write().forEach((p, b) -> { if (early.test(p)){ Util.write(p, b); } });
    if (Util.entries(data("mime/packages")).isEmpty()){ Util.tree(data("mime")).stream().filter(Files::isRegularFile).forEach(p -> Util.ofV(() -> Files.delete(p))); }
    else { run.accept(List.of("update-mime-database", text(data("mime")))); }
    var theme= data("icons/hicolor");
    if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    plan.delete().stream().filter(early.negate()).forEach(p -> Util.ofV(() -> Files.delete(p)));
    plan.write().forEach((p, b) -> { if (!early.test(p)){ Util.write(p, b); } });
    plan.launchers().entrySet().stream().filter(e -> !Files.exists(e.getKey())).forEach(e -> Util.write(e.getKey(), e.getValue(), "rwx------"));
    var deleted= plan.delete().stream().filter(p -> p.getParent().equals(data("applications"))).map(LinuxAssociations::fileName).toList();
    reindexed();
    Optional.ofNullable(variables.get("KDE_SESSION_VERSION")).ifPresent(v -> run.accept(List.of("kbuildsycoca"+v)));
    start.accept(List.of("setsid", "sh", "-c", refreshScript, "sh", String.join(" ", deleted)));
  }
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
  public List<Kept> stored(FamilyId f){ return items(f).stream().map(Item::kept).distinct().toList(); }
  private static List<Item> declared(FamilyId f){
    var types= declaredTypes(f);
    var res= new LinkedHashMap<String,Item>();
    for (var file : entryFiles(f)){
      var program= programOf(Util.lines(file));
      for (var e : program.isEmpty() ? List.<String>of() : types(file).flatMap(t -> named(f, t)).toList()){
        var d= types.get(e);
        if (d != null){ res.put(e, new Item(new Kept(e, program.get()), d.getKey(), iconIn(d.getValue()), d.getValue())); }
      }
    }
    return List.copyOf(res.values());
  }
  private static Map<String,Map.Entry<String,String>> declaredTypes(FamilyId f){
    var res= new LinkedHashMap<String,Map.Entry<String,String>>();
    for (var l : packaged.matcher(textOf(packageFile(f))).results().map(r -> "  "+r.group(1)).toList()){
      declares(l).filter(t -> Util.lower(t).startsWith(typesOf(f)) && t.length() > typesOf(f).length()).forEach(t -> res.put(Util.lower(t).substring(typesOf(f).length()), Map.entry(t, l)));
    }
    return res;
  }
  private static Stream<String> declares(String element){ return Pattern.compile("<mime-type type=[\"']([^\"']*)[\"']").matcher(element).results().map(r -> r.group(1)); }
  private static Stream<String> named(FamilyId f, String line){
    var types= Pattern.compile("(?i)"+Pattern.quote(typesOf(f))+"([^;\"'\\s=]+)").matcher(line).results().map(r -> r.group(1));
    return types.map(Util::lower);
  }
  private static byte[] latin(String text){ return text.getBytes(StandardCharsets.ISO_8859_1); }
  private static List<Path> entryFiles(FamilyId f){
    return listed(data("applications"), ".desktop").stream().filter(p -> entryOf(f, fileName(p))).toList();
  }
  private static boolean entryOf(FamilyId f, String name){ return ownEntry.matcher(name).matches() && nameOf(name).equals(f.name()); }
  private static List<Path> filesOf(FamilyId f){
    var icons= sizes.stream().flatMap(s -> listed(iconFile(s, "x").getParent(), ".png").stream()).filter(p -> iconOf(f, fileName(p)).isPresent());
    var launchers= entryFiles(f).stream().flatMap(e -> programOf(Util.lines(e)).flatMap(p -> launcher(f, p).filter(l -> Arrays.equals(Util.content(l), launcherText(p)))).stream());
    return Stream.of(Stream.of(packageFile(f)).filter(Files::exists), entryFiles(f).stream(), icons, launchers, foreignFiles(f, List.of(data("applications"))).stream()).flatMap(s -> s).toList();
  }
  static List<Glob> allGlobs(){
    var res= new ArrayList<Glob>();
    var cleared= new HashSet<String>();
    for (var dir : mimeDirs()){
      var here= Util.lines(dir.resolve("globs2")).stream().filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> List.of(l.strip().split(":"))).filter(g -> g.size() > 2 && g.get(0).matches("100|[1-9]?[0-9]") && !cleared.contains(g.get(1))).toList();
      here.forEach(g -> res.add(Glob.of(Integer.parseInt(g.get(0)), g.get(1), g.get(2))));
      here.stream().filter(g -> g.get(2).equals("__NOGLOBS__")).forEach(g -> cleared.add(g.get(1)));
    }
    return List.copyOf(res);
  }
  private static List<Glob> others(FamilyId f){
    var ours= holds(f);
    return allGlobs().stream().filter(g -> !ours.test(g.type())).toList();
  }
  private static Predicate<String> holds(FamilyId f){
    var longer= names().stream().map(n -> typesOf(new FamilyId(n))).filter(t -> t.length() > typesOf(f).length() && t.startsWith(typesOf(f))).toList();
    return t -> t.startsWith(typesOf(f)) && longer.stream().noneMatch(t::startsWith);
  }
  private static Path data(String folder){ return dataHome().resolve(folder); }
  private static Path packageFile(FamilyId f){ return child(data("mime/packages"), f.name()+".xml"); }
  private static String entryName(FamilyId f, FilePath program){ return fileName(entryFile(f, program)); }
  private static Path entryFile(FamilyId f, FilePath program){ return child(data("applications"), f.name()+"_"+Util.hash(program.bytes())+".desktop"); }
  private static Optional<Path> launcher(FamilyId f, FilePath program){
    var b= program.bytes();
    if (execable(b)){ return Optional.empty(); }
    var cut= IntStream.range(1, b.length).filter(i -> b[i] == '/' && execable(Arrays.copyOf(b, i))).max().orElse(0);
    var folder= cut == 0 ? Path.of("/") : Util.path(Arrays.copyOf(b, cut)).orElseThrow();
    return Optional.of(child(folder, f.name()+"_"+HexFormat.of().formatHex(Arrays.copyOfRange(b, cut + 1, b.length))));
  }
  private static boolean execable(byte[] b){
    try{ return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).chars().noneMatch(c -> c < 0x20 || c == 0x7f); }
    catch (CharacterCodingException _){ return false; }
  }
  private static byte[] launcherText(FilePath program){ return Util.launcher(program, "\"$@\""); }
  private static Path iconFile(int size, String iconName){ return child(data("icons/hicolor/"+size+"x"+size+"/mimetypes"), iconName+".png"); }
  private static String typesOf(FamilyId f){ return "application/x-"+Util.lower(f.name())+"."; }
  private static String typeOf(FamilyId f, String e){ return typesOf(f)+e; }
  private static String mimeType(FamilyId f, String e, String iconName, List<Glob> globs){
    var matching= globs.stream().filter(g -> g.matches(e)).toList();
    var weight= weight(e, globs);
    var subclass= Util.join(matching.stream().map(Glob::type).filter(t -> !ancestors(t).contains(typeOf(f, e))).distinct().map(t -> "<sub-class-of type=\"%s\"/>".formatted(t)), "", "");
    return "  <mime-type type=\"%s\"><glob pattern=\"*.%s\" weight=\"%s\"/>%s<icon name=\"%s\"/><generic-icon name=\"%s\"/></mime-type>"
      .formatted(typeOf(f, e), e, weight, subclass, iconName, iconName);
  }
  private static int weight(String e, List<Glob> globs){ return 1 + globs.stream().filter(g -> g.matches(e)).mapToInt(Glob::weight).max().orElse(49); }
  private static Set<String> ancestors(String type){
    var parents= mimeDirs().stream().flatMap(d -> Util.lines(d.resolve("subclasses")).stream()).map(l -> List.of(Util.lower(l).split(" "))).filter(p -> p.size() == 2).toList();
    var res= new HashSet<>(Set.of(type));
    for (var size= 0; size != res.size();){
      size = res.size();
      parents.stream().filter(p -> res.contains(p.get(0))).forEach(p -> res.add(p.get(1)));
    }
    return res;
  }
  private static String entry(FamilyId f, FilePath program, List<Item> items){
    var mine= items.stream().filter(i -> i.kept().program().equals(program)).toList();
    return """
[Desktop Entry]
Type=Application
Name=%s
NoDisplay=true
Exec=%s %%f
Terminal=false
MimeType=%s
""".formatted(f.name(), ("\""+new String(launcher(f, program).map(Util::bytes).orElse(program.bytes()), StandardCharsets.ISO_8859_1).replaceAll("[\"`$\\\\]", "\\\\$0")+"\"").replace("%", "%%").replace("\\", "\\\\"), Util.join(mine.stream().map(i -> i.type()+";"), "", ""));
  }
  private static List<Path> mimeDirs(){ return dataRoots().stream().map(d -> d.resolve("mime")).toList(); }
  private static List<Path> dataRoots(){ return Util.push(List.of(dataHome()), dataDirs()); }
  private static Stream<String> split(String types){ return Stream.of(types.split(";")).filter(s -> !s.isEmpty()); }
  private static List<Path> listed(Path dir, String suffix){ return Util.entries(dir).stream().filter(p -> p.getFileName().toString().endsWith(suffix)).toList(); }
  private static Path dataHome(){ return dir("XDG_DATA_HOME", userHome().resolve(".local").resolve("share")); }
  private static Path userHome(){ return Util.path(latin(variables.get("HOME"))).orElseThrow(); }
  private static List<Path> dataDirs(){ return dirs("XDG_DATA_DIRS", List.of(Path.of("/usr/local/share"), Path.of("/usr/share"))); }
  static List<Path> appDirs(){ return dataRoots().stream().map(d -> d.resolve("applications")).toList(); }
  private static List<Path> choiceFiles(){
    return Stream.of(List.of(dir("XDG_CONFIG_HOME", userHome().resolve(".config"))), dirs("XDG_CONFIG_DIRS", List.of(Path.of("/etc/xdg"))), appDirs()).flatMap(List::stream).flatMap(root -> Stream.concat(Stream.of(Objects.requireNonNullElse(variables.get("XDG_CURRENT_DESKTOP"), "").split(":")).map(de -> Util.lower(de)+"-mimeapps.list"), Stream.of("mimeapps.list")).map(root::resolve)).distinct().toList();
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
  private static Path dir(String name, Path fallback){ return Optional.ofNullable(variables.get(name)).flatMap(v -> Util.path(latin(v))).orElse(fallback); }
  private static List<Path> dirs(String name, List<Path> fallback){
    var v= variables.get(name);
    if (v == null || v.isBlank()){ return fallback; }
    return Stream.of(v.split(":")).flatMap(d -> Util.path(latin(d)).stream()).toList();
  }
  private static Stream<String> types(Path entry){ return Util.lines(entry).stream().filter(LinuxAssociations::typesLine).findFirst().stream().flatMap(LinuxAssociations::typesIn); }
  private static boolean typesLine(String l){ return l.indexOf('=') > 0 && l.substring(0, l.indexOf('=')).strip().equals("MimeType"); }
  private static Stream<String> typesIn(String line){ return split(line.substring(line.indexOf('=') + 1).strip()); }
  private static byte[] retyped(Path entry, Predicate<String> dropped){
    var lines= Util.lines(entry);
    var edited= lines.stream().map(l -> typesLine(l) && typesIn(l).map(Util::lower).anyMatch(dropped) ? "MimeType="+Util.join(typesIn(l).filter(t -> !dropped.test(Util.lower(t))).map(t -> t+";"), "", "") : l).toList();
    return edited.equals(lines) ? Util.content(entry) : latin(Util.join(edited, "\n", "\n"));
  }
  private static void reindexed(){
    var dir= data("applications");
    var byType= new TreeMap<String,ArrayList<String>>();
    ids(dir).forEach(e -> types(e.getValue()).forEach(t -> byType.computeIfAbsent(t, _ -> new ArrayList<>()).add(e.getKey())));
    if (byType.isEmpty()){ Util.ofV(() -> Files.deleteIfExists(dir.resolve("mimeinfo.cache"))); return; }
    Util.write(dir.resolve("mimeinfo.cache"), latin(byType.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", ""))));
  }
}

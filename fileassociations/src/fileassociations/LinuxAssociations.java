package fileassociations;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class LinuxAssociations implements Desk{
  static Consumer<List<String>> run= cmd -> Util.req(process(cmd));
  static Consumer<List<String>> start= cmd -> Util.of(process(cmd)::start);
  private static final Set<String> openers= Set.of("nautilus", "io.elementary.files", "caja", "dolphin", "thunar", "nemo", "nemo-desktop", "cosmic-files", "cosmic-files-applet", "xfdesktop", "pcmanfm", "pcmanfm-qt", "plasmashell");
  static Map<String,String> variables= Map.of();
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
mime=${XDG_DATA_HOME:-$HOME/.local/share}/mime
empty(){ [ -d "$mime/packages" ] && [ -z "$(ls -A "$mime/packages")" ]; }
bare(){ empty || return; find "$mime" -type f -exec rm -f {} +; empty || update-mime-database "$mime"; }
latest(){ [ "$(cat "$queue")" = "$ticket" ]; }
queue=$XDG_RUNTIME_DIR/fileassociations.refresh; ticket="$$ $(date +%s%N)"; echo "$ticket" > "$queue"
flock 9
latest && refresh "$1"
flock -u 9
sleep 6; flock 9; latest && nudge; forget "$1"; flock -u 9
if [ -n "$1" ] || empty; then sleep 30; flock 9; forget "$1"; latest && bare; flock -u 9; fi
flock 9; latest && rm "$queue"; flock -u 9
""";
  public Optional<Map<String,String>> opener(){ return awaited(() -> Util.mine(LinuxAssociations::opens).flatMap(p -> environ(p.pid()).stream()).findFirst(), LinuxAssociations::refreshing); }
  static <T> Optional<T> awaited(Supplier<Optional<T>> found, BooleanSupplier refreshing){
    for (var i= 0; i < 100; i += 1){
      var res= found.get();
      if (res.isPresent() || !refreshing.getAsBoolean()){ return res; }
      try{ Thread.sleep(100); }
      catch (InterruptedException e){ throw new AssertionError(e); }
    }
    return found.get();
  }
  static boolean refreshing(){ return Util.mine(_ -> true).anyMatch(p -> new String(proc(p.pid(), "cmdline"), StandardCharsets.ISO_8859_1).contains("\nqueue=$XDG_RUNTIME_DIR/fileassociations.refresh;")); }
  private static byte[] proc(long pid, String file){
    try{ return Files.readAllBytes(Path.of("/proc/"+pid+"/"+file)); }
    catch (IOException _){ return new byte[0]; }
  }
  @Override public <T> T call(Map<String,String> environment, Supplier<T> body){
    var outer= variables;
    variables= environment;
    try{ return body.get(); }
    finally{ variables= outer; }
  }
  static boolean opens(ProcessHandle.Info i){ return Util.named(i, openers) || i.arguments().filter(a -> a.length > 0 && a[0].endsWith("/ding.js")).isPresent(); }
  static Optional<Map<String,String>> environ(long pid){
    var all= Stream.of(new String(proc(pid, "environ"), StandardCharsets.ISO_8859_1).split("\0")).filter(v -> v.indexOf('=') > 0).toList();
    if (all.isEmpty()){ return Optional.empty(); }
    return Optional.of(all.stream().collect(Collectors.toMap(v -> v.substring(0, v.indexOf('=')), v -> v.substring(v.indexOf('=') + 1), (a, _) -> a)));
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
  static Path userHome(){ return Util.path(LinuxData.latin(variables.get("HOME"))).orElseThrow(); }
  static Optional<FilePath> onPath(String program){
    if (program.startsWith("/")){ return Util.filePath(LinuxData.latin(program)); }
    var dirs= Stream.of(variables.getOrDefault("PATH", "").split(":")).flatMap(d -> Util.path(LinuxData.latin(d)).stream());
    var all= dirs.flatMap(d -> Util.filePath(Util.joined(List.of(Util.bytes(d), LinuxData.latin("/"+program)))).stream()).toList();
    return all.stream().filter(p -> Files.isRegularFile(p.javaPath()) && Files.isExecutable(p.javaPath())).findFirst().or(() -> all.stream().findFirst());
  }
  public List<Shown> inEffect(FamilyId f){ return new LinuxData().inEffect(f); }
  public List<IconAssociation> associations(){ return new LinuxData().associations(); }
  public List<Kept> stored(FamilyId f){ return new LinuxData().items().getOrDefault(f, List.of()).stream().map(LinuxData.Item::kept).distinct().toList(); }
  public Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture){ return Images.pngs(fa, picture, LinuxData.sizes); }
  public Obstacles obstacles(FamilyId f, Map<Objective,List<byte[]>> icons){ return new LinuxData().set(f, icons).obstacles(); }
  public Obstacles commit(FamilyId f, Map<Objective,List<byte[]>> icons){ return carried(new LinuxData().set(f, icons), true); }
  public Obstacles release(FamilyId f, Predicate<String> gone){ return carried(new LinuxData().release(f, gone, false), false); }
  public Obstacles eradicate(FamilyId f){ return carried(new LinuxData().release(f, _ -> true, true), false); }
  private static Obstacles carried(LinuxData next, boolean always){
    var res= next.obstacles();
    if (res.none() && (always || !next.unchanged())){ applied(next); }
    return res;
  }
  private static void applied(LinuxData next){
    Predicate<Path> late= p -> LinuxData.appDirs().stream().anyMatch(p::startsWith) || LinuxData.fileName(p).endsWith("mimeapps.list");
    var mimes= next.mimes();
    next.delete.stream().filter(late.negate()).forEach(p -> Util.ofV(() -> Files.delete(p)));
    next.write.forEach((p, b) -> { if (!late.test(p)){ Util.write(p, b); } });
    next.links.forEach(LinuxAssociations::link);
    mimes.forEach(LinuxAssociations::rebuilt);
    next.delete.stream().map(Path::getParent).distinct().forEach(LinuxAssociations::emptied);
    newer(LinuxData.data("icons"));
    next.delete.stream().filter(late).forEach(p -> Util.ofV(() -> Files.delete(p)));
    next.write.forEach((p, b) -> { if (late.test(p)){ Util.write(p, b); } });
    next.launchers.entrySet().stream().filter(e -> !Files.exists(e.getKey())).forEach(e -> Util.write(e.getKey(), e.getValue(), "rwx------"));
    var deleted= next.delete.stream().filter(p -> p.getParent().equals(LinuxData.data("applications"))).map(LinuxData::fileName).toList();
    Stream.concat(next.write.keySet().stream(), next.delete.stream()).filter(p -> LinuxData.fileName(p).endsWith(".desktop")).flatMap(p -> LinuxData.appDirs().stream().filter(p::startsWith)).filter(d -> Files.exists(d.resolve("mimeinfo.cache"))).distinct().forEach(LinuxAssociations::reindexed);
    reindexed(LinuxData.data("applications"));
    Optional.ofNullable(variables.get("KDE_SESSION_VERSION")).ifPresent(v -> run.accept(List.of("kbuildsycoca"+v)));
    start.accept(List.of("setsid", "sh", "-c", refreshScript, "sh", String.join(" ", deleted)));
  }
  private static void link(Path link, Path target){
    Util.ofV(() -> Files.createDirectories(link.getParent()));
    Util.ofV(() -> Files.deleteIfExists(link));
    Util.of(() -> Files.createSymbolicLink(link, target));
  }
  private static void rebuilt(Path mime){
    Util.ofV(() -> Files.createDirectories(mime.resolve("packages")));
    run.accept(List.of("update-mime-database", LinuxData.latin(mime)));
  }
  private static void newer(Path icons){
    for (var theme : Util.entries(icons)){
      if (Files.isDirectory(theme)){ Util.ofV(() -> Files.setLastModifiedTime(theme, FileTime.fromMillis(Math.max(System.currentTimeMillis(), Files.getLastModifiedTime(theme).toMillis() + 1000)))); }
    }
  }
  private static void emptied(Path dir){
    var icons= LinuxData.data("icons");
    if (!dir.startsWith(icons) || dir.startsWith(icons.resolve("hicolor")) || dir.equals(icons) || !Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) || !Util.entries(dir).isEmpty()){ return; }
    Util.ofV(() -> Files.delete(dir));
    emptied(dir.getParent());
  }
  static void reindexed(Path dir){
    var byType= new TreeMap<String,ArrayList<String>>();
    LinuxData.desktopFiles(dir).sorted().forEach(p -> LinuxData.listedTypes(p).forEach(t -> byType.computeIfAbsent(t, _ -> new ArrayList<>()).add(LinuxData.idOf(dir, p))));
    if (byType.isEmpty()){ Util.ofV(() -> Files.deleteIfExists(dir.resolve("mimeinfo.cache"))); return; }
    Util.write(dir.resolve("mimeinfo.cache"), LinuxData.latin(byType.entrySet().stream().map(e -> e.getKey()+"="+String.join(";", e.getValue())+";\n").collect(Collectors.joining("", "[MIME Cache]\n", ""))));
  }
}

package fileassociationmanager;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

final class Code{
  record Line(String text, String key){}
  private final Draft draft;
  private final Os os;
  private final List<Line> lines= new ArrayList<>();
  private final boolean isFound;
  private Code(Draft draft, Os os, boolean isKnown){
    this.draft = draft;
    this.os = os;
    isFound = isKnown && !draft.family().matches("[a-z]+");
  }
  static List<Line> of(Draft draft, Os os, boolean isKnown){
    var res= new Code(draft, os, isKnown);
    res.add("var library= new FileAssociations(", "");
    res.add("  ...,  // one exception for each error", "");
    res.add("  asked -> yourQuestion(asked));", "");
    res.add("", "");
    res.write();
    return List.copyOf(res.lines);
  }
  static String key(int item){ return "item"+item; }
  private void add(String text, String key){ lines.add(new Line(text, key)); }
  private void write(){
    var paths= (draft.verb() == Draft.Verb.set ? draft.items() : List.<Draft.Item>of()).stream().flatMap(i -> java.util.stream.Stream.concat(i.opening().map(Opening::command).stream(), i.picture().stream())).toList();
    var programs= paths.stream().anyMatch(p -> p.startsWith(Demo.programs));
    var pictures= paths.stream().anyMatch(p -> p.startsWith(Demo.pictures));
    if (programs || pictures){
      add("var demo= Path.of(System.getProperty(\"user.home\"),", "");
      add("  \"file_association_demo\");", "");
    }
    if (programs){ add("var programs= demo.resolve(\"example_programs\");", ""); }
    if (pictures){ add("var pictures= demo.resolve(\"example_pictures\");", ""); }
    if (programs || pictures){ add("", ""); }
    var family= isFound ? "family" : "familyId("+quoted(draft.family())+")";
    if (isFound){
      add("var family= library.associations().stream()", "family");
      add("  .map(IconAssociation::familyId)", "family");
      add("  .filter(f -> f.name().equals(", "family");
      add("    "+quoted(draft.family())+"))", "family");
      add("  .findFirst().orElseThrow();", "family");
    }
    if (draft.verb() == Draft.Verb.eradicate){ add("library.eradicateAll("+family+");", "family"); return; }
    if (draft.verb() == Draft.Verb.release){
      add("library.releaseExtensions("+family+",", "family");
      add("  List.of("+(draft.items().isEmpty() ? "));" : ""), "");
      for (int i= 0; i < draft.items().size(); i += 1){ add("    extension("+quoted(draft.items().get(i).extension())+")"+(i + 1 < draft.items().size() ? "," : "));"), key(i)); }
      return;
    }
    add("library.setExtensions("+family+",", "family");
    listed(false, ",");
    listed(true, ");");
  }
  private void listed(boolean asked, String end){
    var note= asked ? "// asked: one question" : "// silent: no question";
    var some= draft.items(asked);
    if (some.isEmpty()){ add("  List.of()"+end+(asked ? "  // asked: nothing" : "  // silent: nothing"), ""); return; }
    add("  List.of(  "+note, "");
    for (var i : some){
      var key= key(draft.items().indexOf(i));
      add("    new Objective(extension("+quoted(i.extension())+"),", key);
      path(i.opening().map(Opening::command), key, ",");
      path(i.picture(), key, ")"+(i == some.getLast() ? ")"+end : ","));
    }
  }
  private void path(Optional<Path> path, String key, String end){
    if (path.isEmpty()){ add("      ...", key); return; }
    var p= path.get();
    var name= named(p.getFileName().toString());
    if (name.startsWith("%FF")){
      add("      path(Path.of(URI.create(programs.toUri()", key);
      add("        +"+quoted(name)+")))"+end, key);
      return;
    }
    if (p.startsWith(Demo.programs)){ nested("programs", Demo.programs.relativize(p), key, end); return; }
    if (p.startsWith(Demo.pictures)){ nested("pictures", Demo.pictures.relativize(p), key, end); return; }
    add("      path(Path.of(", key);
    wrapped(p.toString().replace('\\', '/'), key, "))"+end);
  }
  private void nested(String folder, Path inside, String key, String end){
    var text= named(inside.toString().replace('\\', '/'));
    if (quoted(text).length() < 26){ add("      path("+folder+".resolve("+quoted(text)+"))"+end, key); return; }
    add("      path("+folder+".resolve(", key);
    wrapped(text, key, "))"+end);
  }
  private void wrapped(String text, String key, String end){
    var pieces= new ArrayList<String>();
    var open= "";
    for (var m : java.util.regex.Pattern.compile("(.)\\1{19,}|[^/]*/|[^/]+").matcher(text).results().toList()){
      var isRepeated= m.group(1) != null;
      if (!open.isEmpty() && (isRepeated || quoted(open+m.group()).length() > 34)){
        pieces.add(quoted(open));
        open = "";
      }
      if (isRepeated){ pieces.add(quoted(m.group(1))+".repeat("+m.group().length()+")"); }
      else{ open += m.group(); }
    }
    pieces.add(quoted(open));
    for (int i= 0; i < pieces.size(); i += 1){ add("        "+(i == 0 ? "" : "+")+pieces.get(i)+(i + 1 == pieces.size() ? end : ""), key); }
  }
  private String named(String text){
    if (Os.here.end.isEmpty() || !text.endsWith(Os.here.end)){ return text+(text.contains(".") ? "" : os.end); }
    return text.substring(0, text.length() - Os.here.end.length())+os.end;
  }
  private static String quoted(String text){ return "\""+text.chars().mapToObj(c -> c == '"' || c == '\\' ? "\\"+(char)c : c < ' ' || c > '~' ? "\\u%04X".formatted(c) : ""+(char)c).collect(Collectors.joining())+"\""; }
  static String program(Draft draft, Os os, boolean isKnown){
    var res= new Code(draft, os, isKnown);
    res.write();
    return """
      import static fileassociations.FileAssociations.*;

      import fileassociations.*;
      import java.net.URI;
      import java.nio.file.Path;
      import java.util.*;
      import javax.swing.JOptionPane;

      class Example{
        public static void main(String[] args){
          var library= new FileAssociations(
            (family, asked) -> new RuntimeException("Refused: the person said no"),
            (family, notWritable, blocked) -> new RuntimeException("NotAble: "+notWritable+" "+blocked),
            (family, objective) -> new RuntimeException("ReservedExtension: "+objective.extension()),
            (family, objective, wrong) -> new RuntimeException("NoPicture: "+wrong),
            () -> new RuntimeException("NoScreen"),
            () -> new RuntimeException("NoOpener"),
            svg -> Optional.empty(),
            asked -> JOptionPane.showConfirmDialog(null, "Change "+asked.size()+" extensions?") == JOptionPane.YES_OPTION);
      """+res.lines.stream().map(l -> l.text().isEmpty() ? "\n" : "    "+l.text()+"\n").collect(Collectors.joining())+"  }\n}\n";
  }
}

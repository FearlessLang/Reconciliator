package fileassociationmanager;

import java.util.Locale;
import java.util.Optional;

final class Names{
  static Optional<String> family(Model model, String name){
    if (model.isFamily(name)){ return Optional.empty(); }
    if (name.isEmpty()){ return Optional.of("A family needs a name, such as mytools."); }
    var small= name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    var hint= model.isFamily(small) ? " For example: "+small+"." : "";
    return Optional.of(wrong(name, "[a-z]").map(c -> "\""+c+"\" is not allowed in the name of a family. Use only the small letters a to z."+hint).orElseGet(() -> "\""+name+"\" is a reserved name. Try "+name+"tools."));
  }
  static Optional<String> extension(Model model, String name){
    if (model.isExtension(name)){ return Optional.empty(); }
    return Optional.of(wrong(name, "[a-z0-9]").map(c -> "\""+c+"\" is not allowed in an extension. Use only the small letters a to z and the digits 0 to 9.").orElse("Write an extension, such as mynote."));
  }
  static String typed(String extension){ return extension.strip().replaceFirst("^[.]", ""); }
  private static Optional<String> wrong(String name, String good){ return name.codePoints().mapToObj(Character::toString).filter(c -> !c.matches(good)).findFirst(); }
  static Optional<String> trouble(Model model, Draft d){
    var family= family(model, d.family());
    if (family.isPresent()){ return family; }
    if (d.verb() == Draft.Verb.eradicate){ return Optional.empty(); }
    if (d.items().isEmpty()){ return Optional.of("Add an extension first."); }
    var twice= d.extensions().stream().filter(e -> d.extensions().indexOf(e) != d.extensions().lastIndexOf(e)).findFirst();
    if (twice.isPresent()){ return Optional.of("."+twice.get()+" is in this call twice."); }
    var wrong= d.extensions().stream().flatMap(e -> extension(model, e).stream()).findFirst();
    if (wrong.isPresent() || d.verb() == Draft.Verb.release){ return wrong; }
    return d.items().stream().filter(i -> i.opening().isEmpty() || i.picture().isEmpty()).findFirst().map(i -> "Choose a "+(i.opening().isEmpty() ? "program" : "picture")+" for ."+i.extension()+".");
  }
}

package fileassociationmanager;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

record Draft(Verb verb, String family, List<Item> items){
  enum Verb{ set, release, eradicate }
  record Item(String extension, Optional<Opening> opening, Optional<Path> picture, boolean asked){
    Item named(String extension){ return new Item(extension, opening, picture, asked); }
    Item opened(Opening o){ return new Item(extension, Optional.of(o), picture, asked); }
    Item pictured(Path p){ return new Item(extension, opening, Optional.of(p), asked); }
    Item asked(boolean asked){ return new Item(extension, opening, picture, asked); }
  }
  static Draft set(String family, Item... items){ return new Draft(Verb.set, family, List.of(items)); }
  static Draft release(String family, String... extensions){ return new Draft(Verb.release, family, Stream.of(extensions).map(Draft::bare).toList()); }
  static Draft eradicate(String family){ return new Draft(Verb.eradicate, family, List.of()); }
  static Item bare(String extension){ return new Item(extension, Optional.empty(), Optional.empty(), false); }
  static Item item(String extension, String program, String picture){ return new Item(extension, Optional.of(new Opening(Demo.program(program), Optional.empty())), Optional.of(Demo.picture(picture)), false); }
  static Item asked(String extension, String program, String picture){ return item(extension, program, picture).asked(true); }
  List<String> extensions(){ return items.stream().map(Item::extension).toList(); }
  List<Item> items(boolean asked){ return items.stream().filter(i -> i.asked() == asked).toList(); }
  Draft in(String family){ return new Draft(verb, family, items); }
  Draft with(int at, UnaryOperator<Item> change){
    var res= new java.util.ArrayList<>(items);
    res.set(at, change.apply(res.get(at)));
    return new Draft(verb, family, List.copyOf(res));
  }
  Draft without(int at){
    var res= new java.util.ArrayList<>(items);
    res.remove(at);
    return new Draft(verb, family, List.copyOf(res));
  }
  Draft plus(Item item){ return new Draft(verb, family, Stream.concat(items.stream(), Stream.of(item)).toList()); }
}

package fileassociationmanager;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

record Opening(Path program, Optional<String> through){
  static Optional<Path> opener(){ return Optional.ofNullable(System.getProperty("jpackage.app-path")).map(p -> Path.of(p)).map(p -> Os.here == Os.mac ? p.resolveSibling("file_association_opener") : p); }
  static boolean isOpener(Path program){ return Types.base(program).equals(Os.here == Os.mac ? "file_association_opener" : "file_association_manager"); }
  static Opening chosen(Path program){ return new Opening(program, Desk.here.through(program)); }
  static Optional<Opening> of(List<String> lines){
    if (lines.isEmpty()){ return Optional.empty(); }
    try{
      var program= Path.of(lines.getFirst());
      var through= lines.stream().skip(1).findFirst();
      return Optional.of(new Opening(through.map(t -> Desk.here.present(program, t)).orElse(program), through));
    }
    catch (InvalidPathException _){ return Optional.empty(); }
  }
  List<String> lines(){ return Stream.concat(Stream.of(program.toString()), through.stream()).toList(); }
  private static Path place(String extension){ return Desk.here.ownFolder().resolve("through").resolve(Types.fileName(extension)+".txt"); }
  static Optional<Opening> remembered(String extension){ return of(Demo.read(place(extension))); }
  Path command(){ return through.isEmpty() ? program : opener().orElseThrow(); }
  void remember(String extension){ if (through.isPresent()){ Demo.write(place(extension), lines()); } }
}

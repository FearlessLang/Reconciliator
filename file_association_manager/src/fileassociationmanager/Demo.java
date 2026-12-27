package fileassociationmanager;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

final class Demo{
  static final Path folder= Path.of(System.getProperty("user.home"), "file_association_demo");
  static final Path files= folder.resolve("example_files");
  static final Path programs= folder.resolve("example_programs");
  static final Path pictures= folder.resolve("example_pictures");
  static final Path viewers= Path.of(System.getProperty("fileassociationmanager.viewers"));
  static final List<String> families= List.of("mytools", "othertools");
  static final List<String> extensions= List.of("mynote", "mylist", "mydata");
  static final List<String> examples= List.of("note1.mynote", "note2.mynote", "list1.mylist", "data1.mydata", "this & that.mylist");
  static Path program(String name){
    if (Os.here == Os.linux && name.startsWith("%FF")){ return Path.of(URI.create(programs.toUri().toString().replaceFirst("/?$", "/")+name)); }
    var here= Os.here == Os.windows ? name : name.replace("\uD83D", half);
    return programs.resolve(here.contains(".") ? here : here+Os.here.end);
  }
  private static final String half= "\\uD83D";
  static String text(Path p){ return p.toString().contains("\uFFFD") ? p.toUri().getRawPath() : p.toString().replace(half, "\uD83D").replace('\\', '/'); }
  static Path picture(String name){ return pictures.resolve(name.substring(name.indexOf('/') + 1)+".png"); }
  static Path exported(Picture p){ return drawn(picture(p.name()), Picture.drawn(Picture.document(p.file()).orElseThrow(), 512)); }
  static Path kept(BufferedImage image, String name){ return drawn(pictures.resolve(name+".png"), image); }
  private static Path drawn(Path file, BufferedImage image){
    try{
      Files.createDirectories(pictures);
      return Files.write(file, Picture.png(image));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void create(){
    Desk.here.settled(Desk.here.keep(new Draft(Draft.Verb.set, families.getFirst(), extensions.stream().map(Draft::bare).toList()), List.of()));
    try{
      for (var d : List.of(files, programs, pictures)){ Files.createDirectories(d); }
      for (var f : examples){ if (!Files.exists(files.resolve(f))){ Files.writeString(files.resolve(f), "This is the text of the file "+f+"\nThe demo made this file. You can change it, or delete it.\n"); } }
      Steps.pictures.stream().map(Picture::named).forEach(Demo::exported);
      var wide= new BufferedImage(400, 200, BufferedImage.TYPE_INT_ARGB);
      for (int i= 0; i < 2; i += 1){ wide.createGraphics().drawImage(Pic.of("animal/cat").buffered(200), 200*i, 0, null); }
      kept(wide, "not_square");
      Desk.here.examples();
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void viewer(String kind, Path to) throws IOException{ if (!Files.exists(to)){ Files.copy(viewers.resolve(kind+Os.here.end), to, java.nio.file.StandardCopyOption.COPY_ATTRIBUTES); } }
  static void gone(Path folder){
    if (!Files.exists(folder)){ return; }
    try (var all= Files.walk(folder)){ all.sorted(Comparator.reverseOrder()).forEach(Demo::deleted); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void deleted(Path file){
    try{ Files.delete(file); }
    catch (IOException _){}
  }
  static BufferedImage icon(Path program, int size){
    var name= Types.base(program);
    return Look.square(size, d -> {
      var g= Look.smooth(d);
      g.setColor(name.endsWith("v1") ? new Color(0x1F6FD0) : name.endsWith("v2") ? new Color(0x2A8A3E) : name.endsWith("v3") ? new Color(0xC2560A) : new Color(0x20242E));
      g.fill(Look.round(size*0.04, size*0.04, size*0.92, size*0.92, size*0.2));
      Look.centered(g, name.startsWith("byte") ? "01" : name.matches("(bat|cmd).*") ? ">_" : name.contains("viewer") ? "T" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT), Look.font(size*(name.matches("(byte|bat|cmd).*") ? 0.5 : 0.66), true), Color.white, 0, size*(name.matches("(byte|bat|cmd).*") ? 0.68 : 0.74), size);
      g.dispose();
    });
  }
  static List<Program> found(){
    try (var all= Files.list(programs)){ return all.filter(Desk.here::isProgram).sorted(Comparator.comparing((Path f) -> !f.getFileName().toString().matches("(text|byte)_viewer_v.*")).thenComparing(Comparator.naturalOrder())).map(f -> new Program(f, shown(f), java.util.Set.of(Program.Clue.folder), java.util.Set.of(), 0)).toList(); }
    catch (IOException _){ return List.of(); }
  }
  static Path usable(Path chosen){
    var known= Picture.all.stream().filter(p -> p.file().equals(chosen)).findFirst();
    if (known.isPresent()){ return exported(known.get()); }
    var kind= Types.extension(chosen);
    if (kind.equals("png")){ return chosen; }
    if (kind.equals("svg")){ return Picture.document(chosen).map(d -> kept(Picture.drawn(d, 512), Types.base(chosen))).orElse(chosen); }
    if (kind.equals("ico")){ return kept(new Pic(s -> Desk.here.programIcon(chosen, s)).buffered(256), Types.base(chosen)); }
    return Photo.read(chosen).map(i -> kept(i, Types.base(chosen))).orElse(chosen);
  }
  static List<String> read(Path file){
    try{ return Files.readAllLines(file); }
    catch (IOException _){ return List.of(); }
  }
  static void write(Path file, List<String> lines){
    try{
      Files.createDirectories(file.getParent());
      Files.write(file, lines);
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static boolean isExample(Path program){ return program.startsWith(programs); }
  static boolean isDrawn(Path program){ return isExample(program) || !Files.exists(program) && Steps.famous.contains(program); }
  static String shown(Path program){ return java.util.regex.Pattern.compile("[\\uD800-\\uDFFF]").matcher(program.getFileName().toString().replaceFirst("[.](exe|app)$", "")).replaceAll(m -> "\\\\u%04X".formatted((int)m.group().charAt(0))); }
}

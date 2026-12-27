package fileassociationmanager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.swing.JPanel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import fileassociations.FileAssociations;
import fileassociations.Objective;

import fileassociationmanager.Program.Clue;

class ManagerTest{
  @TempDir Path dir;
  static Program program(String path, Set<String> claims, int uses, Clue... clues){ return new Program(Path.of(path), Path.of(path).getFileName().toString(), Set.of(clues), claims, uses); }
  static long painted(BufferedImage i){ return Stream.of(i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth())).flatMapToInt(java.util.Arrays::stream).filter(p -> p >>> 24 > 200).count(); }
  @Test void everyKindHasAPictureAndSuggestions(){
    for (var k : Types.kinds){
      assertTrue(Files.isRegularFile(Picture.named(k.picture()).file()), k.name());
      assertEquals(k == Types.other, k.programs().isEmpty(), k.name());
    }
    for (var t : Types.types.keySet()){
      var suggested= Picture.suggested(t, 60);
      assertTrue(suggested.size() >= 10, t+" "+suggested.size());
      assertEquals(suggested.size(), new HashSet<>(suggested).size());
    }
  }
  @Test void everyTypeCanBeAnExtension(){
    for (var t : Types.types.values()){
      assertTrue(t.extension().matches("[a-z0-9]+"), t.extension());
      assertTrue(t.name().length() > 2 && t.name().length() < 28, t.name());
    }
  }
  @Test void extensionOfAFile(){
    assertEquals("csv", Types.extension(Path.of("a", "b.C.CSV")));
    assertEquals("", Types.extension(Path.of("a.b", "readme")));
    assertEquals("", Types.extension(Path.of("a.")));
  }
  @Test void everyWordBelongsToAPicture() throws IOException{
    for (var l : Files.readAllLines(Picture.folder.resolve("words.txt"))){ assertTrue(Files.isRegularFile(Picture.named(l.substring(0, l.indexOf(' '))).file()), l); }
  }
  @Test void everyPictureCanBeDrawn(){
    Picture.all.parallelStream().forEach(p -> {
      assertTrue(painted(new Pic(p.pic()::at).buffered(32)) > 40, p.name());
      var size= Picture.document(p.file()).orElseThrow().size();
      assertEquals(size.width, size.height, p.name());
    });
  }
  @Test void searchFindsTheNamedPictureFirst(){
    assertEquals("animal/cat", Picture.searched(" Cat ").getFirst().name());
    assertEquals("vehicle/rocket", Picture.searched("rocket").getFirst().name());
    assertEquals(Picture.all, Picture.searched("  "));
    assertEquals(List.of(), Picture.searched("zzzz"));
    assertEquals(Picture.searched("cat"), Picture.searched("cat zzzz"));
    assertEquals("vehicle/car", Picture.searched("red car").getFirst().name());
    for (var w : List.of("dogs dog", "boxes box", "glasses glass", "cars car")){ assertTrue(Picture.searched(w.split(" ")[0]).containsAll(Picture.searched(w.split(" ")[1])), w); }
    for (var w : List.of("xmas", "excel", "house", "home", "birthday", "love", "money", "music", "photo", "video", "red", "cute", "scary", "school", "holiday")){ assertTrue(Picture.searched(w).size() > 2, w); }
  }
  @Test void everyGroupStartsWithItsFacesAndMixesItsPictures(){
    for (var g : IconPicker.groups.stream().filter(g -> !g.equals("suggested")).toList()){
      var all= IconPicker.of(g, "");
      assertEquals(IconPicker.faces(g), all.stream().limit(IconPicker.faces(g).size()).map(Picture::name).toList());
      assertEquals(all.size(), Set.copyOf(all).size());
      if (!g.equals("all")){ assertEquals(Picture.all.stream().filter(p -> p.group().equals(g)).collect(Collectors.toSet()), Set.copyOf(all)); }
    }
    assertTrue(IconPicker.of("animal", "").stream().limit(20).filter(p -> p.name().contains("armadillo")).count() < 2);
  }
  @Test void bestProgramsComeFirst(){
    var viewer= program("viewer.exe", Set.of("png", "jpg"), 0, Clue.declared);
    var similar= program("similar.exe", Set.of("gif", "bmp"), 3, Clue.menu);
    var known= program("gimp.exe", Set.of(), 0, Clue.folder);
    var other= program("other.exe", Set.of("mp3"), 90, Clue.menu, Clue.used);
    var all= List.of(other, similar, known, viewer);
    assertEquals(List.of(viewer, known, similar), Ranking.best(all, List.of("png")));
    assertEquals(List.of(other), Ranking.others(all, List.of("png")));
    assertEquals("Made for .png files", Ranking.reason(viewer, List.of("png")));
    assertEquals("Good with pictures", Ranking.reason(similar, List.of("png")));
    assertEquals("You use it often", Ranking.reason(other, List.of("png")));
  }
  @Test void versionsInTheNameOfAProgramAreKnown(){
    for (var n : List.of("gimp-2.10.exe", "gimp-3.exe", "gimp.exe", "krita4.exe", "photoshop.exe")){ assertEquals(50, Ranking.fit(program(n, Set.of(), 0), "xcf"), n); }
    for (var n : List.of("gimpel.exe", "wpsupdate.exe", "etcher.exe", "gim.exe")){ assertEquals(0, Ranking.fit(program(n, Set.of(), 0), "xcf") + Ranking.fit(program(n, Set.of(), 0), "xlsx"), n); }
    assertEquals(50, Ranking.fit(program("notepad.exe", Set.of(), 0), "csv"));
    assertEquals(0, Ranking.fit(program("notepad.exe", Set.of(), 0), "xlsx"));
  }
  @Test void everyWordOfATypeFindsAPicture(){
    Types.kinds.forEach(k -> k.words().forEach(w -> assertFalse(Picture.searched(w).isEmpty(), k.name()+" "+w)));
    Types.types.values().forEach(t -> t.words().forEach(w -> assertFalse(Picture.searched(w).isEmpty(), t.extension()+" "+w)));
  }
  @Test void everyPictureNamedInTheCodeExists() throws IOException{
    var name= java.util.regex.Pattern.compile("[\" |]((?:"+String.join("|", IconPicker.groups)+")/[a-z0-9_]+)(?=[\" ])");
    try (var files= Files.list(Path.of("file_association_manager", "src", "fileassociationmanager"))){
      var all= files.filter(f -> Types.extension(f).equals("java")).flatMap(f -> name.matcher(text(f)).results()).map(m -> m.group(1)).distinct().toList();
      assertTrue(all.size() > 20, ""+all.size());
      all.forEach(n -> assertNotNull(Picture.named(n), n));
    }
  }
  private static String text(Path file){
    try{ return Files.readString(file); }
    catch (IOException e){ throw new java.io.UncheckedIOException(e); }
  }
  @Test void aForgottenPictureIsDrawnAgain(){
    var count= new java.util.concurrent.atomic.AtomicInteger();
    var pic= new Pic(s -> new BufferedImage(s, s + count.incrementAndGet(), BufferedImage.TYPE_INT_ARGB));
    assertEquals(17, pic.at(16).getHeight(null));
    assertEquals(17, pic.at(16).getHeight(null));
    pic.forget();
    assertEquals(18, pic.at(16).getHeight(null));
    assertEquals(18, pic.at(16).getHeight(null));
  }
  private Path image(String name, int w, int h) throws IOException{
    var res= dir.resolve(name);
    ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB), "png", res.toFile());
    return res;
  }
  private String refused(Path picture){
    var objective= new Objective(FileAssociations.extension("fassoctest"), FileAssociations.path(runtime), FileAssociations.path(picture));
    return assertThrows(Failed.class, () -> Library.asking(_ -> true).setExtensions(FileAssociations.familyId("fassocmine"), List.of(objective), List.of())).getMessage();
  }
  @Test void wrongPicturesAreExplained() throws IOException{
    assertEquals("The library threw your exception for NoPicture: this picture is not square. Nothing changed.", refused(image("wide.png", 40, 30)));
    assertEquals("The library threw your exception for NoPicture: this picture is damaged. Nothing changed.", refused(Files.write(dir.resolve("broken.png"), java.util.Arrays.copyOf(Files.readAllBytes(image("good.png", 40, 40)), 50))));
    assertEquals("The library threw your exception for NoPicture: this file is not a picture in the format SVG or PNG. Nothing changed.", refused(Files.writeString(dir.resolve("a.gif"), "GIF89a")));
    assertEquals("The library threw your exception for NoPicture: there is no picture at this place. Nothing changed.", refused(dir.resolve("nothing.png")));
  }
  private Path photo(int turn) throws IOException{
    var image= new BufferedImage(96, 64, BufferedImage.TYPE_INT_RGB);
    var g= image.createGraphics();
    g.setColor(java.awt.Color.white);
    g.fillRect(0, 0, 96, 64);
    g.setColor(java.awt.Color.red);
    g.fillRect(16, 0, 32, 32);
    g.dispose();
    var out= new java.io.ByteArrayOutputStream();
    ImageIO.write(image, "jpg", out);
    var plain= ByteBuffer.wrap(out.toByteArray());
    var start= 4 + plain.getShort(4);
    var exif= ByteBuffer.allocate(36).putInt(0xFFE10022).put("Exif\0\0".getBytes()).put("MM\0*".getBytes()).putInt(8).putShort((short)1).putShort((short)0x112).putShort((short)3).putInt(1).putShort((short)turn).array();
    var all= ByteBuffer.allocate(plain.capacity() + exif.length).put(plain.array(), 0, start).put(exif).put(plain.array(), start, plain.capacity() - start);
    return Files.write(dir.resolve("photo"+turn+".jpg"), all.array());
  }
  @Test void photosAreTurnedAndCutToASquare() throws IOException{
    var corners= List.of("8 8", "56 8", "56 56", "8 56", "8 8", "56 8", "56 56", "8 56");
    for (int turn= 1; turn <= 8; turn += 1){
      var image= Photo.read(photo(turn)).orElseThrow();
      assertEquals(64, image.getWidth());
      assertEquals(64, image.getHeight());
      var red= Stream.of("8 8", "56 8", "56 56", "8 56").filter(c -> (image.getRGB(Integer.parseInt(c.split(" ")[0]), Integer.parseInt(c.split(" ")[1])) & 0xFF) < 100).toList();
      assertEquals(List.of(corners.get(turn - 1)), red, "turn "+turn);
    }
  }
  @Test void listKeepsTheSelectionWhenTheItemsChange(){
    var list= new Listed<String>(0, 20, false, true, (_, _, _) -> {}).keyed(s -> s.charAt(0));
    list.show(List.of("a1", "b1", "c1"));
    list.setSelectedIndices(new int[]{0, 2});
    list.show(List.of("c2", "d2", "a2"));
    assertEquals(List.of("c2", "a2"), list.getSelectedValuesList());
  }
  private static JPanel box(int w, int h){ return Flex.sized(new JPanel(), w, h); }
  @Test void flexGivesTheSpareRoomToWhatGrows(){
    var a= box(30, 10);
    var b= Flex.grow(box(20, 20));
    var c= Flex.tall(box(10, 5));
    var row= Flex.padded(Flex.row(5, a, b, c), 1, 2, 3, 4);
    assertEquals(new Dimension(76, 24), row.getPreferredSize());
    row.setSize(176, 44);
    row.doLayout();
    assertEquals(List.of("2 16 30 10", "37 11 120 20", "162 1 10 40"), Stream.of(a, b, c).map(ManagerTest::place).toList());
  }
  private static String place(Component c){ return c.getX()+" "+c.getY()+" "+c.getWidth()+" "+c.getHeight(); }
  @Test void eachFolderOfPicturesHasItsGroup(){ assertEquals(Picture.all.stream().map(Picture::group).distinct().filter(g -> !g.equals("fearless")).toList(), IconPicker.groups.subList(2, IconPicker.groups.size())); }
  @Test void theDeskShowsItsTypesAndPrograms(){
    assertTrue(Desk.here.isProgram(runtime));
    assertFalse(Desk.here.isProgram(Picture.named("animal/cat").file()));
    assertEquals(runtime, Desk.here.pickable(runtime));
    assertFalse(Desk.here.programName(runtime).isBlank());
    for (int s : new int[]{16, 32, 256}){
      assertTrue(painted(new Pic(n -> Desk.here.typeIcon("csv", n)).buffered(s)) > s*s/8);
      assertTrue(painted(new Pic(n -> Desk.here.programIcon(runtime, n)).buffered(s)) > s*s/8);
    }
    var programs= Desk.here.programs(Library.asking(_ -> true).associations());
    assertFalse(programs.isEmpty());
    programs.forEach(p -> assertFalse(p.name().isBlank(), p.path().toString()));
  }
  @Test void aPictureInTheFormatIcoIsShown() throws IOException{
    var image= new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
    image.createGraphics().fillRect(0, 0, 32, 32);
    var indexed= new BufferedImage(64, 64, BufferedImage.TYPE_BYTE_INDEXED);
    indexed.createGraphics().drawImage(image, 0, 0, null);
    for (var i : List.of(image, indexed)){
      for (var isPng : List.of(true, false)){
        var out= new java.io.ByteArrayOutputStream();
        ImageIO.write(i, isPng ? "png" : "bmp", out);
        var one= isPng ? out.toByteArray() : java.util.Arrays.copyOfRange(out.toByteArray(), 14, out.size() + 8*64);
        if (!isPng){ ByteBuffer.wrap(one).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(8, 128); }
        var ico= ByteBuffer.allocate(22 + one.length).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort((short)0).putShort((short)1).putShort((short)1).put((byte)64).put((byte)64).putShort((short)0).putShort((short)1).putShort((short)(i == image ? 24 : 8)).putInt(one.length).putInt(22).put(one);
        var file= Files.write(dir.resolve("a.ico"), ico.array());
        var shown= new Pic(s -> Desk.here.programIcon(file, s)).buffered(64);
        assertTrue((shown.getRGB(10, 10) & 0xFF) > 240 && (shown.getRGB(50, 50) & 0xFF) < 16 && shown.getRGB(50, 50) >>> 24 > 250, isPng+" "+i.getType());
      }
    }
  }
  @Test void aCorruptedFileCountsAsMissing(){ assertEquals(Optional.empty(), Opening.of(List.of("\0\0\0"))); }
  @Test void wrongNamesAreExplained(){
    var model= new Model();
    assertEquals(Optional.empty(), Names.family(model, "examplefamily"));
    assertEquals(Optional.of("\"F\" is not allowed in the name of a family. Use only the small letters a to z. For example: examplefamily."), Names.family(model, "exampleFamily"));
    assertEquals(Optional.of("\"7\" is not allowed in the name of a family. Use only the small letters a to z."), Names.family(model, "7"));
    assertEquals(Optional.of("\"drive\" is a reserved name. Try drivetools."), Names.family(model, "drive"));
    assertEquals(Optional.of("A family needs a name, such as mytools."), Names.family(model, ""));
    assertEquals(Optional.of("\"M\" is not allowed in an extension. Use only the small letters a to z and the digits 0 to 9."), Names.extension(model, "My Note"));
    assertEquals("mynote", Names.typed(" .mynote"));
  }
  @Test void aCallThatIsNotReadyIsExplained(){
    var model= new Model();
    var ready= Draft.item("mynote", "text_viewer_v1", "animal/cat");
    assertEquals(Optional.empty(), Names.trouble(model, Draft.set("mytools", ready)));
    assertEquals(Optional.of("Add an extension first."), Names.trouble(model, Draft.set("mytools")));
    assertEquals(Optional.of(".mynote is in this call twice."), Names.trouble(model, Draft.set("mytools", ready, ready)));
    assertEquals(Optional.of("Choose a program for .mylist."), Names.trouble(model, Draft.set("mytools", ready, Draft.bare("mylist"))));
    assertEquals(Optional.of("Choose a picture for .mylist."), Names.trouble(model, Draft.set("mytools", Draft.bare("mylist").opened(new Opening(runtime, Optional.empty())))));
    assertEquals(Optional.empty(), Names.trouble(model, Draft.release("mytools", "mylist")));
  }
  private static Held held(String family, String extension){ return new Held(family, extension, Optional.empty(), family, Pic.of("symbol/ok")); }
  private static String drawn(List<Held> before, List<Held> now, Draft d, boolean applied){
    return Held.boxes(before, now, d, applied, Set.of()).stream().map(b -> b.family()+": "+b.all().stream().map(s -> s.held().extension()+" "+s.state()).collect(Collectors.joining(" "))).collect(Collectors.joining(", "));
  }
  @Test void theDiagramShowsTheRivalFamilies(){
    var before= List.of(held("mytools", "mylist"), held("mytools", "mynote"));
    var takes= Draft.set("othertools", Draft.bare("mylist"));
    assertEquals("othertools: mylist planned, mytools: mylist yields", drawn(before, before, takes, false));
    assertEquals("othertools: mylist opens, mytools: mylist left", drawn(before, Held.after(before, takes, Os.windows), takes, true));
    var both= Held.after(before, takes, Os.linux);
    assertEquals("othertools: mylist opens, mytools: mylist waits", drawn(before, both, takes, true));
    var gives= Draft.release("othertools", "mylist");
    assertEquals("othertools: mylist leaving, mytools: mylist waits", drawn(both, both, gives, false));
    assertEquals("othertools: mylist left, mytools: mylist opens", drawn(both, Held.after(both, gives, Os.linux), gives, true));
  }
  @Test void anExplainedStepShowsTheFamilyOfThisComputer(){
    for (var s : Steps.all.get(Os.here).stream().filter(s -> !s.scene().isEmpty()).toList()){
      var named= s.scene().getFirst();
      var real= new Held(named.family(), named.extension(), named.opening(), named.owner(), Pic.of("symbol/ok"));
      var other= held("fassocother", "fassocback");
      assertEquals(List.of(real), s.before(Os.here, List.of(other, real)));
      assertEquals(s.scene(), s.before(Os.here, List.of(other)));
    }
  }
  @Test void aFamilyOfAnotherProgramIsFoundInTheResultOfAssociations(){
    assertTrue(Code.program(Draft.eradicate("mytools"), Os.here, true).contains("library.eradicateAll(familyId(\"mytools\"));"));
    assertTrue(Code.program(Draft.eradicate("7-zip"), Os.here, true).contains("library.eradicateAll(family);"));
    assertTrue(Code.program(Draft.eradicate(""), Os.here, false).contains("library.eradicateAll(familyId(\"\"));"));
  }
  @Test void theKeyboardStaysInTheOpenSheet(){
    var room= new javax.swing.JRootPane();
    var sheet= new javax.swing.JPanel();
    var field= new javax.swing.JTextField();
    var behind= new javax.swing.JTextField();
    sheet.add(field);
    room.getContentPane().add(behind);
    room.setGlassPane(sheet);
    assertTrue(Focus.isReachable(room, behind));
    sheet.setVisible(true);
    assertTrue(Focus.isReachable(room, field));
    assertFalse(Focus.isReachable(room, behind));
  }
  @Test void longPathsAreCutInShortLines(){
    var far= new Opening(Path.of("C:/Users/somebody/Desktop/some_reader/some_reader_3.6.1_64.exe"), Optional.empty());
    var drafts= Stream.concat(Stream.of(Draft.set("mytools", Draft.item("mynote", "text_viewer_v1", "animal/cat").opened(far))), Steps.all.get(Os.here).stream().flatMap(s -> s.does().stream()));
    assertEquals(List.of(), drafts.flatMap(d -> Code.of(d, Os.here, true).stream()).map(Code.Line::text).filter(t -> t.length() > 52).toList());
  }
  @Test void everyCopiedProgramCompiles() throws IOException{
    var file= dir.resolve("Example.java");
    for (var os : Os.values()){
      for (var d : Steps.all.get(os).stream().flatMap(s -> s.does().stream()).toList()){
        Files.writeString(file, Code.program(d, os, true));
        var said= new java.io.StringWriter();
        var out= new java.io.PrintWriter(said);
        assertEquals(0, java.util.spi.ToolProvider.findFirst("javac").orElseThrow().run(out, out, "-proc:none", "-d", dir.toString(), "-cp", System.getProperty("java.class.path"), file.toString()), () -> said+text(file));
      }
    }
  }
  private static final String type= "fassocback";
  private static final Path runtime= Path.of(ProcessHandle.current().info().command().orElseThrow());
  private static Draft gives(String family, String animal){ return Draft.set(family, new Draft.Item(type, Optional.of(new Opening(runtime, Optional.empty())), Optional.of(Picture.named("animal/"+animal).file()), false)); }
  private static String now(){ return Library.asking(_ -> true).associations().stream().filter(a -> a.extension().name().equals(type)).toList().toString(); }
  private static Optional<RuntimeException> applied(Model model, Draft d){
    var end= new CompletableFuture<Optional<RuntimeException>>();
    EventQueue.invokeLater(() -> model.apply(d, end::complete));
    return end.orTimeout(1, TimeUnit.MINUTES).join();
  }
  @Test void undoBringsEverythingBack(){
    assertFalse(Desk.here.isKept());
    var other= FileAssociations.familyId("fassocother");
    var library= Library.asking(_ -> true);
    try{
      library.setExtensions(other, List.of(new Objective(FileAssociations.extension(type), FileAssociations.path(runtime), FileAssociations.path(Picture.named("animal/dog").file()))), List.of());
      var before= now();
      var model= new Model();
      for (var calls : List.of(List.of(gives("fassocmine", "cat")), List.of(gives("fassocmine", "cat"), gives("fassocmine", "owl"), Draft.release("fassocmine", type)), List.of(Draft.release("fassocother", type)), List.of(Draft.eradicate("fassocother"), gives("fassocmine", "cat")))){
        assertEquals(Optional.empty(), applied(model, calls.getFirst()));
        assertNotEquals(before, now());
        calls.stream().skip(1).forEach(d -> assertEquals(Optional.empty(), applied(model, d)));
        assertTrue(Desk.here.isKept());
        Desk.here.undo();
        assertEquals(before, now());
        assertFalse(Desk.here.isKept());
      }
    }
    finally{
      library.eradicateAll(other);
      library.eradicateAll(FileAssociations.familyId("fassocmine"));
    }
  }
  private static void undoing(java.util.function.Consumer<Model> actions, Runnable after){
    assertFalse(Desk.here.isKept());
    var other= FileAssociations.familyId("fassocother");
    var library= Library.asking(_ -> true);
    try{
      library.setExtensions(other, List.of(new Objective(FileAssociations.extension(type), FileAssociations.path(runtime), FileAssociations.path(Picture.named("animal/dog").file()))), List.of());
      var before= now();
      actions.accept(new Model());
      Desk.here.undo();
      assertEquals(before, now());
      assertFalse(Desk.here.isKept());
      after.run();
    }
    finally{
      library.eradicateAll(other);
      library.eradicateAll(FileAssociations.familyId("fassocmine"));
    }
  }
  private static final String classes= Windows.user+"Software\\Classes\\";
  private static final String fileExts= Windows.user+"Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\";
  @EnabledOnOs(OS.WINDOWS) @Test void undoKnowsAnExtensionInCapitalLetters(){
    undoing(model -> {
      assertEquals(Optional.empty(), applied(model, gives("fassocmine", "cat")));
      Windows.removeTree(fileExts+"."+type);
      Windows.write(fileExts+"."+type.toUpperCase(java.util.Locale.ROOT)+"\\OpenWithProgids", "fassocmine."+type, "");
      assertEquals(Optional.empty(), applied(model, gives("fassocmine", "owl")));
    }, () -> assertFalse(Windows.has(fileExts+"."+type)));
  }
  @EnabledOnOs(OS.WINDOWS) @Test void anIncompleteUndoLosesNothing(){
    var home= Windows.user+"Software\\FileAssociationManager\\";
    undoing(model -> {
      assertEquals(Optional.empty(), applied(model, gives("fassocmine", "cat")));
      var all= Windows.keys(home).stream().sorted().toList();
      Desk.here.back(all.subList(0, all.size()/2));
      var places= all.subList(all.size()/2, all.size()).stream().collect(Collectors.toMap(e -> e, e -> Windows.text(home+e, "place")));
      assertEquals(Optional.empty(), applied(model, gives("fassocmine", "owl")));
      places.forEach((e, p) -> assertEquals(p, Windows.text(home+e, "place")));
    }, () -> {});
  }
  @EnabledOnOs(OS.WINDOWS) @Test void undoLeavesTheEntriesOfOtherProgramsAlone(){
    var other= classes+"fassocother."+type;
    undoing(model -> {
      assertEquals(Optional.empty(), applied(model, gives("fassocmine", "cat")));
      Windows.write(other+"\\Update", "", "new");
    }, () -> assertEquals(Optional.of("new"), Windows.text(other+"\\Update", "")));
  }
  @EnabledOnOs(OS.WINDOWS) @Test void undoBringsBackTheChoiceForASibling(){
    var sibling= fileExts+".fassocsibling";
    try{
      for (var d : List.of(Draft.release("fassocother", type), gives("fassocother", "cat"))){
        undoing(model -> {
          Windows.write(sibling+"\\UserChoice", "ProgId", "fassocother."+type);
          assertEquals(Optional.empty(), applied(model, d));
          assertEquals(Optional.empty(), Windows.text(sibling+"\\UserChoice", "ProgId"));
        }, () -> assertEquals(Optional.of("fassocother."+type), Windows.text(sibling+"\\UserChoice", "ProgId")));
      }
    }
    finally{ Windows.removeTree(sibling); }
  }
  private static java.util.Map<Path,String> filesOfTheDesk(){
    var lists= Stream.of(LinuxDesk.config.toFile().listFiles()).map(java.io.File::toPath).filter(p -> p.toString().endsWith("mimeapps.list"));
    var folders= Stream.of("applications", "mime/packages", "icons").map(LinuxDesk.data::resolve);
    return Stream.concat(lists, folders).filter(Files::exists).flatMap(ManagerTest::tree).collect(Collectors.toMap(p -> p, ManagerTest::shown));
  }
  private static Stream<Path> tree(Path top){
    try (var all= Files.walk(top)){ return all.toList().stream(); }
    catch (IOException e){ throw new java.io.UncheckedIOException(e); }
  }
  private static String shown(Path p){
    try{ return Files.isSymbolicLink(p) ? ""+Files.readSymbolicLink(p) : Files.isDirectory(p) ? "folder" : java.util.Arrays.toString(Files.readAllBytes(p)); }
    catch (IOException e){ throw new java.io.UncheckedIOException(e); }
  }
  @EnabledOnOs(OS.LINUX) @Test void undoBringsBackEveryFile(){
    var before= new java.util.HashMap<Path,String>();
    undoing(model -> {
      before.putAll(filesOfTheDesk());
      for (var d : List.of(gives("fassocmine", "cat"), gives("fassocmine", "owl"), Draft.eradicate("fassocother"), Draft.release("fassocmine", type))){ assertEquals(Optional.empty(), applied(model, d)); }
      assertNotEquals(before, filesOfTheDesk());
    }, () -> assertEquals(before, filesOfTheDesk()));
  }
  @EnabledOnOs(OS.LINUX) @Test void undoKeepsWhatTheOtherProgramsWrote() throws IOException{
    var list= LinuxDesk.config.resolve("mimeapps.list");
    var other= LinuxDesk.data.resolve("applications").resolve("fassocnew.desktop");
    var line= "x-scheme-handler/fassocnew=fassocnew.desktop";
    var before= Demo.read(list);
    try{
      undoing(model -> {
        assertEquals(Optional.empty(), applied(model, gives("fassocmine", "cat")));
        Demo.write(list, Demo.read(list).stream().flatMap(l -> l.equals("[Default Applications]") ? Stream.of(l, line) : Stream.of(l)).toList());
        Demo.write(other, List.of("[Desktop Entry]"));
        assertEquals(Optional.empty(), applied(model, gives("fassocmine", "owl")));
      }, () -> {
        assertTrue(Demo.read(list).contains(line));
        assertFalse(text(list).contains("fassocmine"));
        assertEquals(List.of("[Desktop Entry]"), Demo.read(other));
      });
    }
    finally{
      Files.deleteIfExists(other);
      if (before.isEmpty()){ Files.deleteIfExists(list); }
      else{ Demo.write(list, before); }
    }
  }
  private static final String choices= "com.apple.LaunchServices/com.apple.launchservices.secure";
  private static String chosen(){ return MacDesk.answer("/usr/bin/defaults", "export", choices, "-").replaceFirst("(?s)^.*<key>LSHandlers</key>\\s*(?=<array)", "").replaceFirst("(?s)</dict>\\s*</plist>\\s*$", ""); }
  private static java.util.Map<Path,String> files(Path top){ return tree(top).collect(Collectors.toMap(p -> p, ManagerTest::shown)); }
  @EnabledOnOs(OS.MAC) @Test void undoBringsBackTheProgramOfAnotherFamily() throws IOException{
    var lsregister= "/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister";
    var app= dir.toRealPath().resolve("Fassoc.app");
    var program= Files.createDirectories(app.resolve("Contents").resolve("MacOS")).resolve("fassoc");
    Files.copy(Path.of("/usr/bin/true"), program);
    var siblings= "<array><string>"+type+"</string><string>fassocsibling</string></array>";
    Files.writeString(app.resolve("Contents").resolve("Info.plist"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?><plist version=\"1.0\"><dict><key>CFBundleIdentifier</key><string>fassocapp</string><key>CFBundleExecutable</key><string>fassoc</string><key>CFBundlePackageType</key><string>APPL</string><key>CFBundleDocumentTypes</key><array><dict><key>CFBundleTypeRole</key><string>Viewer</string><key>LSItemContentTypes</key><array><string>fassocapp.type</string></array></dict></array><key>UTExportedTypeDeclarations</key><array><dict><key>UTTypeIdentifier</key><string>fassocapp.type</string><key>UTTypeConformsTo</key><string>public.data</string><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key>"+siblings+"</dict></dict></array></dict></plist>");
    MacDesk.answer("/usr/bin/codesign", "-f", "-s", "-", app.toString());
    try{
      MacDesk.answer(lsregister, "-f", app.toString());
      var before= files(app);
      var held= now();
      assertTrue(held.contains("fassocapp"));
      for (var d : List.of(gives("fassocmine", "cat"), Draft.release("fassocapp", type), Draft.eradicate("fassocapp"))){
        var model= new Model();
        model.all = Library.asking(_ -> true).associations();
        assertEquals(Optional.empty(), applied(model, d));
        assertNotEquals(before, files(app));
        Desk.here.undo();
        assertEquals(before, files(app));
        assertEquals(held, now());
        assertFalse(Desk.here.isKept());
      }
    }
    finally{ MacDesk.answer(lsregister, "-u", app.toString()); }
  }
  @EnabledOnOs(OS.MAC) @Test void undoKeepsTheChoicesForOtherExtensions(){
    var before= chosen();
    java.util.function.Consumer<String> choose= what -> MacDesk.answer("/usr/bin/defaults", "write", choices, "LSHandlers", "-array-add", "<dict>"+what+"<key>LSHandlerRoleAll</key><string>com.apple.textedit</string></dict>");
    try{
      undoing(model -> {
        assertEquals(Optional.empty(), applied(model, gives("fassocmine", "cat")));
        choose.accept("<key>LSHandlerURLScheme</key><string>fassocnew</string>");
        choose.accept("<key>LSHandlerContentTag</key><string>"+type+"</string><key>LSHandlerContentTagClass</key><string>public.filename-extension</string>");
        choose.accept("<key>LSHandlerContentType</key><string>bundlesfor.666173736f636d696e65.666173736f636261636b</string>");
        assertEquals(Optional.empty(), applied(model, gives("fassocmine", "owl")));
      }, () -> {
        assertTrue(chosen().contains("fassocnew"));
        assertFalse(chosen().contains("<string>"+type+"</string>"));
        assertFalse(chosen().contains("bundlesfor.666173736f636d696e65"));
      });
    }
    finally{
      if (before.startsWith("<array")){ MacDesk.answer("/usr/bin/defaults", "write", choices, "LSHandlers", before); }
      else{ MacDesk.answer("/usr/bin/defaults", "delete", choices, "LSHandlers"); }
    }
    assertEquals(before, chosen());
  }
  @EnabledOnOs({OS.LINUX, OS.MAC}) @Test void aCallThatStoppedHalfwayIsUndone(){
    var d= gives("fassocmine", "cat");
    undoing(_ -> {
      Desk.here.keep(d, List.of());
      var o= new Objective(FileAssociations.extension(type), FileAssociations.path(runtime), FileAssociations.path(d.items().getFirst().picture().orElseThrow()));
      Library.asking(_ -> true).setExtensions(FileAssociations.familyId("fassocmine"), List.of(o), List.of());
    }, () -> assertFalse(now().contains("fassocmine")));
  }
  @Test void theCodeNamesTheProgramsThatAreNotValidUnicode(){
    var programs= java.util.Map.of("half_\uD83D_viewer_v3", "programs.resolve(\n        \"half_\\uD83D_viewer_v3.exe\")", "%FF%FE_viewer_v3", "+\"%FF%FE_viewer_v3\"");
    programs.forEach((name, code) -> assertTrue(Code.program(Draft.set("mytools", Draft.item("mylist", name, "animal/cat")), name.startsWith("%") ? Os.linux : Os.windows, true).replaceAll("\n +", "\n        ").contains(code), code));
  }
  @Test void aFolderLeavesWithTheNamesThatAreNotValidUnicode() throws IOException{
    var folder= Files.createDirectories(dir.resolve("gone").resolve("inside"));
    Files.createFile(folder.resolve(Demo.program(Os.here == Os.linux ? "%FF%FE_viewer_v3" : "half_\uD83D_viewer_v3").getFileName()));
    Demo.gone(folder.getParent());
    assertFalse(Files.exists(folder.getParent()));
  }
  @Test void aFailedCallKeepsNothing(){
    var wrong= Draft.set("fassocmine", new Draft.Item("pdf", Optional.of(new Opening(runtime, Optional.empty())), Optional.of(Picture.named("animal/cat").file()), false));
    assertEquals("ReservedExtension", ((Failed)applied(new Model(), wrong).orElseThrow()).error);
    assertFalse(Desk.here.isKept());
  }
}

package fileassociationmanager;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.swing.JPanel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.IconAssociation;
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
  @Test void everyDressDrawsEverySize(){
    for (var d : Dress.values()){ for (int s : new int[]{16, 20, 27, 28, 32, 48, 256}){ assertTrue(painted(Pic.dressed(Picture.named("animal/cat").file(), d, "fassoclongname").buffered(s)) > s*s/8, d+" "+s); } }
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
      assertTrue(all.size() > 80);
      all.forEach(n -> assertNotNull(Picture.named(n), n));
    }
  }
  private static String text(Path file){
    try{ return Files.readString(file); }
    catch (IOException e){ throw new java.io.UncheckedIOException(e); }
  }
  @Test void aDressIsDrawnAgainForEachSize(){
    var change= new Change("csv", Optional.empty(), Optional.of(Picture.named("animal/cat").file()), Dress.label);
    var file= change.opened(new Opening(Path.of("program").toAbsolutePath(), Optional.empty())).objective(fileassociations.FileAssociations.extension("csv")).picture().javaPath();
    assertEquals(Optional.of(change), Change.read(file));
    for (int s : new int[]{16, 32, 256}){ assertArrayEquals(Picture.png(change.pic().buffered(s)), Picture.svg(file).orElseThrow().png().apply(s)); }
  }
  @Test void aCorruptedFileCountsAsMissing() throws IOException{
    for (var content : List.of("", "\0\0\0", "csv", "csv\nwrong", "csv\nplain\n\0")){ assertEquals(Optional.empty(), Change.read(Files.writeString(dir.resolve("a.dress"), content)), content); }
    assertEquals(Optional.empty(), Opening.of(List.of("\0\0\0")));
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
    var program= Path.of(ProcessHandle.current().info().command().orElseThrow());
    var objective= Library.objective(FileAssociations.extension("fassoctest"), program, picture);
    return assertThrows(Failed.class, () -> Library.asking(_ -> true).setExtensions(Library.mine, List.of(objective), List.of())).getMessage();
  }
  @Test void wrongPicturesAreExplained() throws IOException{
    assertEquals("This picture is not square. Nothing changed.", refused(image("wide.png", 40, 30)));
    assertEquals("This picture is damaged. Nothing changed.", refused(Files.write(dir.resolve("broken.png"), java.util.Arrays.copyOf(Files.readAllBytes(image("good.png", 40, 40)), 50))));
    assertEquals("This file is not a picture in the format SVG or PNG. Nothing changed.", refused(Files.writeString(dir.resolve("a.gif"), "GIF89a")));
    assertEquals("There is no picture at this place. Nothing changed.", refused(dir.resolve("nothing.png")));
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
  @Test void everyPictureOfThePersonBecomesSquare() throws IOException{
    var good= image("good.png", 40, 40);
    assertNotEquals(good, Library.squared(good));
    for (var p : List.of(photo(1), image("wide.png", 90, 30), Files.copy(photo(6), dir.resolve("named.png")), Files.writeString(dir.resolve("wide.svg"), "<svg xmlns='http://www.w3.org/2000/svg' width='90' height='30'><rect width='90' height='30'/></svg>"))){
      var made= ImageIO.read(Library.squared(p).toFile());
      assertEquals(made.getWidth(), made.getHeight(), p.toString());
    }
    assertThrows(Failed.class, () -> Library.squared(Files.writeString(dir.resolve("broken.jpg"), "broken")));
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
        assertTrue((shown.getRGB(10, 10) & 0xFF) > 240 && (shown.getRGB(50, 50) & 0xFF) < 16 && shown.getRGB(50, 50) >>> 24 == 255, isPng+" "+i.getType());
      }
    }
  }
  @Test void memoryOfHowItWas(){
    var name= "fassoc \u00e9 + 'x'";
    Before.forget(name);
    assertFalse(Before.isKnown(name));
    var opening= new Opening(runtime, Optional.of("fassocother"));
    Before.remember(name, List.of(opening));
    assertTrue(Before.isKnown(name));
    assertTrue(Before.of(name).containsAll(Desk.here.lists(name)));
    assertEquals(List.of(opening), Before.openings(name));
    assertTrue(Before.extensions().contains(name));
    Before.forget(name);
    assertFalse(Before.isKnown(name));
  }
  private static Optional<RuntimeException> ended(Consumer<Consumer<Optional<RuntimeException>>> change){
    var end= new CompletableFuture<Optional<RuntimeException>>();
    EventQueue.invokeLater(() -> change.accept(end::complete));
    return end.orTimeout(1, TimeUnit.MINUTES).join();
  }
  private static final String type= "fassocback";
  private static final FamilyId other= FileAssociations.familyId("fassocother");
  private static final Path runtime= Path.of(ProcessHandle.current().info().command().orElseThrow());
  private static List<IconAssociation> now(){ return Library.asking(_ -> true).associations().stream().filter(a -> a.extension().name().equals(type)).toList(); }
  private static Model read(){
    var model= new Model();
    assertEquals(Optional.empty(), ended(after -> model.run("associations()", _ -> {}, after)));
    return model;
  }
  private static void dressed(Model model, String animal){
    var change= new Change(type, Optional.of(new Opening(runtime, Optional.empty())), Optional.of(Picture.named("animal/"+animal).file()), Dress.plain);
    assertEquals(Optional.empty(), ended(after -> model.set("", Library.mine, List.of(change), List.of(), after)));
    assertEquals(Library.mine, now().getFirst().familyId());
  }
  private static void isPutBack(Consumer<Model> middle, BiConsumer<Model,BiConsumer<Optional<RuntimeException>,List<IconAssociation>>> back){
    var library= Library.asking(_ -> true);
    try{
      library.setExtensions(other, List.of(new Objective(FileAssociations.extension(type), FileAssociations.path(runtime), FileAssociations.path(Picture.named("animal/dog").file()))), List.of());
      var before= now();
      var lists= Desk.here.lists(type);
      var model= read();
      dressed(model, "cat");
      assertTrue(model.changes().contains(type));
      middle.accept(model);
      assertEquals(Optional.empty(), ended(after -> back.accept(model, (failure, asking) -> {
        assertEquals(List.of(), asking);
        after.accept(failure);
      })));
      assertEquals(before.toString(), now().toString());
      assertEquals(lists, Desk.here.lists(type));
      assertFalse(Before.isKnown(type));
    }
    finally{
      library.eradicateAll(other);
      library.releaseExtensions(Library.mine, List.of(FileAssociations.extension(type)));
      Before.forget(type);
    }
  }
  @Test void aTypePutBackIsAsBefore(){ isPutBack(_ -> {}, (m, after) -> m.putBack(List.of(type), after)); }
  @Test void aTypeChangedTwiceIsPutBackAsBeforeTheFirstChange(){ isPutBack(m -> dressed(m, "owl"), (m, after) -> m.putBack(List.of(type), after)); }
  @Test void anInterruptedPutBackEndsAtTheNextStart(){
    isPutBack(m -> {
      var broken= ended(after -> m.restoring("", l -> {
        l.releaseExtensions(Library.mine, List.of(FileAssociations.extension(type)));
        throw new IllegalStateException();
      }, (failure, _) -> after.accept(failure)));
      assertTrue(broken.isPresent() && Before.isReturning());
    }, (_, after) -> {
      var next= new Model();
      next.resumed = asking -> after.accept(Optional.empty(), asking);
      next.refresh();
    });
    assertFalse(Before.isReturning());
  }
  @Test void aTypeReleasedByACallIsPutBackToo(){ isPutBack(_ -> {}, (m, after) -> m.restoring("", l -> l.releaseExtensions(Library.mine, List.of(FileAssociations.extension(type))), after)); }
}

package fileassociationmanager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.swing.JPanel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
      Library.checked(p.file());
    });
  }
  @Test void searchFindsTheNamedPictureFirst(){
    assertEquals("animal/cat", Picture.searched(" Cat ").getFirst().name());
    assertEquals("vehicle/rocket", Picture.searched("rocket").getFirst().name());
    assertEquals(Picture.all, Picture.searched("  "));
    assertEquals(List.of(), Picture.searched("cat zzzz"));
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
    assertEquals(List.of(viewer, known, similar), Ranking.best(all, "png"));
    assertEquals(List.of(other), Ranking.others(all, "png"));
    assertEquals("Says that it opens .png", Ranking.reason(viewer, "png"));
    assertEquals("Good with pictures", Ranking.reason(similar, "png"));
    assertEquals("You use it often", Ranking.reason(other, "png"));
  }
  private Path image(String name, int w, int h) throws IOException{
    var res= dir.resolve(name);
    ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB), "png", res.toFile());
    return res;
  }
  @Test void wrongPicturesAreExplained() throws IOException{
    Library.checked(image("good.png", 40, 40));
    var wide= image("wide.png", 40, 30);
    assertEquals("This picture is not square.", assertThrows(Failed.class, () -> Library.checked(wide)).getMessage());
    var broken= Files.writeString(dir.resolve("broken.png"), "broken");
    assertEquals("This picture is damaged.", assertThrows(Failed.class, () -> Library.checked(broken)).getMessage());
    assertEquals("This file is not a picture in the format SVG or PNG.", assertThrows(Failed.class, () -> Library.checked(dir.resolve("a.gif"))).getMessage());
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
  @Test void memoryOfHowItWas(){
    var name= "fassoc \u00e9 + 'x'";
    var through= new Opening(Path.of("folder", "store.exe").toAbsolutePath(), Optional.of("appx"));
    Before.forget(name);
    assertEquals(Optional.empty(), Before.of(name));
    Before.remember(name, Optional.of(through));
    Before.remember(name, Optional.empty());
    assertEquals(Optional.of(through), Before.of(name).orElseThrow().opening());
    assertTrue(Before.extensions().contains(name));
    Before.forget(name);
    assertEquals(Optional.empty(), Before.of(name));
  }
}

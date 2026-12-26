package fileassociationmanager;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.swing.JFrame;

import fileassociations.FamilyId;
import fileassociations.IconAssociation;

interface Desk{
  Desk here= System.getProperty("os.name").startsWith("Windows") ? new WindowsDesk() : System.getProperty("os.name").startsWith("Mac") ? new MacDesk() : new LinuxDesk();
  Image typeIcon(String extension, int size);
  String typeName(String extension);
  Image programIcon(Path program, int size);
  String programName(Path program);
  Optional<String> openerName(String through);
  Path present(Path program, String through);
  List<Program> programs(List<IconAssociation> associations);
  Path pickable(Path program);
  Optional<String> trouble(Path program);
  boolean isProgram(Path file);
  Optional<Path> chosenProgram();
  Optional<Path> chosenPicture();
  void open(Path file);
  void shown(Path file);
  void openSettings(String extension);
  default String previews(){ return "Photos and videos show your picture only in lists."; }
  default String settings(){ return "in the settings of your computer"; }
  void openThrough(Path file, String through);
  default Path example(String extension){
    var image= new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
    var g= image.createGraphics();
    g.setPaint(new GradientPaint(0, 0, new Color(0x3B82F6), 640, 480, new Color(0x9333EA)));
    g.fillRect(0, 0, 640, 480);
    g.drawImage(Pic.of("animal/cat").at(320), 160, 80, null);
    g.dispose();
    try{
      var folder= Files.createDirectories(ownFolder().resolve("example"));
      Stream.of(folder.toFile().listFiles()).forEach(File::delete);
      var res= folder.resolve("example."+extension);
      var isDrawn= ImageIO.write(image, extension, res.toFile()) || Types.kind(extension).name().equals("Pictures") && ImageIO.write(image, "png", res.toFile());
      return isDrawn ? res : Files.write(folder.resolve("empty."+extension), new byte[0]);
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  default Optional<Path> sample(String extension){
    try{
      var res= Files.createDirectories(ownFolder().resolve("samples")).resolve("sample."+extension);
      if (!Files.exists(res)){ Files.write(res, new byte[0]); }
      return Optional.of(res);
    }
    catch (InvalidPathException | IOException _){ return Optional.empty(); }
  }
  Image iconOf(IconAssociation a, int size);
  boolean isSettled(String extension, FamilyId f);
  Path opened(String[] args);
  Optional<String> through(IconAssociation a);
  default Optional<String> through(Path program){ return Optional.empty(); }
  void openAsked(Path file);
  Optional<String> ownQuestion();
  List<String> lists(String extension);
  Optional<String> relist(String extension, List<String> lists);
  Set<Path> personalFolders();
  Path ownFolder();
  boolean prefersDark();
  boolean prefersStill();
  void dressed(JFrame frame);
}

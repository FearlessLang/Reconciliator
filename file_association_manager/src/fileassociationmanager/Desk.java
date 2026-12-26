package fileassociationmanager;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Image;
import java.awt.Rectangle;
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
  void openThrough(Path file, String through);
  default Optional<Path> sample(String extension){
    try{
      var res= Files.createDirectories(ownFolder().resolve("samples")).resolve("sample."+extension);
      if (!Files.exists(res)){ Files.write(res, new byte[0]); }
      return Optional.of(res);
    }
    catch (InvalidPathException | IOException _){ return Optional.empty(); }
  }
  Image iconOf(IconAssociation a, int size);
  Path opened(String[] args);
  Optional<String> through(IconAssociation a);
  default Optional<String> through(Path program){ return Optional.empty(); }
  void openAsked(Path file);
  Path ownFolder();
  void examples() throws IOException;
  default boolean isPlacing(){ return true; }
  void folders(Rectangle where);
  void foldersClosed();
  boolean asksToo(String extension);
  List<String> keep(Draft d, List<IconAssociation> all);
  default void settled(List<String> kept){}
  void back(List<String> kept);
  boolean isKept();
  void undo();
  boolean prefersDark();
  boolean prefersStill();
  void dressed(JFrame frame);
}

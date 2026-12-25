package fileassociationmanager;

import java.awt.Color;
import java.awt.Image;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.swing.JFrame;

import fileassociations.FamilyId;
import fileassociations.IconAssociation;

interface Desk{
  Desk here= System.getProperty("os.name").startsWith("Windows") ? new WindowsDesk() : new OtherDesk();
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
  void openSettings();
  void openThrough(Path file, String through);
  Path example(String extension);
  Image iconOf(IconAssociation a, int size);
  boolean isSettled(String extension, FamilyId f);
  Path opened(String[] args);
  Optional<String> through(IconAssociation a);
  void openAsked(Path file);
  List<String> lists(String extension);
  Optional<String> relist(String extension, List<String> lists);
  Set<Path> personalFolders();
  Path ownFolder();
  boolean prefersDark();
  boolean prefersStill();
  void dressed(JFrame frame, boolean dark, Color back, Color ink);
}

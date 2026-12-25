package fileassociationmanager;

import java.awt.Image;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.swing.JFrame;

import fileassociations.FamilyId;
import fileassociations.IconAssociation;

final class OtherDesk implements Desk{
  private static TODO hole(){ return new TODO("linux or mac has to write this"); }
  @Override public Image typeIcon(String extension, int size){ throw hole(); }
  @Override public String typeName(String extension){ throw hole(); }
  @Override public Image programIcon(Path program, int size){ throw hole(); }
  @Override public Optional<String> openerName(String through){ throw hole(); }
  @Override public Path present(Path program, String through){ throw hole(); }
  @Override public String programName(Path program){ throw hole(); }
  @Override public List<Program> programs(List<IconAssociation> associations){ throw hole(); }
  @Override public Path pickable(Path program){ throw hole(); }
  @Override public Optional<String> trouble(Path program){ throw hole(); }
  @Override public Optional<Path> chosenProgram(){ throw hole(); }
  @Override public Optional<Path> chosenPicture(){ throw hole(); }
  @Override public boolean isProgram(Path file){ throw hole(); }
  @Override public void open(Path file){ throw hole(); }
  @Override public void shown(Path file){ throw hole(); }
  @Override public void openSettings(){ throw hole(); }
  @Override public void openThrough(Path file, String through){ throw hole(); }
  @Override public Path example(String extension){ throw hole(); }
  @Override public Image iconOf(IconAssociation a, int size){ throw hole(); }
  @Override public boolean isSettled(String extension, FamilyId f){ throw hole(); }
  @Override public Path opened(String[] args){ throw hole(); }
  @Override public Optional<String> through(IconAssociation a){ throw hole(); }
  @Override public void openAsked(Path file){ throw hole(); }
  @Override public Optional<String> ownQuestion(List<String> extensions){ throw hole(); }
  @Override public List<String> lists(String extension){ throw hole(); }
  @Override public Optional<String> relist(String extension, List<String> lists){ throw hole(); }
  @Override public Set<Path> personalFolders(){ throw hole(); }
  @Override public Path ownFolder(){ throw hole(); }
  @Override public boolean prefersDark(){ throw hole(); }
  @Override public boolean prefersStill(){ throw hole(); }
  @Override public void dressed(JFrame frame){ throw hole(); }
}

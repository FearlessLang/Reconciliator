package csvexample;

import java.awt.Desktop;
import java.awt.EventQueue;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.JOptionPane;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.Objective;

public final class Main{
  static final FamilyId familyId= FileAssociations.familyId("csvexample");
  @SuppressWarnings("serial") static final class CanNotOpen extends RuntimeException{ CanNotOpen(Record error){ super(error.toString()); } }
  record Refused(String familyId, List<Objective> objectives){}
  record NotAble(String familyId, List<Path> notWritable, List<String> blocked){}
  record ReservedExtension(String familyId, Objective objective){}
  record NoPicture(String familyId, Objective objective, FileAssociations.Wrong wrong){}
  record NoScreen(){}
  record NoOpener(){}
  private static final Path fonts= Path.of(System.getProperty("user.home"), ".java", "fonts");
  private static final Path before= fonts.resolve("csv_example.before");
  static{
    try{
      if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("linux") && !Files.exists(before)){
        var lines= new ArrayList<String>();
        for (var f : tree(fonts)){ lines.add(Files.isDirectory(f) ? "D\t"+f : "F\t"+f+"\t"+Base64.getEncoder().encodeToString(Files.readAllBytes(f))); }
        Files.createDirectories(fonts);
        Files.write(before, lines);
      }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static List<Path> tree(Path dir) throws IOException{
    if (!Files.exists(dir)){ return List.of(); }
    try (var all= Files.walk(dir)){ return all.sorted(Comparator.reverseOrder()).toList(); }
  }
  public static void main(String[] args){
    if (System.getenv("SWAYSOCK") != null && System.getenv("_JAVA_AWT_WM_NONREPARENTING") == null){ System.exit(again(args)); }
    try{ register(); }
    catch (CanNotOpen e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
    if (args.length == 1 && args[0].equals(FileAssociations.openedByDesk)){
      var arrived= new CountDownLatch(1);
      Desktop.getDesktop().setOpenFileHandler(e -> opened(e.getFiles(), arrived));
      try{ arrived.await(10, TimeUnit.SECONDS); }
      catch (InterruptedException e){ throw new AssertionError(e); }
      return;
    }
    var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
    EventQueue.invokeLater(() -> new Editor(file));
  }
  private static int again(String[] args){
    var command= new ArrayList<>(List.of(System.getProperty("jpackage.app-path")));
    command.addAll(List.of(args));
    var started= new ProcessBuilder(command).inheritIO();
    started.environment().put("_JAVA_AWT_WM_NONREPARENTING", "1");
    started.environment().remove("_JPACKAGE_LAUNCHER");
    try{ return started.start().waitFor(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    catch (InterruptedException e){ throw new AssertionError(e); }
  }
  private static void opened(List<File> files, CountDownLatch arrived){
    files.forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath()))));
    arrived.countDown();
  }
  static FileAssociations fileAssociations(){
    return new FileAssociations(
      (f, objectives) -> new CanNotOpen(new Refused(f.name(), objectives)),
      (f, notWritable, blocked) -> new CanNotOpen(new NotAble(f.name(), notWritable, blocked)),
      (f, o) -> new CanNotOpen(new ReservedExtension(f.name(), o)),
      (f, o, wrong) -> new CanNotOpen(new NoPicture(f.name(), o, wrong)),
      () -> new CanNotOpen(new NoScreen()),
      () -> new CanNotOpen(new NoOpener()),
      Icons::svg, Main::allowed);
  }
  static boolean allowed(List<Objective> objectives){ return JOptionPane.showConfirmDialog(null, objectives.toArray(), "CSV Example", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION; }
  static void register(){
    var launcher= Path.of(System.getProperty("jpackage.app-path"));
    var picture= Path.of(System.getProperty("csvexample.pictures"), "database.svg");
    fileAssociations().setExtensions(familyId, List.of(), List.of(new Objective(new Extension("csv"), FileAssociations.path(launcher), FileAssociations.path(picture))));
  }
  static void unregister(){ fileAssociations().eradicateAll(familyId); }
  static void withoutFonts(){
    if (!Files.exists(before)){ return; }
    try{
      var kept= new HashMap<Path,String>();
      Files.readAllLines(before).forEach(l -> kept.put(Path.of(l.split("\t")[1]), l));
      Files.delete(before);
      for (var f : tree(fonts)){
        var was= kept.get(f);
        if (was == null){ Files.delete(f); continue; }
        if (was.startsWith("F")){ Files.write(f, Base64.getDecoder().decode(was.split("\t", -1)[2])); }
      }
      var java= fonts.getParent();
      if (Files.exists(java)){ try (var left= Files.list(java)){ if (left.findAny().isEmpty()){ Files.delete(java); } } }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}

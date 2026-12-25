package csvexample;

import java.awt.Dialog;
import java.awt.Image;
import java.awt.Window;
import java.awt.EventQueue;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.Objective;

public final class Main{
  static final FamilyId familyId= FileAssociations.familyId("csvexample");
  @SuppressWarnings("serial") static final class CanNotOpen extends RuntimeException{ CanNotOpen(Record error){ super(error.toString()); } }
  record NotAble(String familyId, List<Path> notWritable, List<String> blocked){}
  record ReservedExtension(String familyId, String extension){}
  record NoPicture(String familyId, String extension, Path picture, FileAssociations.Wrong wrong){}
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
    catch (CanNotOpen e){ answer(wrapped(e.getMessage()), JOptionPane.WARNING_MESSAGE, JOptionPane.DEFAULT_OPTION); }
    catch (CancellationException _){}
    var file= Optional.of(typed(args)).filter(a -> a.size() == 1).map(a -> Path.of(a.getFirst()).toAbsolutePath());
    EventQueue.invokeLater(() -> new Editor(file));
  }
  @SuppressWarnings("restricted")
  private static List<String> typed(String[] args){
    if (!System.getProperty("os.name").startsWith("Windows")){ return List.of(args); }
    try (var arena= Arena.ofConfined()){
      var line= Linker.nativeLinker().downcallHandle(SymbolLookup.libraryLookup("kernel32", arena).find("GetCommandLineW").orElseThrow(), FunctionDescriptor.of(ValueLayout.ADDRESS));
      var split= Linker.nativeLinker().downcallHandle(SymbolLookup.libraryLookup("shell32", arena).find("CommandLineToArgvW").orElseThrow(), FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
      var size= arena.allocate(ValueLayout.JAVA_INT);
      var words= ((MemorySegment)split.invokeExact((MemorySegment)line.invokeExact(), size)).reinterpret(Long.MAX_VALUE);
      return IntStream.range(1, size.get(ValueLayout.JAVA_INT, 0)).mapToObj(i -> words.getAtIndex(ValueLayout.ADDRESS, i).reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE)).toList();
    }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  static JScrollPane wrapped(String text){
    var res= new JTextArea(text, 8, 60);
    res.setLineWrap(true);
    res.setEditable(false);
    return new JScrollPane(res);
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
  static FileAssociations fileAssociations(){
    return new FileAssociations(
      (_, _) -> new CancellationException(),
      (f, notWritable, blocked) -> new CanNotOpen(new NotAble(f.name(), notWritable, blocked)),
      (f, o) -> new CanNotOpen(new ReservedExtension(f.name(), o.extension().name())),
      (f, o, wrong) -> new CanNotOpen(new NoPicture(f.name(), o.extension().name(), o.picture().javaPath(), wrong)),
      () -> new CanNotOpen(new NoScreen()),
      () -> new CanNotOpen(new NoOpener()),
      Icons::svg, Main::allowed);
  }
  static boolean allowed(List<Objective> objectives){
    var text= "Open these files with CSV Example, and show its icon for them?\n"+objectives.stream().map(o -> "."+o.extension().name()).collect(Collectors.joining("\n"));
    return Integer.valueOf(JOptionPane.YES_OPTION).equals(answer(text, JOptionPane.QUESTION_MESSAGE, JOptionPane.YES_NO_OPTION));
  }
  static Object answer(Object message, int type, int options){
    var pane= new JOptionPane(message, type, options);
    var dialog= new JDialog((Window)null, "CSV Example", Dialog.ModalityType.APPLICATION_MODAL);
    pane.addPropertyChangeListener(JOptionPane.VALUE_PROPERTY, _ -> dialog.dispose());
    dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
    dialog.setContentPane(pane);
    dialog.setIconImage(icon());
    dialog.pack();
    dialog.setLocationRelativeTo(null);
    dialog.setVisible(true);
    return pane.getValue();
  }
  static Image icon(){ return Icons.drawn(Icons.loaded(Main.class.getResource("spreadsheet.svg")).orElseThrow(), 64); }
  static void register(){
    var launcher= Path.of(System.getProperty("jpackage.app-path"));
    var picture= Path.of(System.getProperty("csvexample.pictures"), "database.svg");
    fileAssociations().setExtensions(familyId, List.of(), List.of(new Objective(FileAssociations.extension("csv"), FileAssociations.path(launcher), FileAssociations.path(picture))));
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

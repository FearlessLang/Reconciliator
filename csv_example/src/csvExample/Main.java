package csvExample;

import java.awt.Component;
import java.awt.Desktop;
import java.awt.EventQueue;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Comparator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import javax.swing.JOptionPane;

import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import reconciliator.Reconciliator;

public final class Main{
  static final String identity= "csv_example";
  @SuppressWarnings("serial") static final class Refused extends RuntimeException{ Refused(String text){ super(text); } }
  private static final Path fonts= Path.of(System.getProperty("user.home"), ".java", "fonts");
  private static final Map<Path,byte[]> fontsBefore= contents(fonts);
  private static Map<Path,byte[]> contents(Path dir){
    var res= new HashMap<Path,byte[]>();
    if (!Files.exists(dir)){ return res; }
    try (var all= Files.walk(dir)){ all.forEach(f -> res.put(f, Files.isRegularFile(f) ? read(f) : new byte[0])); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return res;
  }
  private static byte[] read(Path file){
    try{ return Files.readAllBytes(file); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  public static void main(String[] args){
    try{ register(); }
    catch (Refused e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
    if (args.length == 1 && args[0].equals(Reconciliator.openedByDesk)){
      Desktop.getDesktop().setOpenFileHandler(e -> e.getFiles().forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath())))));
      return;
    }
    var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
    EventQueue.invokeLater(() -> new Editor(file));
  }
  static void register(){
    var launcher= Path.of(System.getProperty("jpackage.app-path"));
    var icons= temporary();
    try{
      Reconciliator.reconcile(identity, "CSV Example", identity::equals, launcher, icons.resolve("spreadsheet.svg"),
        Map.of(".csv", icons.resolve("database.svg")), List.of(".csv"), Main::svg, _ -> {},
        found -> new Refused("More than one registration of CSV Example was found:\n"+found),
        held -> new Refused("Another program opens these files:\n"+held),
        locked -> new Refused("The desk does not let CSV Example open these files:\n"+locked),
        places -> new Refused("CSV Example can not write here:\n"+places),
        step -> new Refused("The registration of CSV Example stopped half way:\n"+step));
    }
    finally{ deleted(icons); }
  }
  static void unregister(){
    Reconciliator.eradicateAll(identity::equals,
      places -> new Refused("CSV Example can not write here:\n"+places),
      step -> new Refused("The removal of CSV Example stopped half way:\n"+step));
  }
  static void withoutFonts(){
    var now= contents(fonts).keySet().stream().sorted(Comparator.reverseOrder()).toList();
    try{
      for (var f : now){
        if (!fontsBefore.containsKey(f)){ Files.delete(f); continue; }
        if (Files.isRegularFile(f) && !Arrays.equals(fontsBefore.get(f), read(f))){ Files.write(f, fontsBefore.get(f)); }
      }
      if (fontsBefore.isEmpty() && Files.isDirectory(fonts.getParent()) && Files.list(fonts.getParent()).findAny().isEmpty()){ Files.delete(fonts.getParent()); }
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static BufferedImage svg(Path file, int size){
    try{ return rendered(file.toUri().toURL(), size); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static BufferedImage rendered(URL svg, int size){
    var document= new SVGLoader().load(svg);
    var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    document.render((Component)null, g, new ViewBox(0, 0, size, size));
    g.dispose();
    return image;
  }
  private static Path temporary(){
    try{
      var dir= Files.createTempDirectory("csv_example");
      for (var name : List.of("spreadsheet.svg", "database.svg")){
        try (var in= Main.class.getResourceAsStream(name)){ Files.copy(in, dir.resolve(name)); }
      }
      return dir;
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static void deleted(Path dir){
    try (var files= Files.list(dir)){ files.forEach(f -> f.toFile().delete()); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    dir.toFile().delete();
  }
}

package fileassociationmanager;

import java.awt.Component;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import fileassociations.FileAssociations;

record Picture(String name, List<String> own, Path file, List<String> words, Pic pic){
  static{ ImageIO.setUseCache(false); }
  static final Path folder= Path.of(System.getProperty("fileassociationmanager.pictures"));
  static final List<Picture> all= read();
  private static final Map<String,Picture> named= all.stream().collect(Collectors.toMap(Picture::name, p -> p));
  static Picture named(String name){ return named.get(name); }
  String group(){ return name.contains("/") ? name.substring(0, name.indexOf('/')) : "fearless"; }
  String title(){ return name.substring(name.indexOf('/') + 1).replace('_', ' '); }
  private static List<Picture> read(){
    var words= new HashMap<String,List<String>>();
    try (var files= Files.walk(folder, 2)){
      Files.readAllLines(folder.resolve("words.txt")).forEach(l -> words.put(l.substring(0, l.indexOf(' ')), List.of(l.substring(l.indexOf(' ') + 1).split(" "))));
      return files.filter(f -> f.toString().endsWith(".svg")).map(f -> of(f, words)).sorted(Comparator.comparing(Picture::name)).toList();
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static Picture of(Path file, Map<String,List<String>> words){
    var name= Stream.of(folder.relativize(file).toString().replaceFirst("[.]svg$", "").split("[/\\\\]")).collect(Collectors.joining("/"));
    return new Picture(name, List.of(name.split("[/_]")), file, words.getOrDefault(name, List.of()), new Pic(s -> document(file).map(d -> drawn(d, s)).orElseThrow()));
  }
  private record Found(Picture picture, int score){}
  private static final Map<String,List<Found>> found= new ConcurrentHashMap<>();
  private static List<Found> found(String word){
    var forms= Stream.of(word, word.replaceFirst("(?<=...)s$", ""), word.replaceFirst("(?<=..[hsx])es$", "")).distinct().toList();
    return all.stream().map(p -> new Found(p, forms.stream().mapToInt(p::exact).max().orElseThrow())).filter(f -> f.score() > 0).sorted(Comparator.comparingInt(f -> -f.score())).toList();
  }
  private int exact(String word){
    if (own.get(own.size() == 1 ? 0 : 1).equals(word)){ return own.size() == 2 ? 100 : 60; }
    if (own.contains(word)){ return 40; }
    if (own.stream().anyMatch(o -> o.startsWith(word))){ return 25; }
    if (words.contains(word)){ return 22 - Math.min(10, words.indexOf(word)); }
    return words.stream().anyMatch(w -> w.startsWith(word)) ? 5 : 0;
  }
  static List<Picture> searched(String text){
    var asked= Stream.of(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")).filter(w -> !w.isEmpty()).toList();
    if (asked.isEmpty()){ return all; }
    var scores= new HashMap<Picture,Integer>();
    asked.forEach(w -> found(w).forEach(f -> scores.merge(f.picture(), 1000 + f.score(), Integer::sum)));
    return all.stream().filter(scores::containsKey).sorted(Comparator.comparingInt(p -> -scores.get(p))).toList();
  }
  private static final Map<String,List<Picture>> suggestions= new ConcurrentHashMap<>();
  static List<Picture> suggested(String extension, int size){ return suggestions.computeIfAbsent(extension, Picture::suggested).stream().limit(size).toList(); }
  private static List<Picture> suggested(String extension){
    var res= new LinkedHashSet<Picture>();
    var words= Stream.concat(Types.types.containsKey(extension) ? Stream.empty() : Stream.of(extension), Types.words(extension).stream()).toList();
    res.add(named(Types.kind(extension).picture()));
    if (Types.kind(extension) != Types.other){
      added(res, words, 40, 8);
      added(res, words, 12, 8);
    }
    added(res, Types.other.words(), 40, 1);
    return res.stream().limit(60).toList();
  }
  private static void added(Set<Picture> res, List<String> words, int least, int rounds){
    var good= words.stream().map(w -> found.computeIfAbsent(w, Picture::found).stream().filter(f -> f.score() >= least).map(Found::picture).toList()).toList();
    for (int i= 0; i < rounds; i += 1){ good.forEach(l -> l.stream().filter(p -> !res.contains(p)).findFirst().ifPresent(res::add)); }
  }
  static Image shown(Path file, int size){
    return drawing(file).map(d -> d.apply(size)).or(() -> read(file).map(i -> scaled(i, size))).<Image>map(i -> i).orElseGet(() -> named("symbol/question").pic().at(size));
  }
  private static Optional<BufferedImage> read(Path file){
    try{ return Optional.ofNullable(ImageIO.read(file.toFile())); }
    catch (IOException _){ return Optional.empty(); }
  }
  private static Optional<IntFunction<BufferedImage>> drawing(Path file){
    if (Types.extension(file).equals("dress")){ return Change.read(file).map(c -> c.pic()::buffered); }
    return Types.extension(file).equals("svg") ? document(file).map(d -> s -> drawn(d, s)) : Optional.empty();
  }
  static BufferedImage scaled(Image image, int size){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.drawImage(new ImageIcon(image.getScaledInstance(size, size, Image.SCALE_AREA_AVERAGING)).getImage(), 0, 0, null);
    g.dispose();
    return res;
  }
  static Optional<SVGDocument> document(Path svg){
    try{ return Optional.ofNullable(new SVGLoader().load(svg.toUri().toURL())); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static BufferedImage drawn(SVGDocument document, int size){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    document.render((Component)null, g, new ViewBox(0, 0, size, size));
    g.dispose();
    return res;
  }
  static Optional<FileAssociations.Svg> svg(Path file){
    if (Types.extension(file).equals("svg")){ return document(file).map(d -> new FileAssociations.Svg(d.size().width, d.size().height, s -> png(drawn(d, s)))); }
    return drawing(file).map(d -> new FileAssociations.Svg(1, 1, s -> png(d.apply(s))));
  }
  static byte[] png(BufferedImage image){
    var out= new ByteArrayOutputStream();
    try{ ImageIO.write(image, "png", out); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return out.toByteArray();
  }
}

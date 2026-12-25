package fileassociationmanager;

import java.awt.AlphaComposite;
import java.awt.Component;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;

final class Pic{
  static final ExecutorService painters= Executors.newFixedThreadPool(4, r -> {
    var res= new Thread(r, "painter");
    res.setDaemon(true);
    return res;
  });
  private static final Map<String,Pic> types= new ConcurrentHashMap<>();
  private static final Map<Path,Pic> programs= new ConcurrentHashMap<>();
  private static final Map<Path,Pic> files= new ConcurrentHashMap<>();
  private static final Map<List<Object>,Pic> dressed= new ConcurrentHashMap<>();
  private static final Map<Pic,Pic> white= new ConcurrentHashMap<>();
  static Pic type(String extension){ return types.computeIfAbsent(extension, e -> new Pic(s -> Desk.here.typeIcon(e, s))); }
  static Pic program(Path program){ return programs.computeIfAbsent(program, p -> new Pic(s -> Desk.here.programIcon(p, s))); }
  static Pic file(Path picture){ return files.computeIfAbsent(picture, p -> new Pic(s -> Picture.shown(p, s))); }
  static Pic dressed(Path picture, Dress dress, String extension){ return dressed.computeIfAbsent(List.of(picture, dress, extension), _ -> new Pic(s -> dress.drawn(file(picture), extension, s))); }
  static Pic white(Pic pic){ return white.computeIfAbsent(pic, p -> new Pic(s -> whitened(p.buffered(s)))); }
  private static Image whitened(BufferedImage image){
    var g= image.createGraphics();
    g.setComposite(AlphaComposite.SrcIn);
    g.setColor(java.awt.Color.white);
    g.fillRect(0, 0, image.getWidth(), image.getHeight());
    g.dispose();
    return image;
  }
  static Pic of(String name){ return Picture.named(name).pic(); }
  static void typesChanged(){ types.values().forEach(Pic::forget); }
  private final IntFunction<? extends Image> at;
  private final Map<Integer,Image> drawn= new ConcurrentHashMap<>();
  private final Set<Integer> stale= ConcurrentHashMap.newKeySet();
  private final Map<Integer,Set<Component>> waiting= new ConcurrentHashMap<>();
  Pic(IntFunction<? extends Image> at){ this.at = at; }
  Image at(int size){
    if (stale.remove(size)){ drawn.put(size, at.apply(size)); }
    return drawn.computeIfAbsent(size, at::apply);
  }
  void forget(){ stale.addAll(drawn.keySet()); }
  private void ask(int size, Component where){
    var first= !waiting.containsKey(size);
    waiting.computeIfAbsent(size, _ -> ConcurrentHashMap.newKeySet()).add(where);
    if (first){ painters.execute(() -> ready(size)); }
  }
  private void ready(int size){
    at(size);
    EventQueue.invokeLater(() -> waiting.remove(size).forEach(Component::repaint));
  }
  void paint(Graphics2D g, Component where, double x, double y, double size){ paint(g, where, x, y, size, 1f); }
  void paint(Graphics2D g, Component where, double x, double y, double size, float alpha){
    var zoom= g.getTransform().getScaleX();
    var pixels= (int)Math.round(size*zoom);
    var image= drawn.get(pixels);
    if (image == null || stale.contains(pixels)){ ask(pixels, where); }
    if (image == null){
      image = drawn.entrySet().stream().min(Comparator.comparingInt(e -> Math.abs(e.getKey() - pixels))).map(Map.Entry::getValue).orElse(null);
      if (image == null){ return; }
    }
    var h= (Graphics2D)g.create();
    h.setComposite(AlphaComposite.SrcOver.derive(alpha));
    h.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    var place= g.getTransform();
    var left= Math.round(place.getTranslateX() + x*zoom);
    var top= Math.round(place.getTranslateY() + y*zoom);
    h.setTransform(AffineTransform.getTranslateInstance(left, top));
    h.drawImage(image, 0, 0, pixels, pixels, null);
    h.dispose();
  }
  BufferedImage buffered(int size){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.drawImage(at(size), 0, 0, size, size, null);
    g.dispose();
    return res;
  }
}

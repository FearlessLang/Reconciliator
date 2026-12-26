package fileassociationmanager;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.swing.JComponent;
import javax.swing.JPanel;

import fileassociationmanager.Held.Shown;
import fileassociationmanager.Held.State;

final class Diagram{
  private static final List<Color> colours= List.of(new Color(0xE0761B), new Color(0x1F9D61), new Color(0x9A4FE0), new Color(0xD43F72), new Color(0x0E9AA7), new Color(0xA8861A), new Color(0x6B7A99));
  static Color colour(int item){ return item < 0 ? Look.t.idle() : colours.get(item%colours.size()); }
  static Color colour(String key){ return key.startsWith("item") ? colour(Integer.parseInt(key.substring(4))) : Look.t.accent(); }
  private final Model model;
  private final Lit lit;
  private final Function<Shown,Optional<Runnable>> onCard;
  private final Function<Opening,Optional<Runnable>> onProgram;
  private final int width;
  Diagram(Model model, Lit lit, int width, Function<Shown,Optional<Runnable>> onCard, Function<Opening,Optional<Runnable>> onProgram){
    this.model = model;
    this.lit = lit;
    this.width = width;
    this.onCard = onCard;
    this.onProgram = onProgram;
  }
  static final class Lit{
    String key= "";
    private final List<Component> watchers= new ArrayList<>();
    void watch(Component c){ watchers.add(c); }
    void clear(){ watchers.clear(); }
    void at(String key){
      if (this.key.equals(key)){ return; }
      this.key = key;
      watchers.forEach(Component::repaint);
    }
    <C extends JComponent> C on(C c, String key){
      watch(c);
      c.addMouseListener(new MouseAdapter(){
        @Override public void mouseEntered(MouseEvent e){ at(key); }
        @Override public void mouseExited(MouseEvent e){ at(""); }
      });
      return c;
    }
  }
  JPanel box(Held.Box b, boolean main, JComponent name, JComponent... more){ return box(b, main, name, Optional.empty(), more); }
  JPanel box(Held.Box b, boolean main, JComponent name, Optional<String> wrong, JComponent... more){
    var count= b.more() + b.all().stream().filter(s -> s.state() != State.left && s.state() != State.absent).count();
    var head= Flex.row(8, Ui.label("family", 12, false, Look.t.faint()), Flex.grow(name), Ui.label(count == 0 ? "no extension" : count == 1 ? "1 extension" : count+" extensions", 12, false, Look.t.faint()));
    var body= Flex.col(12, head);
    wrong.ifPresent(w -> body.add(Ui.words(w, 13, Look.t.bad())));
    var groups= new ArrayList<>(b.all().stream().collect(Collectors.groupingBy(s -> s.held().opening(), LinkedHashMap::new, Collectors.toList())).entrySet());
    var across= Math.clamp(width/180, 1, 4);
    for (int i= 0; i < groups.size(); i += across){
      var row= Flex.row(12);
      for (int j= i; j < i + across; j += 1){ row.add(Flex.tall(Flex.sized(j < groups.size() ? group(groups.get(j).getKey(), groups.get(j).getValue()) : Flex.col(0), (width - 28 - 12*(across - 1))/across, height(groups, i, across)))); }
      body.add(row);
    }
    if (b.more() > 0){ body.add(Ui.label("and "+b.more()+" more", 12.5, false, Look.t.soft())); }
    for (var m : more){ body.add(m); }
    var res= Ui.painted((g, c) -> {
      Look.card(g, 2, 2, c.getWidth() - 4, c.getHeight() - 5, 14, Look.t.raised(), 2);
      if (main){ Look.outline(g, 2, 2, c.getWidth() - 4, c.getHeight() - 5, 14, Look.a(Look.t.accent(), lit.key.equals("family") ? 255 : 130), 2); }
    });
    res.add(body);
    return lit.on(Flex.padded(res, 12, 14, 16, 14), main ? "family" : "");
  }
  private static int height(List<? extends java.util.Map.Entry<?,List<Shown>>> groups, int from, int across){ return 46 + 62*groups.subList(from, Math.min(groups.size(), from + across)).stream().mapToInt(g -> g.getValue().size()).max().orElseThrow(); }
  private JPanel group(Optional<Opening> o, List<Shown> all){
    var cards= Flex.col(6);
    all.forEach(s -> cards.add(card(s)));
    var res= Ui.painted((g, c) -> arrows(g, cards, all));
    res.add(Flex.col(8, chip(o, all), Flex.padded(cards, 0, 28, 0, 0)));
    return res;
  }
  private void arrows(Graphics2D g, JPanel cards, List<Shown> all){
    for (int i= 0; i < cards.getComponentCount(); i += 1){
      var c= cards.getComponent(i);
      var y= cards.getY() + c.getY() + c.getHeight()/2.0;
      var s= all.get(i);
      var isOff= s.state() == State.left || s.state() == State.waits;
      g.setColor(isOff ? Look.a(Look.t.idle(), 110) : lit.key.equals(Code.key(s.item())) ? colour(s.item()) : Look.t.idle());
      g.setStroke(isOff || s.state() == State.planned ? new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{4, 3}, 0) : new BasicStroke(2));
      var arrow= new Path2D.Double();
      arrow.moveTo(16, cards.getY() - 8);
      arrow.lineTo(16, y - 6);
      arrow.quadTo(16, y, 22, y);
      g.draw(arrow);
      g.setStroke(new BasicStroke(2));
      g.draw(new Line2D.Double(23, y - 4, 28, y));
      g.draw(new Line2D.Double(23, y + 4, 28, y));
    }
  }
  private JComponent chip(Optional<Opening> o, List<Shown> all){
    var name= o.map(model::programName).orElse("no program");
    var isGone= all.stream().allMatch(s -> s.state() == State.left);
    var res= tapped(38, o.flatMap(onProgram), (g, c, hot) -> {
      Look.card(g, 0, 0, c.getWidth(), c.getHeight(), 10, Look.mix(Look.t.raised(), Look.t.accent(), hot ? 0.2 : 0.08), 0);
      o.ifPresent(p -> Pic.program(p.program()).paint(g, c, 6, 6, 26, isGone ? 0.4f : 1f));
      Look.middle(g, name, Look.font(13, true), isGone || o.isEmpty() ? Look.t.faint() : Look.t.ink(), o.isPresent() ? 38 : 12, 24, c.getWidth() - (o.isPresent() ? 44 : 18));
    });
    res.setToolTipText(o.map(p -> tip(""+p.program())).orElse(null));
    return res;
  }
  private interface Painter{ void paint(Graphics2D g, JComponent c, boolean hot); }
  private static JComponent tapped(int height, Optional<Runnable> action, Painter painter){ return action.<JComponent>map(a -> new Ui.Tap(10, height, painter::paint, a)).orElseGet(() -> Ui.painted(10, height, (g, c) -> painter.paint(g, c, false))); }
  static String tip(String text){ return "<html><body style='width: 260px'>"+text.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>")+"</body></html>"; }
  private String program(Held h){ return h.opening().map(model::programName).orElse("no program"); }
  private String told(Shown s){
    return switch(s.state()){
      case planned -> "after Apply";
      case opens -> "opens now";
      case yields -> "until Apply";
      case waits -> "waits behind";
      case leaving -> "will leave";
      case left -> "has left";
      case absent -> "not here";
    };
  }
  private String about(Shown s){
    var h= s.held();
    if (h.isForeign()){ return "."+h.extension()+" is registered under the family "+h.owner()+", but the family "+h.family()+" opens the files.\nThe system keeps two things apart: who tells the system what ."+h.extension()+" is, and who opens the files. The two families can be different.\nYou do not have to do anything special: a call of the library works for ."+h.extension()+" as for every other extension."; }
    return switch(s.state()){
      case planned -> s.rival().map(r -> "Now the family "+r.family()+" opens ."+h.extension()+" with "+program(r)+".\n").orElse("")+"This is the plan. Press Apply to make it real.";
      case opens -> "A double click on a file ."+h.extension()+" starts "+program(h)+".";
      case yields -> "This family opens ."+h.extension()+" now, with "+program(h)+". After Apply, another family opens ."+h.extension()+".";
      case waits -> "The family "+s.rival().orElseThrow().family()+" opens ."+h.extension()+" now. This family still has ."+h.extension()+", and gets it back when the other family leaves.";
      case leaving -> "Apply takes ."+h.extension()+" away from this family.";
      case left -> "This family had ."+h.extension()+" before your call.";
      case absent -> "This family does not have ."+h.extension()+", so nothing happens for ."+h.extension()+".";
    };
  }
  private JComponent card(Shown s){
    var h= s.held();
    var key= Code.key(s.item());
    var res= tapped(56, onCard.apply(s), (g, c, hot) -> paint(g, c, s, hot || !key.equals("item-1") && lit.key.equals(key)));
    res.getAccessibleContext().setAccessibleName("."+h.extension()+", "+told(s));
    res.setToolTipText(tip(about(s)));
    return lit.on(res, key);
  }
  private void paint(Graphics2D g, JComponent c, Shown s, boolean hot){
    var h= s.held();
    double w= c.getWidth();
    double t= c.getHeight();
    var isOff= s.state() == State.left || s.state() == State.absent;
    var edge= switch(s.state()){
      case planned, yields -> Look.t.accent();
      case leaving -> Look.t.bad();
      case left, absent, waits -> Look.t.idle();
      case opens -> Look.t.good();
    };
    var place= Look.round(1, 1, w - 2, t - 2, 10);
    g.setColor(isOff ? Look.a(Look.t.idle(), 14) : hot ? Look.mix(Look.t.card(), edge, 0.16) : Look.t.card());
    g.fill(place);
    if (h.isForeign()){ stripes(g, place, w, t); }
    if (s.item() >= 0){
      var clip= g.getClip();
      g.clip(place);
      g.setColor(isOff ? Look.a(colour(s.item()), 90) : colour(s.item()));
      g.fillRect(0, 0, 6, (int)t);
      g.setClip(clip);
    }
    g.setColor(Look.a(edge, hot ? 255 : 150));
    g.setStroke(s.state() == State.opens || s.state() == State.waits ? new BasicStroke(1.4f) : new BasicStroke(1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[]{5, 4}, 0));
    g.draw(place);
    h.pic().paint(g, c, 11, (t - 34)/2, 34, isOff ? 0.25f : s.state() == State.waits || s.state() == State.leaving ? 0.55f : 1f);
    Look.text(g, "."+h.extension(), Look.font(14, true), isOff ? Look.t.faint() : Look.t.ink(), 51, 25, w - 56);
    var word= h.isForeign() ? "registered by "+h.owner() : told(s);
    Look.text(g, word, Look.font(12, s.state() == State.opens), s.state() == State.opens ? Look.t.good() : s.state() == State.leaving ? Look.t.bad() : s.state() == State.planned ? Look.t.link() : Look.t.soft(), 51, 43, w - 56);
  }
  private static void stripes(Graphics2D g, java.awt.Shape place, double w, double h){
    var clip= g.getClip();
    g.clip(place);
    g.setColor(Look.a(Look.t.warm(), 60));
    g.setStroke(new BasicStroke(5));
    for (double x= -h; x < w; x += 14){ g.draw(new Line2D.Double(x, h, x + h, 0)); }
    g.setClip(clip);
  }
}

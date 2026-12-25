package fileassociationmanager;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.util.List;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;

final class Flex implements LayoutManager{
  private final boolean across;
  private final int gap;
  private Flex(boolean across, int gap){
    this.across = across;
    this.gap = gap;
  }
  static JPanel row(int gap, Component... parts){ return panel(new Flex(true, gap), parts); }
  static JPanel col(int gap, Component... parts){ return panel(new Flex(false, gap), parts); }
  private static JPanel panel(Flex flex, Component... parts){
    var res= new JPanel(flex);
    res.setOpaque(false);
    Stream.of(parts).forEach(res::add);
    return res;
  }
  static <C extends JComponent> C grow(C c){ return marked(c, "grow"); }
  static <C extends JComponent> C hug(C c){ return marked(c, "hug"); }
  static <C extends JComponent> C tall(C c){ return marked(c, "tall"); }
  private static <C extends JComponent> C marked(C c, String mark){
    c.putClientProperty(mark, true);
    return c;
  }
  static <C extends JComponent> C sized(C c, int w, int h){
    c.setPreferredSize(new Dimension(w, h));
    return c;
  }
  static <C extends JComponent> C padded(C c, int top, int left, int bottom, int right){
    c.setBorder(BorderFactory.createEmptyBorder(top, left, bottom, right));
    return c;
  }
  private static boolean is(Component c, String mark){ return c instanceof JComponent j && j.getClientProperty(mark) != null; }
  private static List<Component> shown(Container c){ return Stream.of(c.getComponents()).filter(Component::isVisible).toList(); }
  private Dimension wanted(Component c, int width){
    if (!across && width > 0 && c.getWidth() != width){ c.setSize(width, Math.max(1, c.getHeight())); }
    return c.getPreferredSize();
  }
  @Override public Dimension preferredLayoutSize(Container c){
    var in= c.getInsets();
    var width= c.getWidth() - in.left - in.right;
    var parts= shown(c);
    var sizes= parts.stream().map(p -> wanted(p, width)).toList();
    var along= sizes.stream().mapToInt(d -> across ? d.width : d.height).sum() + gap*Math.max(0, parts.size() - 1);
    var over= sizes.stream().mapToInt(d -> across ? d.height : d.width).max().orElse(0);
    return new Dimension((across ? along : over) + in.left + in.right, (across ? over : along) + in.top + in.bottom);
  }
  @Override public Dimension minimumLayoutSize(Container c){ return new Dimension(0, 0); }
  @Override public void layoutContainer(Container c){
    var in= c.getInsets();
    var w= c.getWidth() - in.left - in.right;
    var h= c.getHeight() - in.top - in.bottom;
    var parts= shown(c);
    var sizes= parts.stream().map(p -> wanted(p, w)).toList();
    var used= sizes.stream().mapToInt(d -> across ? d.width : d.height).sum() + gap*Math.max(0, parts.size() - 1);
    var growing= (int)parts.stream().filter(p -> is(p, "grow")).count();
    var spare= (across ? w : h) - used;
    var given= 0;
    var at= across ? in.left : in.top;
    for (int i= 0; i < parts.size(); i += 1){
      var p= parts.get(i);
      var d= sizes.get(i);
      var extra= is(p, "grow") ? spare/growing + (given < Math.abs(spare%growing) ? Integer.signum(spare) : 0) : 0;
      if (is(p, "grow")){ given += 1; }
      if (across){
        var high= is(p, "tall") ? h : Math.min(h, d.height);
        p.setBounds(at, in.top + (h - high)/2, Math.max(0, d.width + extra), high);
        at += d.width + extra + gap;
        continue;
      }
      p.setBounds(in.left, at, is(p, "hug") ? Math.min(w, d.width) : w, Math.max(0, d.height + extra));
      at += d.height + extra + gap;
    }
  }
  @Override public void addLayoutComponent(String name, Component c){}
  @Override public void removeLayoutComponent(Component c){}
}

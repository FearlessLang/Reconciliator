package fileassociationmanager;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.regex.Pattern;

import javax.swing.JComponent;

@SuppressWarnings("serial") final class CodeView extends JComponent{
  private static final Pattern parts= Pattern.compile("//.*|\"[^\"]*\"|\\b(?:var|new)\\b|\\b(?:setExtensions|releaseExtensions|eradicateAll|familyId|extension|path|Objective)\\b|.", Pattern.DOTALL);
  private final List<Code.Line> lines;
  private final Diagram.Lit lit;
  private final Font font;
  private final int high;
  CodeView(List<Code.Line> lines, Diagram.Lit lit, int width){
    this.lines = lines;
    this.lit = lit;
    var longest= lines.stream().mapToInt(l -> l.text().length()).max().orElseThrow();
    var one= getFontMetrics(Look.code(100)).charWidth('m')/100.0;
    font = Look.code(Math.clamp((width - 26)/(one*longest), 9.5, 13));
    high = (int)Math.round(font.getSize2D()*1.42);
    lit.watch(this);
    var mouse= new MouseAdapter(){
      @Override public void mouseMoved(MouseEvent e){ lit.at(at(e.getY())); }
      @Override public void mouseExited(MouseEvent e){ lit.at(""); }
    };
    addMouseListener(mouse);
    addMouseMotionListener(mouse);
  }
  @Override public javax.accessibility.AccessibleContext getAccessibleContext(){
    if (accessibleContext == null){
      accessibleContext = new AccessibleJComponent(){};
      accessibleContext.setAccessibleName(String.join("\n", lines.stream().map(Code.Line::text).toList()));
    }
    return accessibleContext;
  }
  private String at(int y){
    var i= (y - 10)/high;
    return y < 10 || i >= lines.size() ? "" : lines.get(i).key();
  }
  @Override public Dimension getPreferredSize(){ return new Dimension(200, 20 + high*lines.size()); }
  @Override protected void paintComponent(Graphics graphics){
    var g= Look.smooth(graphics);
    for (int i= 0; i < lines.size(); i += 1){
      var l= lines.get(i);
      var y= 10 + i*high;
      if (!l.key().isEmpty()){
        var c= Diagram.colour(l.key());
        g.setColor(Look.a(c, l.key().equals(lit.key) ? 70 : 20));
        g.fillRect(8, y, getWidth() - 10, high);
        g.setColor(c);
        g.fillRect(4, y, 5, high);
      }
      line(g, l.text(), font, 16, y + high*0.76);
    }
    g.dispose();
  }
  private static void line(Graphics2D g, String text, Font font, double x, double y){
    g.setFont(font);
    var one= g.getFontMetrics().getStringBounds("m", g).getWidth();
    var m= parts.matcher(text);
    while (m.find()){
      var t= m.group();
      g.setColor(t.startsWith("//") ? Look.t.faint() : t.startsWith("\"") ? Look.t.good() : t.equals("var") || t.equals("new") ? Look.t.warmText() : t.length() > 1 ? Look.t.link() : Look.t.ink());
      g.drawString(t, (float)(x + one*m.start()), (float)y);
    }
  }
}

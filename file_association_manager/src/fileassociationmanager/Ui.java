package fileassociationmanager;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicScrollBarUI;

@SuppressWarnings("serial") final class Ui{
  enum Kind{ primary, soft, ghost, danger, chosen, done }
  static JLabel label(String text, double size, boolean bold, Color color){
    var res= new JLabel(text){
      @Override protected void paintComponent(Graphics g){
        var s= Look.smooth(g);
        Look.text(s, getText(), getFont(), getForeground(), getInsets().left, s.getFontMetrics(getFont()).getAscent() + getInsets().top, getWidth() - getInsets().left - getInsets().right + 1);
        s.dispose();
      }
    };
    res.putClientProperty("html.disable", true);
    res.setFont(Look.able(Look.font(size, bold), text));
    res.setForeground(color);
    return res;
  }
  static JTextArea words(String text, double size, Color color){
    var res= new JTextArea(text){
      @Override public java.awt.FontMetrics getFontMetrics(java.awt.Font f){ return Look.metrics(f); }
      @Override protected void paintComponent(Graphics g){
        var s= Look.smooth(g);
        super.paintComponent(s);
        s.dispose();
      }
    };
    res.putClientProperty(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    res.setFont(Look.able(Look.font(size, false), text));
    res.setForeground(color);
    res.setLineWrap(true);
    res.setWrapStyleWord(true);
    res.setEditable(false);
    res.setFocusable(false);
    res.setOpaque(false);
    res.setBorder(null);
    return res;
  }
  static JTextArea code(String text){
    var res= words(text, 12, Look.t.soft());
    res.setFont(Look.code(12));
    res.setFocusable(true);
    res.setSelectionColor(Look.a(Look.t.accent(), 90));
    return res;
  }
  private static void bare(javax.swing.AbstractButton b){
    b.setContentAreaFilled(false);
    b.setBorderPainted(false);
    b.setFocusPainted(false);
    b.setOpaque(false);
    b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    b.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "pressed");
    b.getInputMap().put(KeyStroke.getKeyStroke("released ENTER"), "released");
    Focus.marked(b, () -> new Rectangle(b.getSize()));
  }
  static final class Btn extends JButton{
    final Kind kind;
    private final Pic pic;
    private double heat;
    private final Timer timer= new Timer(15, _ -> step());
    Btn tip(String text){
      setToolTipText(text);
      return this;
    }
    Btn(String text, Pic pic, Kind kind, Runnable action){
      super(text);
      this.kind = kind;
      this.pic = pic;
      setFont(Look.font(13, true));
      bare(this);
      getModel().addChangeListener(_ -> timer.start());
      addActionListener(_ -> action.run());
    }
    @Override public void setEnabled(boolean on){ getModel().setEnabled(on); }
    private void step(){
      var goal= getModel().isRollover() && getModel().isEnabled() ? 1.0 : 0.0;
      heat += Math.signum(goal - heat)*Math.min(Look.still ? 1 : 0.14, Math.abs(goal - heat));
      if (heat == goal){ timer.stop(); }
      repaint();
    }
    @Override public Dimension getPreferredSize(){
      if (isPreferredSizeSet()){ return super.getPreferredSize(); }
      var text= getText().isEmpty() ? 0 : getFontMetrics(getFont()).stringWidth(getText()) + 2;
      return new Dimension(text + (pic == null ? 0 : 20) + (text > 0 && pic != null ? 8 : 0) + (text > 0 ? 28 : 16), 36);
    }
    @Override protected void paintComponent(Graphics graphics){
      var g= Look.smooth(graphics);
      var pressed= getModel().isArmed() ? 1 : 0;
      double w= getWidth();
      double h= getHeight();
      var isEnabled= getModel().isEnabled();
      var strong= isEnabled && (kind == Kind.primary || kind == Kind.danger);
      if (strong){ Look.shadow(g, 2, 2, w - 4, h - 4, 9, 4, 60); }
      g.setPaint(!isEnabled && kind != Kind.ghost ? Look.mix(Look.t.card(), Look.t.ink(), 0.07) : switch(kind){
        case primary -> new java.awt.GradientPaint(0, 0, Look.mix(new Color(0x3B78F0), Color.white, heat*0.10), 0, (float)h, new Color(0x1F55CC));
        case danger -> new java.awt.GradientPaint(0, 0, Look.mix(new Color(0xCE3343), Color.white, heat*0.10), 0, (float)h, Look.mix(new Color(0xCE3343), Color.black, 0.18));
        case chosen -> Look.a(Look.t.accent(), 48);
        case soft -> Look.mix(Look.t.raised(), Look.t.accent(), heat*0.10);
        case ghost -> Look.a(Look.t.accent(), (int)(heat*34));
        case done -> Look.a(Look.t.good(), 40 + (int)(heat*34));
      });
      g.fill(Look.round(1, kind == Kind.chosen ? 1 : 1 + pressed, w - 2, h - 2, 10));
      if (isEnabled && kind == Kind.soft){ Look.outline(g, 1, 1 + pressed, w - 2, h - 2, 10, Look.mix(Look.t.line(), Look.a(Look.t.accent(), 160), heat), 1); }
      if (Focus.isShown(this) && strong){ Look.outline(g, 4, 4 + pressed, w - 8, h - 8, 7, Color.white, 1.5); }
      if (Focus.isShown(this) && !strong){ Look.outline(g, 0, 0, w, h + 1, 11, Look.a(Look.t.accent(), 150), 2); }
      g.setFont(getFont());
      var m= g.getFontMetrics();
      var text= m.stringWidth(getText());
      var x= (w - text - (pic == null ? 0 : 20) - (pic != null && text > 0 ? 8 : 0))/2;
      if (pic != null){ (strong ? Pic.white(pic) : pic).paint(g, this, x, (h - 20)/2 + pressed, 20, isEnabled ? 1f : 0.45f); }
      Look.text(g, getText(), getFont(), strong ? Color.white : kind == Kind.done ? Look.t.good() : isEnabled ? Look.t.ink() : Look.t.faint(), x + (pic == null ? 0 : 28), (h + m.getAscent() - m.getDescent())/2 + pressed, w);
      g.dispose();
    }
  }
  static final class Switch extends JToggleButton{
    private double at;
    private final Timer timer= new Timer(15, _ -> step());
    Switch(String text, boolean on, Consumer<Boolean> changed){
      super(text, on);
      at = on ? 1 : 0;
      setFont(Look.font(13, false));
      bare(this);
      addItemListener(_ -> {
        timer.start();
        changed.accept(isSelected());
      });
    }
    private void step(){
      var goal= isSelected() ? 1.0 : 0.0;
      at += Math.signum(goal - at)*Math.min(Look.still ? 1 : 0.16, Math.abs(goal - at));
      if (at == goal){ timer.stop(); }
      repaint();
    }
    @Override public Dimension getPreferredSize(){ return new Dimension(54 + getFontMetrics(getFont()).stringWidth(getText()), 26); }
    @Override protected void paintComponent(Graphics graphics){
      var g= Look.smooth(graphics);
      var y= (getHeight() - 22)/2.0;
      g.setColor(Look.mix(Look.t.idle(), Look.t.accent(), at));
      g.fill(Look.round(1, y, 40, 22, 11));
      if (Focus.isShown(this)){ Look.outline(g, 0, 0, getWidth(), getHeight(), 13, Look.a(Look.t.accent(), 150), 2); }
      g.setColor(Color.white);
      g.fill(new java.awt.geom.Ellipse2D.Double(3 + 18*at, y + 2, 18, 18));
      var m= getFontMetrics(getFont());
      Look.text(g, getText(), getFont(), Look.t.ink(), 50, (getHeight() + m.getAscent() - m.getDescent())/2.0, getWidth() - 50);
      g.dispose();
    }
  }
  static final class Field extends JTextField{
    private final String hint;
    private final Pic pic;
    Field(String text, String hint, Pic pic, Consumer<String> changed){
      super(text);
      this.hint = hint;
      this.pic = pic;
      putClientProperty(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      setFont(Look.font(14, false));
      setForeground(Look.t.ink());
      setCaretColor(Look.t.accent());
      setSelectionColor(Look.a(Look.t.accent(), 90));
      setSelectedTextColor(Look.t.ink());
      setOpaque(false);
      setBorder(BorderFactory.createEmptyBorder(0, pic == null ? 12 : 38, 0, 12));
      Focus.marked(this, () -> new Rectangle(getSize()));
      getDocument().addDocumentListener(new DocumentListener(){
        @Override public void insertUpdate(DocumentEvent e){ changed.accept(getText()); }
        @Override public void removeUpdate(DocumentEvent e){ changed.accept(getText()); }
        @Override public void changedUpdate(DocumentEvent e){}
      });
    }
    @Override public Dimension getPreferredSize(){ return new Dimension(180, 38); }
    @Override public java.awt.FontMetrics getFontMetrics(java.awt.Font f){ return Look.metrics(f); }
    @Override protected void paintComponent(Graphics graphics){
      var g= Look.smooth(graphics);
      double w= getWidth();
      double h= getHeight();
      g.setColor(Look.dark ? Look.t.card() : Look.t.raised());
      g.fill(Look.round(1, 1, w - 2, h - 2, 10));
      Look.outline(g, 1, 1, w - 2, h - 2, 10, isFocusOwner() ? Look.t.accent() : Look.t.line(), isFocusOwner() ? 2 : 1);
      if (pic != null){ pic.paint(g, this, 11, (h - 20)/2, 20); }
      if (getText().isEmpty()){ Look.text(g, hint, getFont(), Look.t.faint(), getInsets().left, getBaseline(getWidth(), getHeight()), w - getInsets().left - 8); }
      super.paintComponent(g);
      g.dispose();
    }
  }
  static final class Tap extends JButton{
    interface Painter{ void paint(Graphics2D g, Tap tap, boolean hot); }
    private final Painter painter;
    Tap(int w, int h, Painter painter, Runnable action){
      this.painter = painter;
      setPreferredSize(new Dimension(w, h));
      bare(this);
      addActionListener(_ -> action.run());
    }
    @Override protected void paintComponent(Graphics graphics){
      var g= Look.smooth(graphics);
      painter.paint(g, this, getModel().isRollover());
      if (Focus.isShown(this)){ Look.outline(g, 0, 0, getWidth(), getHeight(), 12, Look.a(Look.t.accent(), 150), 2); }
      g.dispose();
    }
  }
  static JPanel card(int radius, int depth, JComponent inside){
    var res= painted((g, c) -> Look.card(g, depth, depth, c.getWidth() - 2.0*depth, c.getHeight() - 2.0*depth, radius, Look.t.card(), depth));
    res.add(inside);
    return Flex.padded(res, depth, depth, depth, depth);
  }
  static JPanel painted(int w, int h, BiConsumer<Graphics2D,JComponent> paint){ return Flex.sized(painted(paint), w, h); }
  static JPanel painted(BiConsumer<Graphics2D,JComponent> paint){
    var inside= new java.awt.BorderLayout(){
      @Override public Dimension preferredLayoutSize(java.awt.Container c){
        if (c.getWidth() > 0){ java.util.stream.Stream.of(c.getComponents()).forEach(p -> p.setSize(c.getWidth(), p.getHeight())); }
        return super.preferredLayoutSize(c);
      }
    };
    var res= new JPanel(inside){
      @Override protected void paintComponent(Graphics graphics){
        var g= Look.smooth(graphics);
        paint.accept(g, this);
        g.dispose();
      }
    };
    res.setOpaque(false);
    return res;
  }
  static JScrollPane scroll(Component inside){
    var res= new JScrollPane(inside, JScrollPane.VERTICAL_SCROLLBAR_ALWAYS, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER){
      @Override protected void paintChildren(Graphics g){
        super.paintChildren(g);
        var seen= getViewport().getViewRect();
        faded(g, seen.y, 0, getViewport().getWidth(), 1);
        faded(g, getViewport().getViewSize().height - seen.y - seen.height, getHeight(), getViewport().getWidth(), -1);
      }
    };
    res.getViewport().setScrollMode(javax.swing.JViewport.SIMPLE_SCROLL_MODE);
    res.setOpaque(false);
    res.getViewport().setOpaque(false);
    res.setBorder(null);
    res.setViewportBorder(null);
    res.getVerticalScrollBar().setUI(new Slim());
    res.getVerticalScrollBar().setUnitIncrement(24);
    res.getVerticalScrollBar().setOpaque(false);
    res.getVerticalScrollBar().setPreferredSize(new Dimension(12, 0));
    return res;
  }
  private static void faded(Graphics g, int hidden, int edge, int w, int side){
    var h= Math.max(0, Math.min(18, hidden));
    for (int i= 0; i < h; i += 1){
      g.setColor(Look.a(Look.t.card(), 230*(h - i)/18));
      g.fillRect(0, side > 0 ? i : edge - 1 - i, w, 1);
    }
  }
  static void replaced(JScrollPane pane, JComponent inside){
    var at= pane.getViewport().getViewRect();
    pane.setViewportView(inside);
    java.awt.EventQueue.invokeLater(() -> inside.scrollRectToVisible(at));
  }
  static final class Filling extends JPanel implements javax.swing.Scrollable{
    Filling(JComponent inside){
      super(new java.awt.BorderLayout());
      setOpaque(false);
      add(inside);
    }
    @Override public Dimension getPreferredScrollableViewportSize(){ return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d){ return 24; }
    @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d){ return r.height; }
    @Override public boolean getScrollableTracksViewportWidth(){ return true; }
    @Override public boolean getScrollableTracksViewportHeight(){ return false; }
  }
  private static final class Slim extends BasicScrollBarUI{
    private static JButton none(){
      var res= Flex.sized(new JButton(), 0, 0);
      res.setFocusable(false);
      return res;
    }
    @Override protected JButton createDecreaseButton(int o){ return none(); }
    @Override protected JButton createIncreaseButton(int o){ return none(); }
    @Override protected void paintTrack(Graphics g, JComponent c, Rectangle r){}
    @Override protected void paintThumb(Graphics graphics, JComponent c, Rectangle r){
      var g= Look.smooth(graphics);
      g.setColor(Look.a(Look.t.soft(), isDragging ? 170 : isThumbRollover() ? 130 : 80));
      g.fill(Look.round(r.x + 3, r.y + 2, r.width - 5, r.height - 4, 3.5));
      g.dispose();
    }
    @Override protected Dimension getMinimumThumbSize(){ return new Dimension(8, 40); }
  }
}

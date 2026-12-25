package fileassociationmanager;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.Timer;

@SuppressWarnings("serial") final class Stage extends JComponent{
  private record Sheet(JComponent body, int w, int h, double at, Runnable closed){}
  private final List<Sheet> sheets= new ArrayList<>();
  private double shown;
  private final Timer timer= new Timer(12, _ -> step());
  private List<Integer> before= List.of();
  private long start;
  private BufferedImage sharp;
  private BufferedImage frost;
  Stage(JFrame frame){
    frame.setGlassPane(this);
    setLayout(null);
    setOpaque(true);
    setFocusCycleRoot(true);
    addMouseListener(new MouseAdapter(){
      @Override public void mousePressed(MouseEvent e){ if (!sheets.isEmpty() && !sheets.getLast().body().getBounds().contains(e.getPoint())){ close(); } }
    });
    addMouseWheelListener(_ -> {});
    registerKeyboardAction(_ -> close(), KeyStroke.getKeyStroke("ESCAPE"), WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
  }
  void open(JComponent content, int w, int h, Runnable closed){ open(content, w, h, 0.5, closed); }
  void open(JComponent content, int w, int h, double at, Runnable closed){
    var path= Focus.path(getRootPane());
    if (sheets.isEmpty() && !path.isEmpty()){ before = path; }
    sheets.forEach(s -> s.body().setVisible(false));
    var body= Ui.card(20, 14, content);
    add(body);
    body.setSize(w + 28, 2000);
    body.validate();
    sheets.add(new Sheet(body, w + 28, h == 0 ? body.getPreferredSize().height : h + 28, at, closed));
    start = System.nanoTime();
    shown = Look.still ? 1 : 0;
    setVisible(true);
    timer.start();
    revalidate();
    first(body, Ui.Field.class::isInstance).or(() -> first(body, c -> c instanceof Ui.Btn b && b.kind == Ui.Kind.primary)).orElse(body).requestFocusInWindow();
  }
  private static Optional<Component> first(Component c, Predicate<Component> kind){
    if (kind.test(c)){ return Optional.of(c); }
    return c instanceof Container room ? Stream.of(room.getComponents()).flatMap(p -> first(p, kind).stream()).findFirst() : Optional.empty();
  }
  void close(){
    if (sheets.isEmpty()){ return; }
    var last= sheets.removeLast();
    remove(last.body());
    if (sheets.isEmpty()){
      setVisible(false);
      sharp = null;
      frost = null;
      EventQueue.invokeLater(() -> { if (sheets.isEmpty()){ Focus.back(getRootPane(), before); } });
    }
    else{ sheets.getLast().body().setVisible(true); }
    revalidate();
    repaint();
    last.closed().run();
  }
  private void step(){
    shown = Look.still ? 1 : Math.min(1, (System.nanoTime() - start)/1.8e8);
    if (shown == 1){ timer.stop(); }
    place();
    repaint();
  }
  void end(){ while (!sheets.isEmpty()){ close(); } }
  private void place(){
    for (var s : sheets){
      var w= Math.min(s.w(), getWidth() - 16);
      var h= Math.min(s.h(), getHeight() - 16);
      s.body().setBounds((int)((getWidth() - w)*s.at()), (getHeight() - h)/2 + (int)((1 - shown)*(1 - shown)*36), w, h);
      s.body().validate();
    }
  }
  @Override public void doLayout(){ place(); }
  @Override public Dimension getPreferredSize(){ return new Dimension(0, 0); }
  private void print(){
    sharp = Look.printed(getRootPane().getContentPane());
    frost = sharp;
    for (int i= 2; i <= 16; i *= 2){ frost = stretched(i); }
    for (int i= 8; i > 0; i /= 2){ frost = stretched(i); }
    var g= frost.createGraphics();
    g.setColor(Look.dark ? new Color(11, 15, 28, 130) : new Color(255, 255, 255, 90));
    g.fillRect(0, 0, getWidth(), getHeight());
    g.dispose();
  }
  private BufferedImage stretched(int part){
    var w= getWidth()/part;
    var h= getHeight()/part;
    return Look.drawn(w, h, g -> g.drawImage(frost, 0, 0, w, h, null));
  }
  @Override protected void paintComponent(Graphics graphics){
    if (frost == null || frost.getWidth() != getWidth() || frost.getHeight() != getHeight()){ print(); }
    var g= (Graphics2D)graphics.create();
    if (shown < 1){ g.drawImage(sharp, 0, 0, getWidth(), getHeight(), null); }
    g.setComposite(AlphaComposite.SrcOver.derive((float)shown));
    g.drawImage(frost, 0, 0, null);
    g.dispose();
  }
}

package fileassociationmanager;

import java.awt.BasicStroke;
import java.awt.EventQueue;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLayeredPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

@SuppressWarnings("serial") final class Effects extends JComponent{
  private record Flake(Pic pic, double x, double y, double fast, double up, double size, double spin){}
  private List<Flake> flakes= List.of();
  private long last;
  private double seconds;
  private Pic carried;
  private Point at;
  private final Timer timer= new Timer(15, _ -> step());
  private BufferedImage past;
  private Point source;
  private long turned;
  private final Timer turning= new Timer(12, _ -> turn());
  Effects(JFrame frame){
    frame.getLayeredPane().add(this, JLayeredPane.DRAG_LAYER);
    setVisible(false);
  }
  @Override public boolean contains(int x, int y){ return false; }
  void carry(Pic pic, Point where){
    carried = pic;
    at = where;
    setBounds(0, 0, getParent().getWidth(), getParent().getHeight());
    setVisible(true);
    repaint();
  }
  void drop(){
    carried = null;
    seen();
  }
  private void seen(){ setVisible(carried != null || timer.isRunning() || turning.isRunning()); }
  void turned(JComponent button, Runnable change){
    if (Look.still){ change.run(); return; }
    var all= getParent();
    past = Look.printed(all);
    source = SwingUtilities.convertPoint(button, button.getWidth()/2, button.getHeight()/2, all);
    change.run();
    turned = System.nanoTime();
    setBounds(0, 0, all.getWidth(), all.getHeight());
    turning.start();
    seen();
  }
  private void turn(){
    if (System.nanoTime() - turned > 480_000_000L){
      turning.stop();
      past = null;
      seen();
    }
    repaint();
  }
  private void past(Graphics2D g){
    var age= Math.min(1, (System.nanoTime() - turned)/4.8e8);
    var r= (1 - Math.pow(1 - age, 3))*Math.hypot(getWidth(), getHeight());
    var circle= new Ellipse2D.Double(source.x - r, source.y - r, 2*r, 2*r);
    var rest= new Area(new Rectangle(getSize()));
    rest.subtract(new Area(circle));
    g.setClip(rest);
    g.drawImage(past, 0, 0, getWidth(), getHeight(), null);
    g.setClip(null);
    g.setColor(Look.a(Look.t.accent(), 90));
    g.setStroke(new BasicStroke(3));
    g.draw(circle);
  }
  void party(List<Pic> pics, List<Point> from){
    if (Look.still){ return; }
    Pic.painters.execute(() -> {
      pics.stream().limit(46).forEach(p -> p.at(64));
      EventQueue.invokeLater(() -> flying(pics, from));
    });
  }
  private void flying(List<Pic> pics, List<Point> from){
    var r= new Random();
    var res= new ArrayList<Flake>();
    setBounds(0, 0, getParent().getWidth(), getParent().getHeight());
    for (int i= 0; i < 46; i += 1){
      var at= from.isEmpty() ? new Point((int)(getWidth()*(0.2 + 0.6*r.nextDouble())), getHeight() - 30) : from.get(i%from.size());
      res.add(new Flake(pics.get(i%pics.size()), at.x, at.y, (r.nextDouble() - 0.5)*getWidth()*0.55, getHeight()*((from.isEmpty() ? 0.85 : 0.35) + 0.75*r.nextDouble()), 24 + r.nextInt(26), (r.nextDouble() - 0.5)*7));
    }
    flakes = res;
    last = System.nanoTime();
    seconds = 0;
    setVisible(true);
    timer.start();
  }
  private void step(){
    var now= System.nanoTime();
    var passed= (now - last)/1e9;
    last = now;
    if (getRootPane().getGlassPane().isVisible() || !SwingUtilities.getWindowAncestor(this).isFocused()){ return; }
    seconds += passed;
    if (seconds > 2.2){
      timer.stop();
      flakes = List.of();
      seen();
    }
    repaint();
  }
  @Override protected void paintComponent(Graphics graphics){
    var g= Look.smooth(graphics);
    var s= seconds;
    if (turning.isRunning()){ past(g); }
    var place= g.getTransform();
    flakes.forEach(f -> {
      g.setTransform(place);
      var y= f.y() - f.up()*s + getHeight()*0.75*s*s;
      var fade= (float)Math.max(0, Math.min(1, (2.2 - s)/0.6));
      g.setComposite(java.awt.AlphaComposite.SrcOver.derive(fade));
      g.transform(AffineTransform.getTranslateInstance(f.x() + f.fast()*s, y));
      g.rotate(f.spin()*s);
      g.drawImage(f.pic().at(64), (int)(-f.size()/2), (int)(-f.size()/2), (int)f.size(), (int)f.size(), null);
    });
    g.setTransform(place);
    g.setComposite(java.awt.AlphaComposite.SrcOver);
    if (carried != null){
      Look.shadow(g, at.x - 26, at.y - 22, 52, 52, 16, 8, 50);
      carried.paint(g, this, at.x - 34, at.y - 38, 68);
    }
    g.dispose();
  }
}

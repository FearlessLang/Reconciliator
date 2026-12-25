package fileassociationmanager;

import java.awt.EventQueue;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.geom.AffineTransform;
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
    setVisible(timer.isRunning());
  }
  void party(List<Pic> pics, List<Point> from){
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
    if (SwingUtilities.getWindowAncestor(this).isFocused()){ seconds += (now - last)/1e9; }
    last = now;
    if (seconds > 2.2){
      timer.stop();
      flakes = List.of();
      setVisible(carried != null);
    }
    repaint();
  }
  @Override protected void paintComponent(Graphics graphics){
    var g= Look.smooth(graphics);
    var s= seconds;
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

package fileassociationmanager;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.Timer;

@SuppressWarnings("serial") final class Stage extends JComponent{
  private record Sheet(JComponent body, int w, int h, Runnable closed){}
  private final List<Sheet> sheets= new ArrayList<>();
  private double shown;
  private final Timer timer= new Timer(12, _ -> step());
  private Component before;
  Stage(JFrame frame){
    frame.setGlassPane(this);
    setLayout(null);
    setFocusCycleRoot(true);
    addMouseListener(new MouseAdapter(){
      @Override public void mousePressed(MouseEvent e){ if (!sheets.isEmpty() && !sheets.getLast().body().getBounds().contains(e.getPoint())){ close(); } }
    });
    addMouseWheelListener(_ -> {});
    registerKeyboardAction(_ -> close(), KeyStroke.getKeyStroke("ESCAPE"), WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
  }
  void open(JComponent content, int w, int h, Runnable closed){
    if (sheets.isEmpty()){ before = getRootPane().getParent() instanceof JFrame f ? f.getFocusOwner() : null; }
    sheets.forEach(s -> s.body().setVisible(false));
    var body= Ui.card(20, 14, content);
    add(body);
    body.setSize(w + 28, 2000);
    body.validate();
    sheets.add(new Sheet(body, w + 28, h == 0 ? body.getPreferredSize().height : h + 28, closed));
    shown = 0;
    setVisible(true);
    timer.start();
    revalidate();
    body.requestFocusInWindow();
  }
  void close(){
    if (sheets.isEmpty()){ return; }
    var last= sheets.removeLast();
    remove(last.body());
    if (sheets.isEmpty()){
      setVisible(false);
      if (before != null){ before.requestFocusInWindow(); }
    }
    else{ sheets.getLast().body().setVisible(true); }
    revalidate();
    repaint();
    last.closed().run();
  }
  private void step(){
    shown = Math.min(1, shown + 0.09);
    if (shown == 1){ timer.stop(); }
    place();
    repaint();
  }
  void end(){ while (!sheets.isEmpty()){ close(); } }
  private void place(){
    for (var s : sheets){
      var w= Math.min(s.w(), getWidth() - 16);
      var h= Math.min(s.h(), getHeight() - 16);
      s.body().setBounds((getWidth() - w)/2, (getHeight() - h)/2 + (int)((1 - shown)*(1 - shown)*36), w, h);
      s.body().validate();
    }
  }
  @Override public void doLayout(){ place(); }
  @Override public Dimension getPreferredSize(){ return new Dimension(0, 0); }
  @Override protected void paintComponent(Graphics g){
    g.setColor(new Color(8, 14, 30, (int)(shown*(Look.dark ? 160 : 105))));
    g.fillRect(0, 0, getWidth(), getHeight());
  }
}

package fileassociationmanager;

import java.awt.EventQueue;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.UIManager;

public final class Main{
  final JFrame frame= new JFrame("File Association Manager");
  final Stage stage= new Stage(frame);
  final Model model= new Model();
  final Effects effects= new Effects(frame);
  private boolean isExpert;
  private final JComponent working= Ui.painted(10, 4, this::working);
  private final Timer timer= new Timer(16, _ -> working.repaint());
  private final Timer growing= new Timer(200, _ -> grown());
  private final Expert.State expertState= new Expert.State();
  private final Easy.State easyState= new Easy.State();
  private Ui.Btn sun;
  Expert expert;
  Easy easy;
  Main(){
    frame.setIconImages(IntStream.of(16, 20, 24, 32, 40, 48, 64, 128, 256).mapToObj(s -> Pic.of("fearless").at(s)).toList());
    frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    frame.addWindowListener(new java.awt.event.WindowAdapter(){ @Override public void windowClosing(java.awt.event.WindowEvent e){ closing(); } });
    frame.addWindowFocusListener(new java.awt.event.WindowAdapter(){ @Override public void windowGainedFocus(java.awt.event.WindowEvent e){ if (!stage.isVisible()){ model.look(); } } });
    var room= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    frame.setMinimumSize(new Dimension(Math.min(900, room.width), Math.min(560, room.height)));
    model.watchers.add(() -> {
      if (model.busy > 0){ timer.start(); }
      else{ timer.stop(); }
      working.repaint();
    });
    model.watchers.add(() -> { refresh(); });
    model.unread = e -> stage.open(Dialogs.told("symbol/face_sad", "This computer does not answer", e instanceof Failed ? e.getMessage() : ""+e, new Ui.Btn("Try again", null, Ui.Kind.primary, () -> {
      stage.close();
      model.refresh();
    })), 500, 0, () -> {});
    model.resumed = l -> Confirm.open(stage, model, l, false, _ -> {});
    build();
    frame.setBackground(Look.t.top());
    growing.setRepeats(false);
    frame.addComponentListener(new ComponentAdapter(){
      private int shape= shape();
      @Override public void componentResized(ComponentEvent e){
        growing.restart();
        if (shape == shape()){ return; }
        shape = shape();
        build();
      }
    });
  }
  private void grown(){
    var least= frame.getMinimumSize();
    if (frame.getWidth() < least.width || frame.getHeight() < least.height){ frame.setSize(Math.max(frame.getWidth(), least.width), Math.max(frame.getHeight(), least.height)); }
  }
  private void closing(){
    stage.end();
    if (!easy.isUnfinished()){ end(); return; }
    var text= model.busy > 0 ? "This program still works on a change. It finishes that change and then closes, but it forgets what is not real yet." : "You dressed some files, but you did not press \"Make it real\". These changes get lost when this window closes.";
    var go= new Ui.Btn("Close and forget them", null, Ui.Kind.soft, this::end);
    stage.open(Dialogs.told("symbol/warning", "Some changes are not real yet", text, go, new Ui.Btn("Stay here", null, Ui.Kind.primary, stage::close)), 500, 0, () -> {});
  }
  private void end(){
    frame.setVisible(false);
    stage.end();
    new Thread(() -> {
      model.end();
      System.exit(0);
    }).start();
  }
  private int shape(){ return (int)IntStream.of(620, 700, 800).filter(h -> frame.getHeight() >= h).count() + 4*(int)IntStream.of(1000, 1120, 1150, 1200).filter(w -> frame.getWidth() >= w).count(); }
  private void working(Graphics2D g, JComponent c){
    if (model.busy == 0){ return; }
    var w= c.getWidth() - 40.0;
    var at= (System.nanoTime()/1e9)%1.6/1.6;
    g.setColor(Look.a(Look.t.accent(), 40));
    g.fill(Look.round(20, 0, w, 3, 1.5));
    g.setPaint(new GradientPaint(0, 0, Look.t.accent(), (float)w, 0, Look.t.warm()));
    g.clip(Look.round(20, 0, w, 3, 1.5));
    g.fill(Look.still ? Look.round(20, 0, w, 3, 1.5) : Look.round(20 + w*(1.3*at - 0.3), 0, w*0.3, 3, 1.5));
  }
  private void dressed(){ Desk.here.dressed(frame, Look.dark, Look.t.top(), Look.t.soft()); }
  void refresh(){
    if (isExpert){ expert.refresh(); return; }
    easy.refresh();
  }
  void expert(boolean on){
    isExpert = on;
    build();
  }
  private void turned(){
    effects.turned(sun, () -> {
      Look.dark(!Look.dark);
      build();
      dressed();
    });
  }
  void build(){ Focus.kept(frame.getRootPane(), this::newView); }
  private void newView(){
    UIManager.put("ToolTip.background", Look.t.ink());
    UIManager.put("ToolTip.foreground", Look.t.card());
    UIManager.put("ToolTip.font", Look.font(12, false));
    UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(4, 8, 5, 8));
    expert = new Expert(frame, stage, model, expertState);
    easy = new Easy(frame, stage, effects, model, easyState);
    var title= Ui.label("File Association Manager", 15, true, Look.t.soft());
    sun = new Ui.Btn("", Pic.of("symbol/dark_mode"), Ui.Kind.ghost, this::turned).tip(Look.dark ? "Light colours" : "Dark colours");
    var head= Flex.padded(Flex.row(14, Ui.painted(40, 40, (g, c) -> Pic.of("fearless").paint(g, c, 0, 0, 40)), Flex.grow(title), Ui.card(13, 0, Flex.padded(Flex.row(2, new Ui.Btn("Easy", Pic.of("symbol/heart"), isExpert ? Ui.Kind.ghost : Ui.Kind.chosen, () -> expert(false)), new Ui.Btn("Expert", Pic.of("symbol/settings"), isExpert ? Ui.Kind.chosen : Ui.Kind.ghost, () -> expert(true))), 2, 2, 2, 2)), sun), 14, 20, 8, 20);
    frame.setContentPane(back(Flex.col(0, head, working, Flex.grow(isExpert ? expert.view() : easy.view()))));
    if (!model.all.isEmpty()){ refresh(); }
    frame.revalidate();
  }
  @SuppressWarnings("serial") private static JPanel back(JComponent inside){
    var res= new JPanel(new java.awt.BorderLayout()){
      @Override protected void paintComponent(Graphics graphics){
        var g= Look.smooth(graphics);
        Look.backdrop(g, getWidth(), getHeight());
        g.dispose();
      }
    };
    res.add(inside);
    return res;
  }
  private static void shocked(Throwable e){
    e.printStackTrace();
    var frame= (JFrame)java.awt.Frame.getFrames()[0];
    var stage= (Stage)frame.getGlassPane();
    if (stage.isVisible()){ return; }
    var trace= Stream.concat(Stream.of(""+e), Stream.of(e.getStackTrace()).map(s -> "  "+s)).collect(Collectors.joining("\n"));
    var body= Flex.col(12, Ui.label("Something unexpected happened", 20, true, Look.t.ink()), Ui.words("This is a mistake of this program, not of you. This text helps the people who can correct it.", 14, Look.t.soft()), Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(Ui.code(trace))), 10, 10)), Flex.hug(new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)));
    stage.open(Flex.padded(body, 22, 24, 20, 24), 720, 460, () -> {});
  }
  public static void main(String[] args){
    Focus.watch();
    Thread.setDefaultUncaughtExceptionHandler((_, e) -> EventQueue.invokeLater(() -> shocked(e)));
    EventQueue.invokeLater(() -> {
      Look.dark(Desk.here.prefersDark());
      Look.still = Desk.here.prefersStill();
      var m= new Main();
      var room= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
      m.frame.setSize(Math.min(1400, room.width*24/25), Math.min(900, room.height*24/25));
      m.frame.setLocationRelativeTo(null);
      m.frame.setVisible(true);
      m.dressed();
      m.model.refresh();
      Pic.painters.execute(Change::tidy);
    });
  }
}

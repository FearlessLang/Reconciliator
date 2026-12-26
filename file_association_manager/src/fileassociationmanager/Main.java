package fileassociationmanager;

import java.awt.EventQueue;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Dimension;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.Timer;
import javax.swing.UIManager;

public final class Main{
  final JFrame frame= new JFrame("File Association Manager");
  final Stage stage= new Stage(frame);
  final Model model= new Model();
  private final Tour tour= new Tour(stage, model, this::build);
  private boolean isStarted;
  private String said= "";
  private boolean isTrouble;
  private final JComponent working= Ui.painted(10, 4, this::working);
  private final Timer timer= new Timer(16, _ -> working.repaint());
  private final Timer growing= new Timer(200, _ -> grown());
  Main(){
    frame.setIconImages(IntStream.of(16, 20, 24, 32, 40, 48, 64, 128, 256).mapToObj(s -> Pic.of("fearless").at(s)).toList());
    frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    frame.addWindowListener(new java.awt.event.WindowAdapter(){ @Override public void windowClosing(java.awt.event.WindowEvent e){ closing(); } });
    frame.addWindowFocusListener(new java.awt.event.WindowAdapter(){ @Override public void windowGainedFocus(java.awt.event.WindowEvent e){ if (!stage.isVisible()){ model.look(); } } });
    var room= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    frame.setMinimumSize(new Dimension(Math.min(800, room.width), Math.min(600, room.height)));
    model.watchers.add(() -> {
      if (model.busy > 0){ timer.start(); }
      else{ timer.stop(); }
      working.repaint();
    });
    model.ask = o -> Dialogs.asked(stage, model, o);
    model.watchers.add(this::changed);
    model.unread = e -> stage.open(Dialogs.told("symbol/face_sad", "This computer does not answer", e instanceof Failed ? e.getMessage() : ""+e, new Ui.Btn("Try again", null, Ui.Kind.primary, stage::close)), 500, 0, model::refresh);
    build();
    frame.setBackground(Look.t.top());
    growing.setRepeats(false);
    new Timer(1500, _ -> { if (isStarted && !stage.isVisible() && tour.isWaiting()){ model.look(); } }).start();
    frame.addComponentListener(new ComponentAdapter(){
      private Dimension shape= shape();
      @Override public void componentResized(ComponentEvent e){
        growing.restart();
        if (shape.equals(shape())){ return; }
        shape = shape();
        build();
      }
    });
  }
  private Object seen= List.of();
  private void changed(){
    var now= List.of(model.busy > 0, model.now);
    if (now.equals(seen)){ return; }
    seen = now;
    build();
  }
  private void grown(){
    var least= frame.getMinimumSize();
    if (frame.getWidth() < least.width || frame.getHeight() < least.height){ frame.setSize(Math.max(frame.getWidth(), least.width), Math.max(frame.getHeight(), least.height)); }
  }
  private void closing(){
    stage.end();
    if (!isStarted || !Desk.here.isKept()){ end(); return; }
    var keep= new Ui.Btn("Keep the changes and close", null, Ui.Kind.soft, this::end);
    var undo= new Ui.Btn("Undo all and close", null, Ui.Kind.primary, () -> undo(this::end));
    stage.open(Dialogs.told("symbol/question", "Close the demo", "The demo is still on this computer: the folder file_association_demo, and the changes that you made.\nUndo all makes everything as it was before the demo started.", keep, undo), 560, 0, () -> {});
  }
  private void end(){
    frame.setVisible(false);
    stage.end();
    new Thread(() -> {
      model.end();
      if (!Desk.here.isKept()){ Demo.gone(Desk.here.ownFolder()); }
      System.exit(0);
    }).start();
  }
  private void said(String text, boolean isTrouble){
    said = text;
    this.isTrouble = isTrouble;
    build();
  }
  private void start(){
    if (!Desk.here.isKept() && Files.exists(Demo.folder)){ said("The folder "+Demo.folder+" is already on this computer, and this demo did not make it. Give that folder another name, then press Start.", true); return; }
    var room= room();
    var w= Math.clamp((int)(room.width*(Desk.here.isPlacing() ? 0.65 : 0.5)), 800, 1300);
    frame.setExtendedState(JFrame.NORMAL);
    frame.setBounds(room.x, room.y, w, room.height);
    model.work(Demo::create, () -> {
      isStarted = true;
      folders();
      tour.start();
    });
  }
  private void folders(){
    var room= room();
    var place= new java.awt.Rectangle(frame.getX() + frame.getWidth(), room.y, room.x + room.width - frame.getX() - frame.getWidth(), room.height);
    Pic.painters.execute(() -> {
      Desk.here.folders(place.width < 300 ? new java.awt.Rectangle(room.x + room.width/2, room.y, room.width/2, room.height) : place);
      if (Desk.here.isPlacing()){ EventQueue.invokeLater(frame::toFront); }
    });
  }
  private void undo(Runnable after){
    stage.end();
    model.work(() -> {
      Desk.here.undo();
      Demo.gone(Demo.folder);
    }, () -> {
      isStarted = false;
      tour.restart();
      var stays= Files.exists(Demo.folder);
      said(stays ? "Your files open as before the demo started. Only the folder "+Demo.folder+" is still there, because a program uses it. Close that program, then delete that folder." : "Everything is as it was before the demo started.", stays);
      after.run();
    });
  }
  private static java.awt.Rectangle room(){ return java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds(); }
  private Dimension shape(){ return new Dimension(frame.getWidth()/20, frame.getHeight()/20); }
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
  private void turned(){
    Look.dark(!Look.dark);
    build();
    Desk.here.dressed(frame);
  }
  void build(){ Focus.kept(frame.getRootPane(), this::newView); }
  private void newView(){
    UIManager.put("ToolTip.background", Look.t.ink());
    UIManager.put("ToolTip.foreground", Look.t.card());
    UIManager.put("ToolTip.font", Look.font(12, false));
    UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(4, 8, 5, 8));
    var all= Ui.painted((g, c) -> Look.backdrop(g, c.getWidth(), c.getHeight()));
    all.setOpaque(true);
    var in= frame.getInsets();
    all.add(isStarted ? Flex.col(0, head(), working, Flex.grow(tour.view(frame.getWidth() - in.left - in.right, frame.getHeight() - in.top - in.bottom))) : welcome());
    frame.setContentPane(all);
    frame.revalidate();
  }
  private JComponent head(){
    var systems= Flex.row(2);
    java.util.stream.Stream.concat(Stream.of(Os.here), Stream.of(Os.values()).filter(o -> o != Os.here)).forEach(o -> systems.add(new Ui.Btn(o.title, null, tour.os == o ? Ui.Kind.chosen : Ui.Kind.ghost, () -> tour.system(o)).tip(o == Os.here ? "This computer: every step is real" : "A classroom: the demo only explains, because this computer is not "+o.title)));
    var modes= Flex.row(2, new Ui.Btn("Easy", null, tour.expert ? Ui.Kind.ghost : Ui.Kind.chosen, () -> tour.expert(false)).tip("The main steps, one after the other"), new Ui.Btn("Expert", null, tour.expert ? Ui.Kind.chosen : Ui.Kind.ghost, () -> tour.expert(true)).tip("All the steps, and you can change every call"));
    var sun= new Ui.Btn("", Pic.of("symbol/dark_mode"), Ui.Kind.ghost, this::turned).tip(Look.dark ? "Light colours" : "Dark colours");
    var open= new Ui.Btn("", Pic.of("document/folder_open"), Ui.Kind.ghost, this::folders).tip("Open the two example folders again");
    var undo= new Ui.Btn("UNDO_ALL", null, Ui.Kind.danger, () -> undo(() -> {})).tip(Diagram.tip("Makes this computer as it was before you started this demo: all the changes go away, and the folder file_association_demo too."));
    undo.setEnabled(model.busy == 0);
    return Flex.padded(Flex.row(10, Ui.painted(36, 36, (g, c) -> Pic.of("fearless").paint(g, c, 0, 0, 36)), Ui.card(12, 0, systems), Ui.card(12, 0, modes), Flex.grow(Flex.row(0)), open, sun, undo), 8, 16, 6, 16);
  }
  private JComponent welcome(){
    var isBack= Desk.here.isKept();
    var text= isBack ? "The demo is still on this computer, with the changes that you made last time." : """
      A file association tells the computer which program opens a file, and which picture the file has.
      During this demo you change some associations. The demo brings its own example files and example programs. If you choose so, you can also change which programs open your own files.
      At any time, press UNDO_ALL: everything is again as it was before this demo started.""";
    var place= isBack ? "" : "Start makes the folder "+Demo.folder+(Desk.here.isPlacing() ? " and opens it beside this window." : " and opens it in two windows. Move the two windows beside this window: on this computer, only you can move the windows of another program.")+" UNDO_ALL removes that folder too.";
    var go= new Ui.Btn(model.busy > 0 ? "Getting ready ..." : isBack ? "Continue" : "Start", null, Ui.Kind.primary, this::start);
    go.setFont(Look.font(18, true));
    go.setEnabled(model.busy == 0);
    var buttons= Flex.row(12, Flex.sized(go, 190, 52));
    if (isBack){
      var undo= new Ui.Btn("UNDO_ALL", null, Ui.Kind.danger, () -> undo(() -> {}));
      undo.setFont(Look.font(18, true));
      buttons.add(Flex.sized(undo, 190, 52));
    }
    var body= Flex.col(18, Flex.row(16, Ui.painted(72, 72, (g, c) -> Pic.of("fearless").paint(g, c, 0, 0, 72)), Flex.grow(Flex.sized(Ui.words("This demo teaches you how to use the Java library fileassociations", 24, Look.t.ink()), 10, 68))));
    if (!said.isEmpty()){ body.add(Ui.words(said, 16, isTrouble ? Look.t.warmText() : Look.t.good())); }
    body.add(Ui.words(text.strip(), 15, Look.t.ink()));
    if (!place.isEmpty()){ body.add(Ui.words(place, 13, Look.t.soft())); }
    body.add(Flex.hug(buttons));
    var card= Ui.card(20, 12, Flex.padded(body, 30, 34, 30, 34));
    var side= Math.max(20, (frame.getWidth() - 760)/2);
    return Flex.padded(Flex.col(0, working, Flex.grow(Flex.row(0)), card, Flex.grow(Flex.row(0))), 0, side, 0, side);
  }
  private static void shocked(Throwable e){
    e.printStackTrace();
    var frame= (JFrame)java.awt.Frame.getFrames()[0];
    var stage= (Stage)frame.getGlassPane();
    if (stage.isVisible()){ return; }
    if (e instanceof Failed f){ stage.open(Dialogs.told("symbol/question", f.error, f.getMessage(), new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)), 560, 0, () -> {}); return; }
    var trace= Stream.concat(Stream.of(""+e), Stream.of(e.getStackTrace()).map(s -> "  "+s)).collect(Collectors.joining("\n"));
    var body= Flex.col(12, Ui.label("Something unexpected happened", 20, true, Look.t.ink()), Ui.words("This is a mistake of this program, not of you. This text helps the people who can correct it.", 14, Look.t.soft()), Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(Ui.code(trace))), 10, 10)), Flex.hug(new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)));
    stage.open(Flex.padded(body, 22, 24, 20, 24), 720, 460, () -> {});
  }
  public static void main(String[] args){
    if (args.length > 0){ Opener.main(args); return; }
    Focus.watch();
    Thread.setDefaultUncaughtExceptionHandler((_, e) -> EventQueue.invokeLater(() -> shocked(e)));
    EventQueue.invokeLater(() -> {
      Look.dark(Desk.here.prefersDark());
      Look.still = Desk.here.prefersStill();
      var m= new Main();
      var room= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
      m.frame.setSize(Math.min(960, room.width*24/25), Math.min(700, room.height*24/25));
      m.frame.setLocationRelativeTo(null);
      m.frame.setVisible(true);
      Desk.here.dressed(m.frame);
      m.model.refresh();
    });
  }
}

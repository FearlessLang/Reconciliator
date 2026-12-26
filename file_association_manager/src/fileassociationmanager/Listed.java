package fileassociationmanager;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.AbstractListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.ListSelectionModel;

@SuppressWarnings("serial") final class Listed<T> extends JList<T>{
  record Cell(double w, double h, boolean chosen, boolean hot, Component where){}
  interface Painter<T>{ void paint(Graphics2D g, T item, Cell cell); }
  private final Painter<T> painter;
  private List<T> items= List.of();
  private int hot= -1;
  private String picture= "";
  private String text= "";
  private java.util.function.Function<T,String> tip;
  private java.util.function.Consumer<T> pointed= _ -> {};
  private java.util.function.Function<T,Object> key= t -> t;
  Listed(int w, int h, boolean wrapped, boolean many, Painter<T> painter){
    this.painter = painter;
    setOpaque(false);
    setFixedCellHeight(h);
    if (w > 0){ setFixedCellWidth(w); }
    if (wrapped){
      putClientProperty("List.isFileList", true);
      setLayoutOrientation(HORIZONTAL_WRAP);
      setVisibleRowCount(-1);
    }
    setSelectionMode(many ? ListSelectionModel.MULTIPLE_INTERVAL_SELECTION : ListSelectionModel.SINGLE_SELECTION);
    setCellRenderer((_, item, _, chosen, _) -> stamp(item, chosen));
    var mouse= new MouseAdapter(){
      @Override public void mouseMoved(MouseEvent e){ hot(at(e.getPoint())); }
      @Override public void mouseDragged(MouseEvent e){ hot(-1); }
      @Override public void mouseExited(MouseEvent e){ hot(-1); }
    };
    addMouseListener(mouse);
    addMouseMotionListener(mouse);
    Focus.marked(this, this::lead);
  }
  private java.awt.Rectangle lead(){
    if (items.isEmpty()){ return new java.awt.Rectangle(); }
    var at= Math.clamp(getLeadSelectionIndex(), 0, items.size() - 1);
    return getCellBounds(at, at);
  }
  private final class Stamp extends JComponent{
    T item;
    boolean chosen;
    boolean hot;
    @Override protected void paintComponent(Graphics graphics){
      var g= Look.smooth(graphics);
      painter.paint(g, item, new Cell(getWidth(), getHeight(), chosen, hot, Listed.this));
      g.dispose();
    }
  }
  private final Stamp stamp= new Stamp();
  private Component stamp(T item, boolean chosen){
    stamp.item = item;
    stamp.chosen = chosen;
    stamp.hot = hot >= 0 && hot < items.size() && items.get(hot) == item;
    stamp.setPreferredSize(new Dimension(Math.max(1, getFixedCellWidth()), getFixedCellHeight()));
    return stamp;
  }
  static void marked(Graphics2D g, Cell c){
    if (!c.hot() && !c.chosen()){ return; }
    g.setColor(Look.a(Look.t.accent(), c.chosen() ? 44 : 20));
    g.fill(Look.round(2, 1, c.w() - 8, c.h() - 2, 10));
  }
  int at(Point p){
    var res= locationToIndex(p);
    return res >= 0 && getCellBounds(res, res).contains(p) ? res : -1;
  }
  T item(Point p){ return at(p) < 0 || !getVisibleRect().contains(p) ? null : items.get(at(p)); }
  private void hot(int now){
    if (now == hot){ return; }
    var old= hot;
    hot = now;
    pointed.accept(now >= 0 && now < items.size() ? items.get(now) : null);
    for (int i : new int[]{old, now}){ if (i >= 0 && i < items.size()){ repaint(getCellBounds(i, i)); } }
  }
  Listed<T> filled(int least){
    addComponentListener(new java.awt.event.ComponentAdapter(){
      @Override public void componentResized(java.awt.event.ComponentEvent e){
        var wide= getWidth()/Math.max(1, getWidth()/least);
        if (wide != getFixedCellWidth()){ setFixedCellWidth(wide); }
      }
    });
    return this;
  }
  Listed<T> tips(java.util.function.Function<T,String> tip){
    this.tip = tip;
    javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
    return this;
  }
  Listed<T> pointed(java.util.function.Consumer<T> pointed){
    this.pointed = pointed;
    return this;
  }
  Listed<T> keyed(java.util.function.Function<T,Object> key){
    this.key = key;
    return this;
  }
  void blank(String picture, String text){
    this.picture = picture;
    this.text = text;
  }
  @Override protected void paintComponent(Graphics graphics){
    super.paintComponent(graphics);
    var g= Look.smooth(graphics);
    if (Focus.isShown(this) && !items.isEmpty()){
      var lead= lead();
      Look.outline(g, lead.x, lead.y, lead.width, lead.height, 12, Look.a(Look.t.accent(), 150), 2);
    }
    if (!items.isEmpty() || text.isEmpty()){ return; }
    var size= getHeight() < 220 ? 0 : 96;
    var y= Math.max(16, getHeight()/2.0 - 42 - size/2.0);
    if (size > 0){ Pic.of(picture).paint(g, this, getWidth()/2.0 - 48, y, size); }
    var lines= text.split("\n");
    for (int i= 0; i < lines.length; i += 1){ Look.centered(g, lines[i], Look.font(i == 0 ? 16 : 13, i == 0), i == 0 ? Look.t.ink() : Look.t.soft(), 12, y + size + 30 + i*21, getWidth() - 24); }
    g.dispose();
  }
  void top(){ scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1)); }
  void lit(T item){ hot(item == null ? -1 : items.indexOf(item)); }
  void show(List<T> now){
    var chosen= getSelectedValuesList();
    if (items.equals(now)){ repaint(); return; }
    items = List.copyOf(now);
    hot(-1);
    setValueIsAdjusting(true);
    setModel(new AbstractListModel<T>(){
      private final List<T> all= items;
      @Override public int getSize(){ return all.size(); }
      @Override public T getElementAt(int i){ return all.get(i); }
    });
    choose(chosen);
    setValueIsAdjusting(false);
  }
  void choose(List<T> wanted){
    var keys= wanted.stream().map(key).collect(java.util.stream.Collectors.toSet());
    setSelectedIndices(java.util.stream.IntStream.range(0, items.size()).filter(i -> keys.contains(key.apply(items.get(i)))).toArray());
  }
  List<T> items(){ return items; }
  Listed<T> onChoice(Consumer<List<T>> action){
    addListSelectionListener(e -> { if (!e.getValueIsAdjusting()){ action.accept(getSelectedValuesList()); } });
    return this;
  }
  void onOpen(Consumer<T> action, int clicks){
    addMouseListener(new MouseAdapter(){
      @Override public void mouseClicked(MouseEvent e){
        var item= item(e.getPoint());
        if (item != null && e.getClickCount() == clicks && e.getButton() == MouseEvent.BUTTON1){ action.accept(item); }
      }
    });
    registerKeyboardAction(_ -> { if (getSelectedValue() != null){ action.accept(getSelectedValue()); } }, javax.swing.KeyStroke.getKeyStroke("ENTER"), WHEN_FOCUSED);
  }
  @Override public String getToolTipText(MouseEvent e){ return tip == null || item(e.getPoint()) == null ? null : tip.apply(item(e.getPoint())); }
}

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
  private java.util.function.Function<T,String> tip;
  Listed(int w, int h, boolean wrapped, boolean many, Painter<T> painter){
    this.painter = painter;
    setOpaque(false);
    setFixedCellHeight(h);
    if (w > 0){ setFixedCellWidth(w); }
    if (wrapped){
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
  int at(Point p){
    var res= locationToIndex(p);
    return res >= 0 && getCellBounds(res, res).contains(p) ? res : -1;
  }
  T item(Point p){ return at(p) < 0 ? null : items.get(at(p)); }
  private void hot(int now){
    if (now == hot){ return; }
    var old= hot;
    hot = now;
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
  void lit(T item){ hot(item == null ? -1 : items.indexOf(item)); }
  void show(List<T> now){
    var chosen= getSelectedValuesList();
    var same= items.equals(now);
    if (same){ repaint(); return; }
    items = List.copyOf(now);
    hot = -1;
    setModel(new AbstractListModel<T>(){
      private final List<T> all= items;
      @Override public int getSize(){ return all.size(); }
      @Override public T getElementAt(int i){ return all.get(i); }
    });
    setSelectedIndices(chosen.stream().mapToInt(items::indexOf).filter(i -> i >= 0).toArray());
  }
  List<T> items(){ return items; }
  Listed<T> onChoice(Consumer<List<T>> action){
    addListSelectionListener(e -> { if (!e.getValueIsAdjusting()){ action.accept(getSelectedValuesList()); } });
    return this;
  }
  Listed<T> onOpen(Consumer<T> action, int clicks){
    addMouseListener(new MouseAdapter(){
      @Override public void mouseClicked(MouseEvent e){
        var item= item(e.getPoint());
        if (item != null && e.getClickCount() == clicks && e.getButton() == MouseEvent.BUTTON1){ action.accept(item); }
      }
    });
    registerKeyboardAction(_ -> { if (getSelectedValue() != null){ action.accept(getSelectedValue()); } }, javax.swing.KeyStroke.getKeyStroke("ENTER"), WHEN_FOCUSED);
    return this;
  }
  @Override public String getToolTipText(MouseEvent e){ return tip == null || item(e.getPoint()) == null ? null : tip.apply(item(e.getPoint())); }
}

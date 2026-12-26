package fileassociationmanager;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import javax.swing.JComponent;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;

final class Focus{
  private static final Set<Integer> silent= Set.of(KeyEvent.VK_SHIFT, KeyEvent.VK_CONTROL, KeyEvent.VK_ALT, KeyEvent.VK_META, KeyEvent.VK_WINDOWS);
  private static boolean byKeys;
  static void watch(){ Toolkit.getDefaultToolkit().addAWTEventListener(Focus::used, AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK); }
  private static void used(AWTEvent e){
    var key= e.getID() == KeyEvent.KEY_PRESSED && !silent.contains(((KeyEvent)e).getKeyCode());
    if (byKeys == key || !key && e.getID() != MouseEvent.MOUSE_PRESSED){ return; }
    byKeys = key;
    if (owner() != null){ owner().repaint(); }
  }
  private static Component owner(){ return KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner(); }
  static boolean isShown(Component c){ return byKeys && c.isFocusOwner(); }
  static void marked(JComponent c, Supplier<Rectangle> where){
    c.addFocusListener(new FocusListener(){
      @Override public void focusGained(FocusEvent e){
        c.repaint();
        if (byKeys){ c.scrollRectToVisible(where.get()); }
      }
      @Override public void focusLost(FocusEvent e){ c.repaint(); }
    });
  }
  static List<Integer> path(Container room){
    var res= new ArrayList<Integer>();
    for (var c= owner(); c != null; c = c.getParent()){
      if (c == room){ return res.reversed(); }
      if (c.getParent() != null){ res.add(c.getParent().getComponentZOrder(c)); }
    }
    return List.of();
  }
  static void back(JRootPane room, List<Integer> path){ if (!path.isEmpty()){ EventQueue.invokeLater(() -> { if (isReachable(room, at(room, path))){ at(room, path).requestFocusInWindow(); } }); } }
  static boolean isReachable(JRootPane room, Component c){ return !room.getGlassPane().isVisible() || SwingUtilities.isDescendingFrom(c, room.getGlassPane()); }
  private static Component at(Component c, List<Integer> path){
    if (path.isEmpty() || !(c instanceof Container room) || room.getComponentCount() == 0){ return c; }
    return at(room.getComponent(Math.min(path.getFirst(), room.getComponentCount() - 1)), path.subList(1, path.size()));
  }
  static void kept(JRootPane room, Runnable change){
    var path= path(room);
    change.run();
    back(room, path);
  }
}

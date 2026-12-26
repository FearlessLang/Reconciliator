package fileassociationmanager;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Container;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.swing.text.StyleContext;

final class Look{
  record Tones(Color top, Color bottom, Color glowCold, Color glowWarm, Color card, Color raised, Color line, Color ink, Color soft, Color faint, Color accent, Color link, Color idle, Color warm, Color warmText, Color good, Color bad, Color shadow){}
  private static final Tones light= new Tones(c(0xE9EFFB), c(0xD8E2F6), a(0x5B9DFF, 60), a(0xFF9A56, 55), c(0xF5F8FE), c(0xFFFFFF), a(0x1B2A4E, 26), c(0x17223B), c(0x4A5570), c(0x5A6680), c(0x2F7BF6), c(0x1B57CF), c(0x8791A6), c(0xF07A1F), c(0xB8540A), c(0x147A48), c(0xC42B3C), c(0x1B2A4E));
  private static final Tones night= new Tones(c(0x121829), c(0x0B0F1C), a(0x2F6BDB, 80), a(0x7A4BD8, 45), c(0x1C2438), c(0x263049), a(0xFFFFFF, 26), c(0xEFF3FC), c(0xB4BED3), c(0x9FAAC3), c(0x4C8EFF), c(0x6FA5FF), c(0x6E7892), c(0xFF9A4D), c(0xFFAE70), c(0x3CCB84), c(0xFF6B78), c(0x000000));
  static boolean still;
  static final Color onWarm= c(0x2E1500);
  static Tones t= light;
  static boolean dark;
  private static final Set<String> here= Set.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
  private static final String family= first(Font.SANS_SERIF, "Segoe UI", "SF Pro Text", "Helvetica Neue", "Inter", "Cantarell", "Ubuntu", "Noto Sans", "DejaVu Sans");
  private static final String codes= first(Font.MONOSPACED, "Cascadia Mono", "Consolas", "SF Mono", "Menlo", "Ubuntu Mono", "Noto Sans Mono", "DejaVu Sans Mono");
  static void dark(boolean on){
    dark = on;
    t = on ? night : light;
  }
  private static Color c(int rgb){ return new Color(rgb); }
  static Color a(int rgb, int alpha){ return new Color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha); }
  static Color a(Color c, int alpha){ return a(c.getRGB(), alpha); }
  static Color mix(Color a, Color b, double part){
    return new Color((int)(a.getRed() + (b.getRed() - a.getRed())*part), (int)(a.getGreen() + (b.getGreen() - a.getGreen())*part), (int)(a.getBlue() + (b.getBlue() - a.getBlue())*part), (int)(a.getAlpha() + (b.getAlpha() - a.getAlpha())*part));
  }
  private static String first(String other, String... families){ return Stream.of(families).filter(here::contains).findFirst().orElse(other); }
  static Font font(double size, boolean bold){ return StyleContext.getDefaultStyleContext().getFont(family, bold ? Font.BOLD : Font.PLAIN, 12).deriveFont((float)size); }
  private static final Map<Character.UnicodeScript,String> others= new ConcurrentHashMap<>();
  static Font able(Font f, String s){
    var at= f.canDisplayUpTo(s);
    if (at < 0){ return f; }
    return new Font(others.computeIfAbsent(Character.UnicodeScript.of(s.codePointAt(at)), _ -> other(s)), f.getStyle(), 12).deriveFont(f.getSize2D());
  }
  private static String other(String s){
    return here.stream().filter(n -> new Font(n, Font.PLAIN, 12).canDisplayUpTo(s) < 0).min(Comparator.<String,Boolean>comparing(n -> !n.endsWith(" UI")).thenComparing(n -> n)).orElse(family);
  }
  static Font code(double size){ return StyleContext.getDefaultStyleContext().getFont(codes, Font.PLAIN, 12).deriveFont((float)size); }
  private static final Graphics2D measure= smooth(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics());
  static java.awt.FontMetrics metrics(Font f){ return measure.getFontMetrics(f); }
  static Graphics2D smooth(Graphics g){
    var res= (Graphics2D)g.create();
    res.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    res.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    res.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    res.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    return res;
  }
  static RoundRectangle2D round(double x, double y, double w, double h, double r){ return new RoundRectangle2D.Double(x, y, w, h, 2*r, 2*r); }
  static void shadow(Graphics2D g, double x, double y, double w, double h, double r, int depth, int alpha){
    for (int i= depth; i > 0; i -= 1){
      g.setColor(a(t.shadow(), Math.max(1, alpha*(depth - i + 1)/(depth*depth/2 + 1))));
      g.fill(round(x - i + 1, y - i + 1 + depth/3.0, w + 2*i - 2, h + 2*i - 2, r + i));
    }
  }
  static void card(Graphics2D g, double x, double y, double w, double h, double r, Color fill, int depth){
    if (depth > 0){ shadow(g, x, y, w, h, r, depth, dark ? 120 : 46); }
    g.setColor(fill);
    g.fill(round(x, y, w, h, r));
    outline(g, x, y, w, h, r, t.line(), 1);
  }
  static void outline(Graphics2D g, double x, double y, double w, double h, double r, Color c, double thick){
    g.setStroke(new BasicStroke((float)thick));
    g.setColor(c);
    g.draw(round(x + thick/2, y + thick/2, w - thick, h - thick, r - thick/2));
  }
  static void backdrop(Graphics2D g, int w, int h){
    g.setPaint(new GradientPaint(0, 0, t.top(), 0, h, t.bottom()));
    g.fillRect(0, 0, w, h);
    glow(g, w*0.06, -h*0.05, Math.max(w, h)*0.55, t.glowCold(), w, h);
    glow(g, w*0.98, h*0.02, Math.max(w, h)*0.42, t.glowWarm(), w, h);
    g.setPaint(new GradientPaint(0, 0, t.top(), 0, 110, a(t.top(), 0)));
    g.fillRect(0, 0, w, 110);
  }
  private static void glow(Graphics2D g, double x, double y, double r, Color c, int w, int h){
    g.setPaint(new RadialGradientPaint((float)x, (float)y, (float)r, new float[]{0, 1}, new Color[]{c, a(c, 0)}));
    g.fillRect(0, 0, w, h);
  }
  static BufferedImage printed(Container c){
    var zoom= c.getGraphicsConfiguration().getDefaultTransform().getScaleX();
    return drawn((int)(c.getWidth()*zoom), (int)(c.getHeight()*zoom), g -> {
      g.scale(zoom, zoom);
      c.print(g);
    });
  }
  static BufferedImage drawn(int w, int h, Consumer<Graphics2D> painter){
    var res= new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    var g= res.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    painter.accept(g);
    g.dispose();
    return res;
  }
  static BufferedImage square(int size, Consumer<Graphics2D> painter){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    painter.accept(g);
    g.dispose();
    return res;
  }
  static void text(Graphics2D g, String s, Font f, Color c, double x, double baseline, double width){
    g.setFont(able(f, s));
    g.setColor(c);
    g.drawString(fitted(g, s, width), (float)x, (float)baseline);
  }
  static double right(Graphics2D g, String s, Font f, Color c, double end, double baseline){
    var x= end - g.getFontMetrics(able(f, s)).getStringBounds(s, g).getWidth();
    text(g, s, f, c, x, baseline, 1000);
    return x;
  }
  static void centered(Graphics2D g, String s, Font f, Color c, double x, double baseline, double width){
    g.setFont(able(f, s));
    g.setColor(c);
    var shown= fitted(g, s, width);
    g.drawString(shown, (float)(x + (width - g.getFontMetrics().getStringBounds(shown, g).getWidth())/2), (float)baseline);
  }
  static void middle(Graphics2D g, String s, Font f, Color c, double x, double baseline, double width){
    var m= g.getFontMetrics(able(f, s));
    var kept= s.length();
    var shown= s;
    while (kept > 0 && m.getStringBounds(shown, g).getWidth() > width){
      kept -= 1;
      shown = s.substring(0, kept*2/5)+"\u2026"+s.substring(s.length() - (kept - kept*2/5));
    }
    text(g, shown, f, c, x, baseline, width);
  }
  private static String fitted(Graphics2D g, String s, double width){
    var m= g.getFontMetrics();
    if (m.getStringBounds(s, g).getWidth() <= width){ return s; }
    var end= s.length();
    while (end > 0 && m.getStringBounds(s.substring(0, end)+"\u2026", g).getWidth() > width){ end -= 1; }
    return s.substring(0, end).stripTrailing()+"\u2026";
  }
}

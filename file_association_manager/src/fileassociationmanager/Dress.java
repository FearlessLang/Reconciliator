package fileassociationmanager;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Locale;

enum Dress{
  plain("Plain"), paper("Paper"), label("Label"), tile("Tile"), badge("Badge");
  final String title;
  Dress(String title){ this.title = title; }
  static Color color(String extension){
    var i= Types.kinds.indexOf(Types.kind(extension));
    return Color.getHSBColor((float)((0.58 + i*0.61803)%1), 0.72f, 0.80f);
  }
  Image drawn(Pic picture, String extension, int size){
    if (this == plain){ return picture.at(size); }
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= Look.smooth(res.getGraphics());
    g.scale(size/100.0, size/100.0);
    switch(this){
      case paper -> onPaper(g, picture, size, 25, 32, 50);
      case label -> onLabel(g, picture, extension, size);
      case tile -> onTile(g, picture, extension, size);
      default -> onBadge(g, picture, extension, size);
    }
    g.dispose();
    return res;
  }
  private static void put(Graphics2D g, Pic picture, int size, double x, double y, double side){
    var pixels= Math.max(1, (int)Math.round(side*size/100));
    var h= (Graphics2D)g.create();
    h.setTransform(AffineTransform.getTranslateInstance(Math.round(x*size/100), Math.round(y*size/100)));
    h.drawImage(picture.at(pixels), 0, 0, pixels, pixels, null);
    h.dispose();
  }
  private static void onPaper(Graphics2D g, Pic picture, int size, double x, double y, double side){
    var sheet= new Path2D.Double();
    sheet.moveTo(18, 3);
    sheet.lineTo(64, 3);
    sheet.lineTo(86, 25);
    sheet.lineTo(86, 91);
    sheet.quadTo(86, 96, 81, 96);
    sheet.lineTo(19, 96);
    sheet.quadTo(14, 96, 14, 91);
    sheet.lineTo(14, 8);
    sheet.quadTo(14, 3, 19, 3);
    sheet.closePath();
    var shade= AffineTransform.getTranslateInstance(0, 1.6).createTransformedShape(sheet);
    g.setColor(new Color(20, 30, 60, 60));
    g.setStroke(new BasicStroke(3));
    g.draw(shade);
    g.setPaint(new GradientPaint(0, 0, Color.white, 0, 100, new Color(0xE9EEF8)));
    g.fill(sheet);
    g.setColor(new Color(0x9AA7C2));
    g.setStroke(new BasicStroke(1.6f));
    g.draw(sheet);
    var fold= new Path2D.Double();
    fold.moveTo(64, 3);
    fold.lineTo(64, 20);
    fold.quadTo(64, 25, 69, 25);
    fold.lineTo(86, 25);
    fold.closePath();
    g.setPaint(new GradientPaint(64, 25, new Color(0xC9D3E8), 78, 12, new Color(0xF7F9FD)));
    g.fill(fold);
    g.setColor(new Color(0x9AA7C2));
    g.draw(fold);
    put(g, picture, size, x, y, side);
  }
  private static double light(int part){ return Math.pow(part/255.0, 2.2); }
  private static Color deep(Color c){
    var light= 0.2126*light(c.getRed()) + 0.7152*light(c.getGreen()) + 0.0722*light(c.getBlue());
    return light < 0.27 ? c : deep(Look.mix(c, Color.black, 0.06));
  }
  private static void onLabel(Graphics2D g, Pic picture, String extension, int size){
    if (size < 28){ onPaper(g, picture, size, 21, 28, 58); return; }
    onPaper(g, picture, size, 28, 21, 44);
    var c= deep(color(extension));
    g.setPaint(new GradientPaint(0, 66, Look.mix(c, Color.white, 0.12), 0, 88, Look.mix(c, Color.black, 0.12)));
    g.fill(Look.round(5, 66, 90, 23, 5));
    written(g, extension, 8, 67, 84, 21);
  }
  private static void onTile(Graphics2D g, Pic picture, String extension, int size){
    var c= color(extension);
    g.setColor(new Color(20, 30, 60, 55));
    g.fill(Look.round(5, 7, 90, 90, 22));
    g.setPaint(new GradientPaint(0, 4, Look.mix(c, Color.white, 0.62), 0, 95, Look.mix(c, Color.white, 0.18)));
    g.fill(Look.round(5, 4, 90, 90, 22));
    Look.outline(g, 5, 4, 90, 90, 22, new Color(255, 255, 255, 130), 2);
    put(g, picture, size, 17, 15, 66);
  }
  private static void onBadge(Graphics2D g, Pic picture, String extension, int size){
    put(g, picture, size, 4, 0, 92);
    if (size < 28){ return; }
    var c= deep(color(extension));
    g.setColor(new Color(255, 255, 255, 235));
    g.fill(Look.round(10, 69, 80, 28, 14));
    g.setPaint(new GradientPaint(0, 72, Look.mix(c, Color.white, 0.12), 0, 94, Look.mix(c, Color.black, 0.12)));
    g.fill(Look.round(13, 72, 74, 22, 11));
    written(g, extension, 18, 72, 64, 22);
  }
  private static void written(Graphics2D g, String extension, double x, double y, double w, double h){
    var text= new TextLayout(extension.toUpperCase(Locale.ROOT), Look.font(40, true), g.getFontRenderContext());
    var b= text.getBounds();
    var zoom= Math.min(w/b.getWidth(), h*0.66/b.getHeight());
    var place= AffineTransform.getTranslateInstance(x + w/2, y + h/2);
    place.scale(zoom, zoom);
    place.translate(-b.getCenterX(), -b.getCenterY());
    g.setColor(Color.white);
    g.fill(text.getOutline(place));
  }
}

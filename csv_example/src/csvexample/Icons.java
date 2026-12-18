package csvexample;

import java.awt.Component;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Optional;

import javax.imageio.ImageIO;

import fileassociations.FileAssociations;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

public final class Icons{
  public static Optional<FileAssociations.Svg> svg(Path file){ return loaded(url(file)).map(d -> new FileAssociations.Svg(d.size().width, d.size().height, s -> png(drawn(d, s)))); }
  static Optional<SVGDocument> loaded(URL svg){ return Optional.ofNullable(new SVGLoader().load(svg)); }
  static BufferedImage drawn(SVGDocument document, int size){
    var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    document.render((Component)null, g, new ViewBox(0, 0, size, size));
    g.dispose();
    return image;
  }
  private static URL url(Path file){
    try{ return file.toUri().toURL(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static byte[] png(BufferedImage img){
    var out= new ByteArrayOutputStream();
    try{ ImageIO.write(img, "png", out); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    return out.toByteArray();
  }
}

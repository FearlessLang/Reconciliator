package fileassociationmanager;

import java.awt.image.BufferedImage;
import java.awt.image.AffineTransformOp;
import java.awt.geom.AffineTransform;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.IntStream;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;

final class Photo{
  static Optional<BufferedImage> read(Path file){
    try (var in= ImageIO.createImageInputStream(file.toFile())){
      var readers= ImageIO.getImageReaders(in);
      return readers.hasNext() ? Optional.of(read(readers.next(), in)) : Optional.empty();
    }
    catch (IOException | RuntimeException _){ return Optional.empty(); }
  }
  private static BufferedImage read(ImageReader reader, Object in) throws IOException{
    reader.setInput(in);
    var side= Math.min(reader.getWidth(0), reader.getHeight(0));
    var how= reader.getDefaultReadParam();
    how.setSourceRegion(new java.awt.Rectangle((reader.getWidth(0) - side)/2, (reader.getHeight(0) - side)/2, side, side));
    how.setSourceSubsampling(Math.max(1, side/512), Math.max(1, side/512), 0, 0);
    var res= reader.read(0, how);
    return reader.getFormatName().equals("JPEG") ? rounded(turned(res, turn(reader))) : res;
  }
  private static BufferedImage rounded(BufferedImage image){
    var side= image.getWidth();
    var res= new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
    var g= Look.smooth(res.getGraphics());
    g.fill(Look.round(0, 0, side, side, side*0.14));
    g.setComposite(java.awt.AlphaComposite.SrcIn);
    g.drawImage(image, 0, 0, null);
    g.dispose();
    return res;
  }
  private static int turn(ImageReader reader){
    try{ return turn(reader.getImageMetadata(0)); }
    catch (IOException | RuntimeException _){ return 1; }
  }
  private static int turn(IIOMetadata about){
    var markers= ((IIOMetadataNode)about.getAsTree("javax_imageio_jpeg_image_1.0")).getElementsByTagName("unknown");
    return IntStream.range(0, markers.getLength()).mapToObj(i -> (IIOMetadataNode)markers.item(i)).filter(n -> n.getAttribute("MarkerTag").equals("225")).map(n -> (byte[])n.getUserObject()).filter(b -> b.length > 20 && new String(b, 0, 4, StandardCharsets.US_ASCII).equals("Exif")).findFirst().map(Photo::turn).orElse(1);
  }
  private static int turn(byte[] exif){
    var b= ByteBuffer.wrap(exif, 6, exif.length - 6).slice();
    b.order(b.get(0) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
    var at= b.getInt(4);
    return IntStream.range(0, b.getShort(at)).map(i -> at + 2 + i*12).filter(i -> b.getShort(i) == 0x112).map(i -> b.getShort(i + 8)).findFirst().orElse(1);
  }
  private static BufferedImage turned(BufferedImage image, int turn){
    var side= image.getWidth();
    var how= new AffineTransform();
    if (turn >= 5){ how.quadrantRotate(turn == 6 || turn == 7 ? 1 : 3, side/2.0, side/2.0); }
    if (turn == 3 || turn == 4){ how.quadrantRotate(2, side/2.0, side/2.0); }
    if (turn == 2 || turn == 4 || turn == 5 || turn == 7){
      how.translate(side, 0);
      how.scale(-1, 1);
    }
    var res= new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.drawImage(image, new AffineTransformOp(how, AffineTransformOp.TYPE_NEAREST_NEIGHBOR), 0, 0);
    g.dispose();
    return res;
  }
}

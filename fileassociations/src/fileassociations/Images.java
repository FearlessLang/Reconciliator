package fileassociations;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

final class Images{
  private static final List<Map.Entry<String,Integer>> icnsTypes= List.of(Map.entry("icp4", 16), Map.entry("icp5", 32), Map.entry("icp6", 64), Map.entry("ic07", 128), Map.entry("ic08", 256),
    Map.entry("ic09", 512), Map.entry("ic10", 1024), Map.entry("ic11", 32), Map.entry("ic12", 64), Map.entry("ic13", 256), Map.entry("ic14", 512));
  static Optional<String> wrong(FileAssociations fa, Path picture){
    if (!Files.isRegularFile(picture)){ return Optional.of("is not a file"); }
    if (!Files.isReadable(picture)){ return Optional.of("can not be read"); }
    if (isSvg(picture)){ return fa.svg().apply(picture).map(Images::notSquare).orElse(Optional.of("is an SVG file that can not be read")); }
    if (!Util.lower(picture.getFileName().toString()).endsWith(".png")){ return Optional.of("is neither an SVG file nor a PNG file"); }
    var image= read(picture);
    if (image.isEmpty()){ return Optional.of("is a PNG file that can not be read"); }
    var w= image.get().getWidth();
    var h= image.get().getHeight();
    if (w != h){ return Optional.of("is a PNG image of "+w+"x"+h+" pixels, and a picture must be square"); }
    return Optional.empty();
  }
  private static Optional<String> notSquare(FileAssociations.Svg s){ return Optional.of("is an SVG picture of "+s.width()+"x"+s.height()+", and a picture must be square").filter(_ -> s.width() != s.height()); }
  static Optional<List<byte[]>> pngs(FileAssociations fa, Path picture, List<Integer> sizes){
    if (wrong(fa, picture).isPresent()){ return Optional.empty(); }
    if (!isSvg(picture)){ return read(picture).map(i -> sizes.stream().map(s -> png(scaled(i, s))).toList()); }
    return fa.svg().apply(picture).map(svg -> sizes.stream().map(s -> svg.png().apply(s)).toList());
  }
  static Optional<byte[]> ico(FileAssociations fa, Path picture){
    var sizes= List.of(16, 20, 24, 32, 40, 48, 64, 256);
    var pngs= pngs(fa, picture, sizes);
    if (pngs.isEmpty()){ return Optional.empty(); }
    var header= ByteBuffer.allocate(6 + 16*sizes.size()).order(ByteOrder.LITTLE_ENDIAN).putShort((short)0).putShort((short)1).putShort((short)sizes.size());
    var offset= header.capacity();
    for (var i= 0; i < sizes.size(); i += 1){
      var png= pngs.get().get(i);
      header.put((byte)sizes.get(i).intValue()).put((byte)sizes.get(i).intValue()).put((byte)0).put((byte)0).putShort((short)1).putShort((short)32).putInt(png.length).putInt(offset);
      offset += png.length;
    }
    var out= new ByteArrayOutputStream();
    out.writeBytes(header.array());
    pngs.get().forEach(out::writeBytes);
    return Optional.of(out.toByteArray());
  }
  static Optional<byte[]> icns(FileAssociations fa, Path picture){
    var sizes= icnsTypes.stream().map(Map.Entry::getValue).distinct().toList();
    var pngs= pngs(fa, picture, sizes);
    if (pngs.isEmpty()){ return Optional.empty(); }
    var out= new ByteArrayOutputStream();
    for (var t : icnsTypes){
      var png= pngs.get().get(sizes.indexOf(t.getValue()));
      out.writeBytes(ByteBuffer.allocate(8).put(t.getKey().getBytes(StandardCharsets.US_ASCII)).putInt(8 + png.length).array());
      out.writeBytes(png);
    }
    var body= out.toByteArray();
    return Optional.of(ByteBuffer.allocate(8 + body.length).put("icns".getBytes(StandardCharsets.US_ASCII)).putInt(8 + body.length).put(body).array());
  }
  private static boolean isSvg(Path picture){ return Util.lower(picture.getFileName().toString()).endsWith(".svg"); }
  private static Optional<BufferedImage> read(Path picture){
    try (var in= Files.newInputStream(picture)){ return Optional.ofNullable(ImageIO.read(in)); }
    catch (IOException _){ return Optional.empty(); }
  }
  private static BufferedImage scaled(BufferedImage img, int size){
    var res= img;
    while (res.getWidth() > 2*size){ res = draw(res, res.getWidth() / 2); }
    return draw(res, size);
  }
  private static BufferedImage draw(BufferedImage img, int size){
    var res= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
    var g= res.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(img, 0, 0, size, size, null);
    g.dispose();
    return res;
  }
  private static byte[] png(BufferedImage img){
    var out= new ByteArrayOutputStream();
    var written= Util.of(() -> ImageIO.write(img, "png", out));
    assert written;
    return out.toByteArray();
  }
}

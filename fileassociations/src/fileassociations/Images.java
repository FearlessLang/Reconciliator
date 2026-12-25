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
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import fileassociations.FileAssociations.Wrong;

final class Images{
  private static final List<Map.Entry<String,Integer>> icnsTypes= List.of(Map.entry("icp4", 16), Map.entry("icp5", 32), Map.entry("icp6", 64), Map.entry("ic07", 128), Map.entry("ic08", 256),
    Map.entry("ic09", 512), Map.entry("ic10", 1024), Map.entry("ic11", 32), Map.entry("ic12", 64), Map.entry("ic13", 256), Map.entry("ic14", 512));
  static Optional<Wrong> wrong(FileAssociations fa, Path picture){
    if (!Files.isRegularFile(picture)){ return Optional.of(Wrong.missing); }
    if (!Files.isReadable(picture)){ return Optional.of(Wrong.unreadable); }
    if (isPng(picture)){ return read(picture).map(i -> i.getWidth() == i.getHeight()).map(Images::square).orElse(Optional.of(Wrong.undecodable)); }
    var named= Util.lower(picture.getFileName().toString()).endsWith(".svg");
    return fa.svg().apply(picture).filter(s -> s.width() > 0).map(s -> s.width() == s.height()).map(Images::square).orElse(Optional.of(named ? Wrong.undecodable : Wrong.neitherSvgNorPng));
  }
  private static Optional<Wrong> square(boolean square){ return square ? Optional.empty() : Optional.of(Wrong.notSquare); }
  static Optional<List<byte[]>> pngs(FileAssociations fa, Path picture, List<Integer> sizes){
    if (wrong(fa, picture).isPresent()){ return Optional.empty(); }
    if (isPng(picture)){ return read(picture).map(i -> sizes.stream().map(s -> png(scaled(i, s))).toList()); }
    return fa.svg().apply(picture).map(svg -> sizes.stream().map(s -> svg.png().apply(s)).toList());
  }
  static Optional<byte[]> ico(FileAssociations fa, Path picture){
    var sizes= List.of(16, 20, 24, 28, 32, 36, 40, 48, 56, 60, 64, 72, 80, 84, 96, 108, 112, 120, 128, 144, 160, 168, 192, 216, 240, 256);
    var pngs= pngs(fa, picture, sizes);
    if (pngs.isEmpty()){ return Optional.empty(); }
    var header= ByteBuffer.allocate(6 + 16*sizes.size()).order(ByteOrder.LITTLE_ENDIAN).putShort((short)0).putShort((short)1).putShort((short)sizes.size());
    var offset= header.capacity();
    for (var i= 0; i < sizes.size(); i += 1){
      var png= pngs.get().get(i);
      header.put((byte)sizes.get(i).intValue()).put((byte)sizes.get(i).intValue()).put((byte)0).put((byte)0).putShort((short)1).putShort((short)32).putInt(png.length).putInt(offset);
      offset += png.length;
    }
    return Optional.of(Util.joined(Util.push(List.of(header.array()), pngs.get())));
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
  private static boolean isPng(Path picture){ return Arrays.equals(Arrays.copyOf(Util.content(picture), 8), HexFormat.of().parseHex("89504e470d0a1a0a")); }
  private static Optional<BufferedImage> read(Path picture){
    var png= ImageIO.getImageReadersByFormatName("png").next();
    try (var in= Files.newInputStream(picture); var s= new MemoryCacheImageInputStream(in)){ png.setInput(s); return Optional.of(colored(png.read(0))); }
    catch (IOException | IllegalArgumentException _){ return Optional.empty(); }
  }
  private static BufferedImage colored(BufferedImage img){
    var raster= img.getRaster();
    if (raster.getNumBands() != 2){ return img; }
    var shift= raster.getSampleModel().getSampleSize(0) - 8;
    var res= new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
    for (var y= 0; y < img.getHeight(); y += 1){
      for (var x= 0; x < img.getWidth(); x += 1){ res.setRGB(x, y, raster.getSample(x, y, 1) >> shift << 24 | (raster.getSample(x, y, 0) >> shift)*0x010101); }
    }
    return res;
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
    Util.ofV(() -> { try (var s= new MemoryCacheImageOutputStream(out)){ var written= ImageIO.write(img, "png", s); assert written; } });
    return out.toByteArray();
  }
}

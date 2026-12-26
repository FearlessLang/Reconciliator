package fileassociations;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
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
import java.util.function.Function;
import java.util.function.IntFunction;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import fileassociations.FileAssociations.Svg;
import fileassociations.FileAssociations.Wrong;

final class Images{
  static IntFunction<byte[]> drawn(Function<Path,Optional<Svg>> svg, Path picture, Function<Wrong,RuntimeException> wrong){
    if (!Files.isRegularFile(picture)){ throw wrong.apply(Wrong.missing); }
    if (!Files.isReadable(picture)){ throw wrong.apply(Wrong.unreadable); }
    var bytes= Util.content(picture);
    if (Arrays.equals(Arrays.copyOf(bytes, 8), HexFormat.of().parseHex("89504e470d0a1a0a"))){
      var img= read(bytes).orElseThrow(() -> wrong.apply(Wrong.undecodable));
      if (img.getWidth() != img.getHeight()){ throw wrong.apply(Wrong.notSquare); }
      return size -> png(scaled(img, size));
    }
    var named= Util.lower(picture.getFileName().toString()).endsWith(".svg");
    var res= svg.apply(picture).filter(s -> s.width() > 0).orElseThrow(() -> wrong.apply(named ? Wrong.undecodable : Wrong.neitherSvgNorPng));
    if (res.width() != res.height()){ throw wrong.apply(Wrong.notSquare); }
    return res.png();
  }
  static byte[] ico(IntFunction<byte[]> drawn){
    var sizes= List.of(16, 20, 24, 28, 32, 36, 40, 48, 56, 60, 64, 72, 80, 84, 96, 108, 112, 120, 128, 144, 160, 168, 192, 216, 240, 256);
    var pngs= sizes.stream().map(drawn::apply).toList();
    var header= ByteBuffer.allocate(6 + 16*sizes.size()).order(ByteOrder.LITTLE_ENDIAN).putShort((short)0).putShort((short)1).putShort((short)sizes.size());
    var offset= header.capacity();
    for (var i= 0; i < sizes.size(); i += 1){
      var png= pngs.get(i);
      header.put((byte)sizes.get(i).intValue()).put((byte)sizes.get(i).intValue()).put((byte)0).put((byte)0).putShort((short)1).putShort((short)32).putInt(png.length).putInt(offset);
      offset += png.length;
    }
    return Util.joined(Util.push(List.of(header.array()), pngs));
  }
  static byte[] icns(IntFunction<byte[]> drawn){
    var kinds= List.of(Map.entry("ic07", 128), Map.entry("ic08", 256), Map.entry("ic09", 512), Map.entry("ic10", 1024), Map.entry("ic11", 32), Map.entry("ic12", 64), Map.entry("ic13", 256), Map.entry("ic14", 512));
    return element("icns", Util.joined(kinds.stream().map(k -> element(k.getKey(), drawn.apply(k.getValue()))).toList()));
  }
  private static byte[] element(String type, byte[] content){ return ByteBuffer.allocate(8 + content.length).put(Util.utf8(type)).putInt(8 + content.length).put(content).array(); }
  private static Optional<BufferedImage> read(byte[] bytes){
    var png= ImageIO.getImageReadersByFormatName("png").next();
    try (var s= new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){ png.setInput(s); return Optional.of(colored(png.read(0), bytes)); }
    catch (IOException | IllegalArgumentException _){ return Optional.empty(); }
  }
  private static BufferedImage colored(BufferedImage img, byte[] png){
    var raster= img.getRaster();
    if (raster.getNumBands() != 2){ return img; }
    var shift= raster.getSampleModel().getSampleSize(0) - 8;
    var clear= png[24] < 8 ? png[new String(png, StandardCharsets.ISO_8859_1).indexOf("\0\0\0\2tRNS") + 9] * 255 / ((1 << png[24]) - 1) : -1;
    var res= new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
    for (var y= 0; y < img.getHeight(); y += 1){
      for (var x= 0; x < img.getWidth(); x += 1){
        var gray= raster.getSample(x, y, 0) >> shift;
        res.setRGB(x, y, (gray == clear ? 0 : raster.getSample(x, y, 1) >> shift) << 24 | gray*0x010101);
      }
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

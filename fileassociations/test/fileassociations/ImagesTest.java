package fileassociations;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.condition.OS.MAC;

import java.awt.Color;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.io.TempDir;

final class ImagesTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  @Test void aPngPictureIsScaledToEachSize(){
    var picture= rig.picture(0xff0000);
    for (var size : List.of(16, 256)){
      var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(Rig.drawn(picture).apply(size))));
      assertEquals(List.of(size, size, Color.red.getRGB()), List.of(png.getWidth(), png.getHeight(), png.getRGB(size / 2, size / 2)));
    }
  }
  @Test void makingAnIconTwiceGivesTheSameBytes(){
    var picture= rig.picture(0x00ff00);
    assertArrayEquals(Rig.drawn(picture).apply(48), Rig.drawn(picture).apply(48));
    assertArrayEquals(Images.icns(Rig.drawn(picture)), Images.icns(Rig.drawn(picture)));
    assertArrayEquals(Images.ico(Rig.drawn(picture)), Images.ico(Rig.drawn(picture)));
  }
  @Test void anSvgPictureIsDrawnByTheLambdaOfTheCaller(){
    var asked= new ArrayList<String>();
    Function<Path,Optional<FileAssociations.Svg>> svg= p -> Optional.of(new FileAssociations.Svg(1, 1, s -> { asked.add("svg "+p.getFileName()+" "+s); return new byte[]{1}; }));
    assertArrayEquals(new byte[]{1}, Images.drawn(svg, rig.svg(0x0000ff), _ -> new IllegalStateException()).apply(22));
    assertEquals(List.of("svg ff.svg 22"), asked);
  }
  @Test void anIcoHoldsOnePngForEachSizeOfWindows(){
    var b= ByteBuffer.wrap(Images.ico(Rig.drawn(rig.picture(0x123456)))).order(java.nio.ByteOrder.LITTLE_ENDIAN);
    assertEquals(List.of(0, 1, 26), List.of((int)b.getShort(0), (int)b.getShort(2), (int)b.getShort(4)));
    var sizes= new ArrayList<Integer>();
    for (var i= 0; i < 26; i += 1){
      var e= 6 + 16*i;
      sizes.add(Byte.toUnsignedInt(b.get(e)));
      assertEquals(List.of((int)b.get(e), 1, 32), List.of((int)b.get(e + 1), (int)b.getShort(e + 4), (int)b.getShort(e + 6)));
      var png= new byte[b.getInt(e + 8)];
      b.get(b.getInt(e + 12), png);
      assertEquals(sizes.getLast() == 0 ? 256 : sizes.getLast(), Util.of(() -> javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png))).getWidth());
    }
    assertEquals(List.of(16, 20, 24, 28, 32, 36, 40, 48, 56, 60, 64, 72, 80, 84, 96, 108, 112, 120, 128, 144, 160, 168, 192, 216, 240, 0), sizes);
  }
  @Test void anIcnsHoldsOnePngForEachTypeOfIcon(){
    var b= ByteBuffer.wrap(Images.icns(Rig.drawn(rig.picture(0x123456))));
    assertEquals("icns", type(b, 0));
    assertEquals(b.capacity(), b.getInt(4));
    var at= 8;
    var found= new ArrayList<String>();
    while (at < b.capacity()){
      var from= at;
      var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(b.array(), from + 8, b.getInt(from + 4) - 8)));
      found.add(type(b, from)+" "+png.getWidth());
      at += b.getInt(at + 4);
    }
    assertEquals(List.of("ic07 128", "ic08 256", "ic09 512", "ic10 1024", "ic11 32", "ic12 64", "ic13 256", "ic14 512"), found);
  }
  @EnabledOnOs(MAC) @Test void onMacOsEachPictureThatMacOsFindsInAnIcnsIsThePicture(){
    Util.write(tmp.resolve("one.icns"), Images.icns(Rig.drawn(rig.picture(0x123456))));
    Util.req(List.of("/usr/bin/iconutil", "-c", "iconset", "-o", tmp.resolve("one.iconset").toString(), tmp.resolve("one.icns").toString()));
    var found= Util.entries(tmp.resolve("one.iconset"));
    assertEquals(8, found.size());
    for (var p : found){
      var png= Util.of(() -> ImageIO.read(p.toFile()));
      assertEquals(0xff123456, png.getRGB(png.getWidth() / 2, png.getHeight() / 2), p.toString());
    }
  }
  private static String type(ByteBuffer b, int at){ return new String(b.array(), at, 4, StandardCharsets.US_ASCII); }
  @Test void aGrayPngWithTransparencyKeepsItsGray(){
    for (var type : List.of(DataBuffer.TYPE_BYTE, DataBuffer.TYPE_USHORT)){
      var model= new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_GRAY), true, false, Transparency.TRANSLUCENT, type);
      var raster= model.createCompatibleWritableRaster(64, 64);
      var shift= DataBuffer.getDataTypeSize(type) - 8;
      for (var i= 0; i < 64 * 64; i += 1){ raster.setPixel(i % 64, i / 64, new int[]{0x33 << shift, 0xff << shift}); }
      var picture= rig.root.resolve("gray.png");
      var out= new ByteArrayOutputStream();
      Util.ofV(() -> ImageIO.write(new BufferedImage(model, raster, false, null), "png", out));
      Util.write(picture, out.toByteArray());
      var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(Rig.drawn(picture).apply(16))));
      assertEquals(0xff333333, png.getRGB(8, 8));
    }
  }
  private static byte[] chunk(String type, byte[] content){
    var res= ByteBuffer.allocate(12 + content.length).putInt(content.length).put(Util.utf8(type)).put(content);
    var crc= new CRC32();
    crc.update(res.array(), 4, 4 + content.length);
    return res.putInt((int)crc.getValue()).array();
  }
  private static byte[] grayPng(int depth, byte[] row, byte[] clear){
    var rows= new ByteArrayOutputStream();
    Util.ofV(() -> { try (var out= new DeflaterOutputStream(rows)){ for (var i= 0; i < 16; i += 1){ out.write(0); out.write(row); } } });
    var header= ByteBuffer.allocate(13).putInt(16).putInt(16).put((byte)depth).array();
    return Util.joined(List.of(Arrays.copyOf(Rig.png(0, 1), 8), chunk("IHDR", header), chunk("tRNS", clear), chunk("IDAT", rows.toByteArray()), chunk("IEND", new byte[0])));
  }
  @Test void aGrayPngWithATransparentGrayKeepsItsTransparency(){
    for (var depth : List.of(1, 2, 4, 8, 16)){
      var row= new byte[2*depth];
      Arrays.fill(row, depth, 2*depth, (byte)0xff);
      var clear= ByteBuffer.allocate(2).putShort((short)((1 << depth) - 1)).array();
      for (var white : List.of(true, false)){
        var picture= rig.root.resolve("gray.png");
        Util.write(picture, grayPng(depth, row, white ? clear : new byte[2]));
        var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(Rig.drawn(picture).apply(16))));
        assertEquals(white ? List.of(0xff000000, 0) : List.of(0, 0xffffffff), List.of(png.getRGB(3, 8), png.getRGB(12, 8)), depth+" "+white);
      }
    }
  }
  @Test void aPngThatDeclaresAnEnormousSizeIsUndecodable(){
    var picture= rig.root.resolve("enormous.png");
    var bytes= Rig.png(0xff0000, 64);
    bytes[16] = 1;
    Util.write(picture, bytes);
    assertEquals("undecodable", wrong(picture));
  }
  private static String wrong(Path picture){ return assertThrows(IllegalStateException.class, () -> Rig.drawn(picture)).getMessage(); }
  @Test void whatIsWrongWithAPicture(){
    var wide= tmp.resolve("wide.png");
    Util.ofV(() -> ImageIO.write(new BufferedImage(4, 3, BufferedImage.TYPE_INT_ARGB), "png", wide.toFile()));
    assertEquals("notSquare", wrong(wide));
    assertEquals("missing", wrong(tmp));
    Rig.drawn(rig.svg(1));
    Rig.drawn(rig.picture(1));
    var truncated= tmp.resolve("truncated.png");
    Util.write(truncated, Arrays.copyOf(Rig.png(1, 64), 60));
    assertEquals("undecodable", wrong(truncated));
    var named= tmp.resolve("named.jpg");
    Util.write(named, Rig.png(1, 64));
    Rig.drawn(named);
    var gif= tmp.resolve("gif.png");
    Util.ofV(() -> ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB), "gif", gif.toFile()));
    assertEquals("neitherSvgNorPng", wrong(gif));
  }
  @Test void anSvgPictureWithNoSizeIsUndecodable(){
    var picture= rig.svg(1);
    for (var size : List.of(Double.NaN, 0.0, -1.0)){
      var svg= new FileAssociations.Svg(size, size, _ -> new byte[0]);
      assertEquals("undecodable", assertThrows(IllegalStateException.class, () -> Images.drawn(_ -> Optional.of(svg), picture, w -> new IllegalStateException(w.name()))).getMessage());
    }
  }
  @Test void aPictureInTheFormatPngIsMadeIntoAnIconWhateverItsName(){
    var picture= tmp.resolve("logo");
    Util.write(picture, Rig.png(0xff0000, 64));
    Rig.drawn(picture);
    assertArrayEquals(Rig.drawn(rig.picture(0xff0000)).apply(16), Rig.drawn(picture).apply(16));
  }
  @Test void aPictureInTheFormatSvgIsMadeIntoAnIconWhateverItsName(){
    var picture= tmp.resolve("logo");
    Util.write(picture, Util.content(rig.svg(0xff0000)));
    Rig.drawn(picture);
    assertArrayEquals(Rig.drawn(rig.svg(0xff0000)).apply(16), Rig.drawn(picture).apply(16));
  }
  @Test void makingAnIconWritesNoFile() throws Exception{
    var picture= rig.picture(0x0000ff);
    var cache= Files.createDirectory(tmp.resolve("cache"));
    ImageIO.setCacheDirectory(cache.toFile());
    try (var watch= cache.getFileSystem().newWatchService()){
      cache.register(watch, StandardWatchEventKinds.ENTRY_CREATE);
      Rig.drawn(picture).apply(16);
      assertNull(watch.poll(1, TimeUnit.SECONDS));
    }
    finally{ ImageIO.setCacheDirectory(null); }
  }
  @Test void aLargePictureIsHalvedUntilItIsSmall(){
    var stripes= new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
    for (var x= 0; x < 512; x += 1){
      for (var y= 0; y < 512; y += 1){ stripes.setRGB(x, y, x % 4 == 0 ? 0xffffffff : 0xff000000); }
    }
    var picture= tmp.resolve("stripes.png");
    Util.ofV(() -> ImageIO.write(stripes, "png", picture.toFile()));
    var png= Util.of(() -> ImageIO.read(new ByteArrayInputStream(Rig.drawn(picture).apply(16))));
    assertEquals(64, png.getRGB(8, 8) & 0xff, 8);
  }
}

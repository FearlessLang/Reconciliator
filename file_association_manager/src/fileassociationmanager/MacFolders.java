package fileassociationmanager;

import java.awt.Rectangle;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

final class MacFolders{
  private static final String pictures= Stream.of("backgroundColorRed 1", "backgroundColorGreen 1", "backgroundColorBlue 1", "backgroundType 0", "gridOffsetX 0", "gridOffsetY 0", "gridSpacing 54", "iconSize 96", "scrollPositionX 0", "scrollPositionY 0", "textSize 12", "viewOptionsVersion 1").map(t -> t.split(" ")).map(t -> "<key>"+t[0]+"</key><real>"+t[1]+"</real>").reduce("<key>arrangeBy</key><string>name</string><key>labelOnBottom</key><true/><key>showIconPreview</key><false/><key>showItemInfo</key><false/>", String::concat);
  private static final String bare= Stream.of("ContainerShowSidebar", "ShowSidebar", "ShowStatusBar", "ShowTabView", "ShowToolbar").map(k -> "<key>"+k+"</key><false/>").reduce("", String::concat);
  static void write(Path parent, Map<String,Rectangle> places){
    var records= new TreeMap<>(places).entrySet().stream().flatMap(e -> records(e.getKey(), e.getValue())).toList();
    var all= ByteBuffer.allocate(4 + 8192).putInt(1).put(ascii("Bud1")).putInt(2048).putInt(2048).putInt(2048);
    all.position(4 + 32).putInt(2).putInt(0).putInt(records.size()).putInt(1).putInt(4096);
    all.position(4 + 2048).putInt(3).putInt(0).putInt(2048 | 11).putInt(32 | 5).putInt(4096 | 12);
    all.position(4 + 2048 + 8 + 1024).putInt(1).put((byte)4).put(ascii("DSDB")).putInt(1);
    for (int i= 0; i < 32; i += 1){
      var isFree= i >= 6 && i <= 10 || i >= 13 && i <= 30;
      all.putInt(isFree ? 1 : 0);
      if (isFree){ all.putInt(1 << i); }
    }
    all.position(4 + 4096).putInt(0).putInt(records.size());
    records.forEach(all::put);
    try{ Files.write(parent.resolve(".DS_Store"), all.array()); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  private static Stream<byte[]> records(String name, Rectangle at){
    return Stream.of(
      record(name, "bwspblob", list(bare+"<key>WindowBounds</key><string>{{"+at.x+", "+at.y+"}, {"+at.width+", "+at.height+"}}</string>")),
      record(name, "icvpblob", list(pictures)),
      record(name, "vSrnlong", new byte[]{0, 0, 0, 1}),
      record(name, "vstltype", ascii("icnv")));
  }
  private static byte[] ascii(String text){ return text.getBytes(StandardCharsets.US_ASCII); }
  private static byte[] record(String name, String kind, byte[] data){ return ByteBuffer.allocate(12 + 2*name.length() + data.length).putInt(name.length()).put(name.getBytes(StandardCharsets.UTF_16BE)).put(ascii(kind)).put(data).array(); }
  private static byte[] list(String inside){
    var bytes= ascii("<?xml version=\"1.0\" encoding=\"UTF-8\"?><plist version=\"1.0\"><dict>"+inside+"</dict></plist>");
    return ByteBuffer.allocate(4 + bytes.length).putInt(bytes.length).put(bytes).array();
  }
}

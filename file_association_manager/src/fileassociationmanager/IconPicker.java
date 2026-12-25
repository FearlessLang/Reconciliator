package fileassociationmanager;

import java.awt.Graphics2D;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.swing.JFrame;
import javax.swing.JPanel;

final class IconPicker{
  static final List<String> groups= Stream.concat(Stream.of("suggested", "all"), Picture.all.stream().map(Picture::group).distinct().filter(g -> !g.equals("fearless"))).toList();
  private static final List<String> faces= List.of("symbol/sparkles", "symbol/star", "animal/cat", "device/laptop", "document/book", "fantasy/dragon", "food/pizza", "game/gamepad", "nature/rainbow", "object/teddy_bear", "person/princess", "place/castle", "sign/stop_usa", "sport/basketball", "street/traffic_light", "symbol/heart", "vehicle/rocket");
  static String face(String group){ return faces.get(groups.indexOf(group)); }
  static String named(String group){ return List.of("What fits best", "A wild mix", "Animals", "Devices", "Documents", "Fantasy", "Food", "Games", "Nature", "Things", "People", "Places", "Signs", "Sports", "Streets", "Symbols", "Vehicles").get(groups.indexOf(group)); }
  static List<Picture> of(String group, String extension){
    return group.equals("all") ? Picture.all : group.equals("suggested") ? Picture.suggested(extension, 60) : Picture.all.stream().filter(p -> p.group().equals(group)).toList();
  }
  private final JFrame frame;
  private final Consumer<Path> done;
  private final String extension;
  private final Listed<Picture> grid= new Listed<Picture>(96, 104, true, false, IconPicker::cell).filled(92);
  private final Listed<String> menu= new Listed<>(0, 40, false, false, IconPicker::group);
  private final Ui.Field search= new Ui.Field("", "Search "+Picture.all.size()+" pictures: cat, music, rocket ...", Pic.of("symbol/search"), _ -> refresh());
  private String chosen= "suggested";
  IconPicker(JFrame frame, String extension, Consumer<Path> done){
    this.frame = frame;
    this.extension = extension;
    this.done = done;
    grid.onOpen(p -> done.accept(p.file()), 1);
    menu.show(groups);
    menu.setSelectedIndex(0);
    menu.onChoice(l -> {
      if (l.isEmpty()){ return; }
      chosen = l.getFirst();
      search.setText("");
      refresh();
    });
    refresh();
  }
  JPanel view(Runnable cancel){
    var file= new Ui.Btn("Use a picture of mine", Pic.of("document/folder_open"), Ui.Kind.soft, () -> Desk.here.chosenPicture(frame).ifPresent(done));
    var top= Flex.row(12, Flex.grow(search), file, new Ui.Btn("Cancel", null, Ui.Kind.ghost, cancel));
    var body= Flex.row(16, Flex.tall(Flex.sized(Ui.scroll(menu), 170, 10)), Flex.tall(Flex.grow(Flex.sized(Ui.scroll(grid), 10, 10))));
    return Flex.padded(Flex.col(14, Ui.label("Choose a picture", 20, true, Look.t.ink()), top, Flex.grow(body)), 22, 24, 20, 24);
  }
  private void refresh(){
    var text= search.getText().strip();
    grid.show(!text.isEmpty() ? Picture.searched(text) : of(chosen, extension));
    grid.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
  }
  private static void cell(Graphics2D g, Picture p, Listed.Cell c){
    if (c.hot() || c.chosen()){
      g.setColor(Look.a(Look.t.accent(), c.chosen() ? 60 : 32));
      g.fill(Look.round(4, 2, c.w() - 8, c.h() - 4, 12));
    }
    var size= c.hot() ? 64 : 56;
    p.pic().paint(g, c.where(), (c.w() - size)/2, 8 + (56 - size)/2.0, size);
    Look.centered(g, p.title(), Look.font(12, false), Look.t.soft(), 6, c.h() - 14, c.w() - 12);
  }
  private static void group(Graphics2D g, String name, Listed.Cell c){
    if (c.hot() || c.chosen()){
      g.setColor(Look.a(Look.t.accent(), c.chosen() ? 46 : 22));
      g.fill(Look.round(2, 2, c.w() - 6, c.h() - 4, 10));
    }
    Pic.of(face(name)).paint(g, c.where(), 10, 8, 24);
    Look.text(g, named(name), Look.font(13, c.chosen()), Look.t.ink(), 44, 25, c.w() - 50);
  }
}

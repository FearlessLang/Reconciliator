package fileassociationmanager;

import java.awt.Graphics2D;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.JPanel;

final class IconPicker{
  private static final List<List<String>> table= Stream.of(
    "suggested|Best fit|symbol/sparkles",
    "all|A wild mix|symbol/star animal/penguin_little_blue vehicle/rocket food/cupcake",
    "animal|Animals|animal/cat animal/dog animal/rabbit animal/owl",
    "device|Devices|device/laptop device/camera device/robot device/headphones",
    "document|Documents|document/book document/notepad document/folder document/newspaper",
    "fantasy|Fantasy|fantasy/dragon fantasy/unicorn fantasy/ghost fantasy/mermaid",
    "food|Food|food/pizza food/cupcake food/apple food/burger",
    "game|Games|game/gamepad game/dice game/chess_knight game/puzzle_piece",
    "nature|Nature|nature/rainbow nature/sun nature/flower nature/snowflake",
    "object|Things|object/teddy_bear object/guitar object/gift object/crown",
    "person|People|person/princess person/astronaut person/knight person/viking",
    "place|Places|place/castle place/treehouse place/lighthouse place/igloo",
    "sign|Signs|sign/stop_usa sign/kangaroo_australia sign/panda_china sign/train_germany",
    "sport|Sports|sport/basketball sport/baseball sport/bowling sport/ice_skate",
    "street|Streets|street/traffic_light street/traffic_cone street/mailbox street/bus_stop",
    "symbol|Symbols|symbol/heart symbol/lightning symbol/globe symbol/lock",
    "vehicle|Vehicles|vehicle/rocket vehicle/car vehicle/train vehicle/airplane").map(l -> List.of(l.split("[|]"))).toList();
  static final List<String> groups= table.stream().map(List::getFirst).toList();
  static List<String> faces(String group){ return List.of(table.get(groups.indexOf(group)).get(2).split(" ")); }
  static String named(String group){ return table.get(groups.indexOf(group)).get(1); }
  private static final Map<String,List<Picture>> sets= groups.stream().collect(Collectors.toMap(g -> g, IconPicker::set));
  private static List<Picture> set(String group){
    var res= new ArrayList<>(Picture.all.stream().filter(p -> group.equals("all") || p.group().equals(group)).toList());
    Collections.shuffle(res, new Random(1));
    var seen= new HashMap<String,Integer>();
    var turn= res.stream().collect(Collectors.toMap(Picture::name, p -> seen.merge(p.own().get(p.own().size() == 1 ? 0 : 1), 1, Integer::sum)));
    return Stream.concat(faces(group).stream().map(Picture::named), res.stream().sorted(Comparator.comparingInt(p -> turn.get(p.name())))).distinct().toList();
  }
  static List<Picture> of(String group, String extension){ return group.equals("suggested") ? Picture.suggested(extension, 60) : sets.get(group); }
  private final Consumer<Path> done;
  private final String extension;
  private final Listed<Picture> grid= new Listed<Picture>(96, 104, true, false, IconPicker::cell).filled(92);
  private final Listed<String> menu= new Listed<>(0, 40, false, false, IconPicker::group);
  private final Ui.Field search= new Ui.Field("", "Search "+Picture.all.size()+" pictures: cat, music, rocket ...", Pic.of("symbol/search"), _ -> refresh());
  static final String nothing= "No picture has this name\nTry cat, music or rocket.";
  private String chosen= "suggested";
  IconPicker(String extension, Consumer<Path> done){
    this.extension = extension;
    this.done = done;
    grid.blank("symbol/search", nothing);
    grid.onOpen(p -> done.accept(p.file()), 1);
    search.addActionListener(_ -> grid.items().stream().limit(search.getText().isBlank() ? 0 : 1).forEach(p -> done.accept(p.file())));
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
    var file= new Ui.Btn("Use a picture of mine", Pic.of("document/folder_open"), Ui.Kind.soft, () -> Desk.here.chosenPicture().ifPresent(done));
    var top= Flex.row(12, Flex.grow(search), file, new Ui.Btn("Cancel", null, Ui.Kind.ghost, cancel));
    var body= Flex.row(16, Flex.tall(Flex.sized(Ui.scroll(menu), 170, 10)), Flex.tall(Flex.grow(Flex.sized(Ui.scroll(grid), 10, 10))));
    return Flex.padded(Flex.col(14, Ui.label("Choose a picture", 20, true, Look.t.ink()), top, Flex.grow(body)), 22, 24, 20, 24);
  }
  private void refresh(){
    var text= search.getText().strip();
    if (!text.isEmpty()){ menu.clearSelection(); }
    else if (menu.isSelectionEmpty()){ menu.setSelectedIndex(groups.indexOf(chosen)); }
    grid.show(!text.isEmpty() ? Picture.searched(text) : of(chosen, extension));
    grid.top();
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
    Expert.marked(g, c);
    Pic.of(faces(name).getFirst()).paint(g, c.where(), 10, 8, 24);
    Look.text(g, named(name), Look.font(13, c.chosen()), Look.t.ink(), 44, 25, c.w() - 50);
  }
}

package fileassociationmanager;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import fileassociationmanager.Program.Clue;

final class Ranking{
  private static final Map<Clue,Integer> weights= Map.of(Clue.menu, 10, Clue.store, 8, Clue.declared, 4, Clue.installed, 4, Clue.running, 3, Clue.used, 3, Clue.folder, 2, Clue.opensFiles, 1);
  static int fit(Program p, String extension){
    var kind= Types.kind(extension);
    var known= Types.programs(extension).stream().anyMatch(n -> isNamed(Types.base(p.path()), n)) ? 50 : 0;
    var own= p.claims().contains(extension) ? 60 : 0;
    var similar= kind == Types.other ? 0 : (int)p.claims().stream().filter(c -> Types.kind(c) == kind).count();
    return known + own + Math.min(30, 5*similar);
  }
  private static boolean isNamed(String base, String name){
    if (!base.startsWith(name) || base.length() == name.length()){ return base.equals(name); }
    var next= base.charAt(name.length());
    return !Character.isLetterOrDigit(next) || name.length() > 3 && Character.isDigit(next);
  }
  private static int general(Program p){ return p.clues().stream().mapToInt(weights::get).sum() + Math.min(20, p.uses()); }
  static List<Program> best(List<Program> all, String extension){
    return all.stream().filter(p -> fit(p, extension) > 0).sorted(Comparator.comparingInt((Program p) -> -fit(p, extension) - general(p)).thenComparing(Program::name)).toList();
  }
  static List<Program> others(List<Program> all, String extension){
    return all.stream().filter(p -> fit(p, extension) == 0).sorted(Comparator.comparingInt((Program p) -> -general(p)).thenComparing(Program::name)).toList();
  }
  static String reason(Program p, String extension){
    if (p.claims().contains(extension)){ return "Made for ."+extension+" files"; }
    var kind= Types.kind(extension);
    if (fit(p, extension) > 0){ return "Good with "+kind.name().toLowerCase(Locale.ROOT); }
    if (p.uses() > 4){ return "You use it often"; }
    if (p.clues().contains(Clue.menu)){ return "From the start menu"; }
    if (p.clues().contains(Clue.running)){ return "Running now"; }
    return p.clues().contains(Clue.store) ? "From the Microsoft Store" : "Found on this computer";
  }
}

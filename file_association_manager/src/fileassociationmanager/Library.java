package fileassociationmanager;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;


import fileassociations.FileAssociations;
import fileassociations.Objective;

final class Library{
  static FileAssociations asking(Predicate<List<Objective>> ask){
    return new FileAssociations(
      (_, asked) -> new Failed("Refused", "You said No. The library threw your exception for Refused, and nothing changed.", asked.stream().map(Library::shown).toList()),
      (f, notWritable, blocked) -> new Failed("NotAble", "The library threw your exception for NotAble: this computer does not allow this change for "+(blocked.isEmpty() ? "the family "+f.name() : blocked.stream().map(e -> "."+e).collect(java.util.stream.Collectors.joining(", ")))+". Nothing changed.", Stream.concat(blocked.stream().map(e -> "blocked: ."+e), notWritable.stream().map(p -> "not writable: "+p)).toList()),
      (_, o) -> new Failed("ReservedExtension", "The library threw your exception for ReservedExtension: ."+o.extension()+" is reserved. Nothing changed, and there was no question.", List.of(shown(o))),
      (_, o, wrong) -> new Failed("NoPicture", "The library threw your exception for NoPicture: "+because(wrong)+" Nothing changed.", List.of(shown(o))),
      () -> new Failed("NoScreen", "There is no screen.", List.of()),
      () -> new Failed("NoOpener", "No program of the desktop reacts to a double click now. Open a folder, then try again. Nothing changed.", List.of()),
      Picture::svg, ask);
  }
  private static String because(FileAssociations.Wrong wrong){
    return switch(wrong){
      case missing -> "there is no picture at this place.";
      case unreadable -> "this picture can not be read: another program or a permission blocks it.";
      case neitherSvgNorPng -> "this file is not a picture in the format SVG or PNG.";
      case undecodable -> "this picture is damaged.";
      case notSquare -> "this picture is not square.";
    };
  }
  static String shown(Objective o){ return "."+o.extension()+" -> "+o.program().javaPath()+", "+o.picture().javaPath(); }
}

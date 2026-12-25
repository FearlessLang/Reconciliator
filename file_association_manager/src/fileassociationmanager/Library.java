package fileassociationmanager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.Objective;

final class Library{
  static final FamilyId mine= FileAssociations.familyId("fileassociationmanager");
  static FileAssociations asking(Predicate<List<Objective>> ask){
    return new FileAssociations(
      (_, asked) -> new Failed("Refused", "You said no, so nothing changed.", asked.stream().map(Library::shown).toList()),
      (f, notWritable, blocked) -> new Failed("NotAble", "This computer does not allow this change for "+(blocked.isEmpty() ? f.name() : blocked.stream().map(e -> "."+e).collect(java.util.stream.Collectors.joining(", ")))+". Nothing changed.", Stream.concat(blocked.stream().map(e -> "blocked: ."+e), notWritable.stream().map(p -> "not writable: "+p)).toList()),
      (_, o) -> new Failed("ReservedExtension", "The files ."+o.extension()+" are reserved: they start programs, or they are documents that belong to a program of your choice. Nothing changed.", List.of(shown(o))),
      (_, o, wrong) -> new Failed("NoPicture", because(wrong)+" Nothing changed.", List.of(shown(o))),
      () -> new Failed("NoScreen", "There is no screen.", List.of()),
      () -> new Failed("NoOpener", "No program of the desktop reacts to a double click now. Nothing changed.", List.of()),
      Picture::svg, ask);
  }
  private static String because(FileAssociations.Wrong wrong){
    return switch(wrong){
      case missing -> "There is no picture at this place.";
      case unreadable -> "This picture can not be read: another program or a permission blocks it.";
      case neitherSvgNorPng -> "This file is not a picture in the format SVG or PNG.";
      case undecodable -> "This picture is damaged.";
      case notSquare -> "This picture is not square.";
    };
  }
  static Path squared(Path picture){
    var kind= Types.extension(picture);
    if (kind.equals("svg")){ return Change.stored(Picture.png(Picture.drawn(Picture.document(picture).orElseThrow(Library::undecodable), 1024)), ".png"); }
    if (kind.equals("ico")){ return Change.stored(Picture.png(new Pic(s -> Desk.here.programIcon(picture, s)).buffered(256)), ".png"); }
    return Change.stored(Picture.png(Photo.read(picture).orElseThrow(Library::undecodable)), ".png");
  }
  private static Failed undecodable(){ return new Failed("NoPicture", "This picture can not be read. The formats that work are PNG, JPG, GIF, BMP, ICO and SVG.", List.of()); }
  static String shown(Objective o){ return "."+o.extension()+" -> "+o.program().javaPath()+", "+o.picture().javaPath(); }
  static Objective objective(Extension extension, Path program, Path picture){ return new Objective(extension, FileAssociations.path(program), FileAssociations.path(picture)); }
}

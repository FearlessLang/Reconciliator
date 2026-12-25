package fileassociationmanager;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.Objective;

final class Library{
  static final FamilyId mine= FileAssociations.familyId("fileassociationmanager");
  static FileAssociations asking(Predicate<List<Objective>> ask){
    return new FileAssociations(
      (_, asked) -> new Failed("Refused", "You said no, so nothing changed.", asked.stream().map(Library::shown).toList()),
      (f, notWritable, blocked) -> new Failed("NotAble", "The desktop does not allow this change for "+f+". Nothing changed.", Stream.concat(blocked.stream().map(e -> "blocked: ."+e), notWritable.stream().map(p -> "not writable: "+p)).toList()),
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
  static String shown(Objective o){ return "."+o.extension()+" -> "+o.program().javaPath()+", "+o.picture().javaPath(); }
  static Objective objective(Extension extension, Path program, Path picture){ return new Objective(extension, FileAssociations.path(program), FileAssociations.path(picture)); }
}

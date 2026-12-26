package fileassociationmanager;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

final class Steps{
  static final List<String> pictures= List.of("animal/cat", "animal/owl", "food/pizza", "vehicle/rocket", "fantasy/dragon");
  private static final java.nio.file.Path tooLong= Demo.programs.resolve("long_path").resolve("a".repeat(120)).resolve("b".repeat(120)).resolve("text_viewer_v1"+Os.here.end);
  static final Map<Os,List<Step>> all= Map.of(Os.windows, windows(), Os.linux, linux(), Os.mac, mac());
  private static final String cat= "animal/cat";
  private static final String pizza= "food/pizza";
  private static final String rocket= "vehicle/rocket";
  private static final String dragon= "fantasy/dragon";
  private static final String owl= "animal/owl";
  private static Draft note(){ return Draft.set("mytools", Draft.item("mynote", "text_viewer_v1", cat)); }
  private static Draft data(){ return Draft.set("mytools", Draft.item("mydata", "byte_viewer_v1", pizza)); }
  private static Draft tools(){ return new Draft(Draft.Verb.set, "mytools", Stream.of(note().items().getFirst(), Draft.item("mylist", "text_viewer_v1", rocket), data().items().getFirst()).toList()); }
  private static Draft others(){ return Draft.set("othertools", Draft.item("mylist", "text_viewer_v3", dragon)); }
  private static Step maps(){
    return Step.of("Why not two maps?", """
      You may expect two maps: from extension to program, and from extension to picture.
      Many applications write in those maps, and nobody knows who wrote an entry. So an application that is uninstalled can not take its own entries away.
      This library adds one name to each entry: the family. A family is the name of one application. That application can have many programs.""", "").basic();
  }
  private static Step first(){
    return Step.of("One family, two programs", """
      mytools is the family of an application with two programs.
      One call gives three extensions to mytools: two open text_viewer_v1, and one opens byte_viewer_v1.
      This call is silent: the person is not asked.""",
      "Look at the folder example_files: the files have new pictures. Double click note1, then data1. A blue window shows what the program received.").does(tools()).basic();
  }
  private static Step second(String then, String look){
    return Step.of("Two families want .mylist", "othertools is the family of another application. That application wants .mylist too.\nThe last call wins. "+then, look).needs(tools()).does(others()).basic();
  }
  private static Step wins(){ return second("On Windows, .mylist leaves mytools. The other extensions of mytools stay.", "Double click list1: the window is orange now, not blue."); }
  private static Step waits(){ return second("mytools keeps .mylist too, but mytools waits behind othertools.", "Double click list1: the window is orange now, not blue."); }
  private static Step returns(){
    return Step.of("Release one extension", """
      releaseExtensions takes some extensions away from one family.
      mytools was waiting for .mylist, so .mylist opens the program of mytools again.""", "Double click list1: the window is blue again.").scene(tools().items().stream().map(i -> Held.of("mytools", i)).toArray(Held[]::new)).needs(others()).does(Draft.release("othertools", "mylist")).basic();
  }
  private static Step eradicates(){
    return Step.of("Remove a whole family", """
      eradicateAll takes away everything of one family. An application calls eradicateAll when that application is uninstalled.
      This is why families exist: with two maps, nobody knows which entries belong to mytools.
      Nothing changes for othertools.""", "data1 has no picture now. list1 still opens the orange window.").scene(Held.of("othertools", others().items().getFirst())).needs(data()).does(Draft.eradicate("mytools")).basic();
  }
  private static Step asks(){
    return Step.of("Ask the person first", """
      setExtensions has two lists. The first list is silent. For the second list, the person gets one question.
      The library calls your own function for that question, so you choose how the question looks.
      Say No the first time, to see what happens.""", "One question changed both extensions. Double click note1 and data1.")
      .does(Draft.set("mytools", Draft.asked("mynote", "text_viewer_v2", owl), Draft.asked("mydata", "byte_viewer_v2", pizza))).basic();
  }
  private static Step reserved(){
    return Step.of("Reserved extensions", """
      Some extensions are reserved, on all systems: .exe starts a program, and .pdf belongs to the program that the person likes.
      A call for a reserved extension throws your exception for ReservedExtension, before any question.
      The list is FileAssociations.reservedExtensions.""", "").does(Draft.set("mytools", Draft.item("pdf", "text_viewer_v1", cat))).fails("ReservedExtension");
  }
  private static Step square(){
    return Step.of("A picture that is not square", """
      A picture has to be a square, in the format PNG or SVG.
      The library makes every size that the system needs from that one picture.
      With another file, a call throws your exception for NoPicture, and tells you what is wrong.""", "").does(Draft.set("mytools", Draft.item("mynote", "text_viewer_v1", "not_square"))).fails("NoPicture");
  }
  private static Step together(){
    return Step.of("Extensions that change together", """
      Some families keep one setting for several extensions, such as .jpg and .jpeg.
      When no call can change that family, a call for only one of those extensions throws your exception for NotAble.
      Ask for both extensions in one call, with the same program and the same picture.""", "").does(Draft.set("mytools", Draft.item("jpg", "text_viewer_v1", cat)))
      .scene(Held.of("photos", Draft.item("jpg", "photos", owl)), Held.of("photos", Draft.item("jpeg", "photos", owl))).fails("NotAble");
  }
  private static List<Step> windows(){
    return List.of(maps(), first(), wins(),
      Step.of("Release one extension", """
        releaseExtensions takes some extensions away from one family.
        Windows does not remember which program had .mynote before mytools. So nothing opens .mynote now.""",
        "Double click note1: Windows asks for a program. Close that window with the key Escape.").needs(note()).does(Draft.release("mytools", "mynote")).basic(),
      eradicates(), asks(),
      Step.of("A path with %", """
        In the settings of Windows, % is the start of the name of a variable. So a program with % in its path never works there.
        The library makes it work: Windows starts delegator.exe, a very small program that the library keeps with the pictures of the family.
        delegator.exe gets your path in base 16, and starts your program.""", "Double click list1: the program 100%_viewer_v2 opens, with a green window.").does(Draft.set("mytools", Draft.item("mylist", "100%_viewer_v2", rocket))),
      Step.of("A .bat file as the program", """
        Windows runs a .bat file with cmd.exe. For cmd.exe, the character & ends a command. So a .bat file gets only a part of the name "this & that".
        The library makes it work: delegator.exe gives the whole path to the .bat file. The same is true for .cmd files.""",
        "Double click \"this & that\": the black window shows the whole path.").does(Draft.set("mytools", Draft.item("mylist", "bat_viewer.bat", rocket))),
      Step.of("A path that is not valid unicode", """
        The name of this program has one half of an emoji. Windows accepts that name, but that name is not valid unicode.
        Most programs lose a part of such a name when they write it in a file.
        The library keeps a path as bytes, in the type FilePath. So every program works.""", "Double click list1: the program opens, with an orange window.").does(Draft.set("mytools", Draft.item("mylist", "half_\uD83D_viewer_v3", dragon))),
      Step.of("The person chooses in Windows", """
        The person can choose a program without this library. Try it now, before you press Apply:
        Right click note1, then Open with, then Choose another app, then Choose an app on your PC. Select text_viewer_v3 in the folder example_programs, and press Always.
        Now mytools registered .mynote, but another family opens .mynote. A call of the library wins again.""", "Double click note1: the window is blue again.").needs(note()).does(note()),
      reserved(), square(),
      Step.of("A path that is too long", """
        Windows does not start a program from a setting when the path has more than 256 characters.
        A call with such a path throws your exception for NotAble, and nothing changes.""", "").does(Draft.set("mytools", new Draft.Item("mynote", java.util.Optional.of(new Opening(tooLong, java.util.Optional.empty())), java.util.Optional.of(Demo.picture(cat)), false))).fails("NotAble"),
      Step.of("A family that no call can change", """
        An application for all the users keeps its entries in a place that only an administrator can change.
        For that family, releaseExtensions and eradicateAll throw your exception for NotAble.
        Your family can still take an extension from that family.""", "").scene(Held.of("installedforall", Draft.item("photo", "photos", owl))).does(Draft.eradicate("installedforall")).fails("NotAble").told(),
      Step.of("Windows asks the person too", """
        For some extensions, Windows puts the old program back when a call changes the choice of the person.
        Then the library opens the window "Select an app" of Windows, after your own question. Only the person can confirm there.
        Without that confirmation, the call throws your exception for NotAble, and everything is as before.""", "").scene(Held.of("photos", Draft.item("photo", "photos", owl))).does(Draft.set("mytools", Draft.asked("photo", "text_viewer_v1", cat))).told());
  }
  private static List<Step> linux(){
    return List.of(maps(), first(), waits(), returns(), eradicates(), asks(),
      Step.of("A path that is not valid unicode", """
        On Linux, the name of a file is a list of bytes, and some lists of bytes are not valid text.
        Linux keeps each program in a text file, the desktop entry. A text file can not hold such a path.
        The library makes it work: next to the desktop entry, the library writes a very small file that only starts your program.""", "Double click list1: the program opens, with an orange window.").does(Draft.set("mytools", Draft.item("mylist", "%FF%FE_viewer_v3", dragon))),
      Step.of("Registered by another family", """
        Linux gives each extension a type name first, such as text/markdown for .md. The programs then ask for that type name.
        The family that declares the type name can be different from the family of the program.
        Such an extension has stripes in this picture. A call of the library works for it as for every other extension.""", "").scene(new Held("somereader", "md", java.util.Optional.of(new Opening(Demo.program("reader"), java.util.Optional.empty())), "sharedtypes", Pic.of("document/book")))
        .does(Draft.set("mytools", Draft.item("md", "text_viewer_v1", cat))).told(),
      together().told(), reserved(), square());
  }
  private static List<Step> mac(){
    return List.of(maps(), first(), waits(), returns(), eradicates(), asks(),
      Step.of("A program that is one file", """
        macOS opens files only with applications. An application is a folder with a name that ends in .app.
        Your program can be one file: the library makes a small application around it, and keeps that application under the name of the family.
        That application starts your program with the path of the file.""", "Double click note1: the blue window opens.").does(note()),
      Step.of("An application that nobody can change", """
        An application with the signature of its developer has to stay as it is: a change breaks the signature.
        For that family, releaseExtensions and eradicateAll throw your exception for NotAble.
        Your family can still take an extension from that family.""", "").scene(Held.of("photos", Draft.item("photo", "photos", owl))).does(Draft.eradicate("photos")).fails("NotAble").told(),
      together().told(),
      Step.of("One file with its own program", """
        In the Finder, the person can choose a program for one file only.
        That choice stays: a call of the library changes the extension, but not that one file.""", "").does(note()).told(),
      reserved(), square());
  }
}

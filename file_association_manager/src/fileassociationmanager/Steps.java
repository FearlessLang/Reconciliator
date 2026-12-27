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
  static final java.util.Set<java.nio.file.Path> famous= all.values().stream().flatMap(List::stream).flatMap(s -> s.scene().stream()).flatMap(h -> h.opening().stream()).map(Opening::program).collect(java.util.stream.Collectors.toSet());
  private static Held famous(String family, String extension, String program, String owner, String picture){ return new Held(family, extension, java.util.Optional.of(new Opening(java.nio.file.Path.of(program), java.util.Optional.empty())), owner, Pic.of("document/"+picture)); }
  private static Draft note(){ return Draft.set("mytools", Draft.item("mynote", "text_viewer_v1", cat)); }
  private static Draft data(){ return Draft.set("mytools", Draft.item("mydata", "byte_viewer_v1", pizza)); }
  private static Draft tools(){ return new Draft(Draft.Verb.set, "mytools", Stream.of(note().items().getFirst(), Draft.item("mylist", "text_viewer_v1", rocket), data().items().getFirst()).toList()); }
  private static Draft both(){ return Draft.set("mytools", note().items().getFirst(), data().items().getFirst()); }
  private static Draft others(){ return Draft.set("othertools", Draft.item("mylist", "other_viewer_v3", dragon)); }
  private static Step maps(){
    return Step.of("Why not two maps?", """
      You may expect two maps: from extension to program, and from extension to picture.
      But many applications write in those maps, and an entry does not say which application wrote that entry.
      A family is everything that one application registered: its programs, and the extensions that they open.
      So two applications can compete for one extension, and one call can remove everything of one application.
      Windows, Linux and macOS have such families too: this demo also shows you the families of your other applications.""", "").basic();
  }
  private static Step first(){
    return Step.of("One family, two programs", """
      mytools is the family of an application with two programs. One call gives three extensions to mytools.
      Each Objective says what you want for one extension: the program that opens it, and its picture.
      This call asks nothing. A later step shows how to ask the person at the computer first.""",
      "Look at the folder example_files: new pictures. Double click note1: a blue window shows what the program received. Close it, then try data1.").does(tools()).basic();
  }
  private static Step second(String then, String look){
    return Step.of("Two families want .mylist", "othertools is the family of another application, with its own program. That application wants .mylist too.\nThe last call wins, but only for .mylist: mytools keeps its other extensions.\n"+then, look).needs(tools()).does(others()).basic();
  }
  private static Step wins(){ return second("On Windows, .mylist leaves mytools. On Linux and macOS, mytools waits for .mylist behind othertools.", "Double click list1: the window is orange now, not blue."); }
  private static Step waits(){ return second("mytools does not lose .mylist: mytools waits behind othertools. On Windows, .mylist leaves mytools.", "Double click list1: the window is orange now, not blue."); }
  private static Step returns(){
    return Step.of("Release one extension", """
      releaseExtensions takes some extensions away from one family.
      mytools was waiting for .mylist, so .mylist opens the program of mytools again.""", "Double click list1: the window is blue again.").needs(tools(), others()).does(Draft.release("othertools", "mylist")).basic();
  }
  private static Step eradicates(){
    return Step.of("Remove a whole family", """
      eradicateAll takes away everything of one family: here two programs, with all their extensions.
      The uninstaller of an application calls eradicateAll. With two maps, nobody knows which entries belong to mytools.
      othertools keeps .mylist.""", "note1 and data1 lost the pictures of mytools. list1 still opens the orange window.").needs(both(), others()).does(Draft.eradicate("mytools")).basic();
  }
  private static Step asks(){
    return Step.of("Ask the person first", """
      setExtensions has two lists. The first list changes without a question. For the second list, the person gets one question.
      That question is your own function: the last parameter of new FileAssociations.
      Here mytools comes with version 2 of its programs. When the person says no, nothing changes, and the call throws your exception for Refused.""", "One question changed both extensions. Double click note1 and data1: the windows are green.")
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
  private static Step together(Held one, Held two){
    return Step.of("Extensions that change together", """
      Some families keep one setting for several extensions, such as .%s and .%s.
      When no call can change that family, a call for only one of those extensions throws your exception for NotAble.
      Ask for both extensions in one call, with the same program and the same picture.""".formatted(one.extension(), two.extension()), "").does(Draft.set("mytools", Draft.item(one.extension(), "text_viewer_v1", cat))).scene(one, two).fails("NotAble").told();
  }
  private static Held preview(String extension){ return famous("com.apple.Preview", extension, "/System/Applications/Preview.app", "com.apple.coretypes", "file_image"); }
  private static List<Step> windows(){
    var edge= "C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe";
    var photos= "appx43hnxtbyyps62jhe9sqpdzxn1790zetc";
    return List.of(maps(), first(), wins(),
      eradicates(), asks(),
      Step.of("Release one extension", """
        releaseExtensions takes only some extensions away from a family. The other extensions stay.
        Windows does not remember who opened .mynote before mytools. So after Apply, nothing opens .mynote.""",
        "Double click note1: Windows asks for a program. Close that window with the key Escape.").needs(Draft.set("mytools", Draft.item("mynote", "text_viewer_v2", owl), Draft.item("mydata", "byte_viewer_v2", pizza))).does(Draft.release("mytools", "mynote")).basic(),
      Step.of("A path with %", """
        In the settings of Windows, % is the start of the name of a variable. So a program with % in its path never works there.
        The library makes it work: Windows starts delegator.exe, a very small program that the library keeps with the pictures of the family.
        delegator.exe gets your path in base 16, and starts your program.""", "Double click list1: the program 100%_viewer_v2 opens, with a green window.").does(Draft.set("mytools", Draft.item("mylist", "100%_viewer_v2", rocket))),
      Step.of("A .bat file as the program", """
        Windows runs a .bat file with cmd.exe. For cmd.exe, the character & ends a command. So a .bat file gets only a part of the name "this & that".
        The library makes it work: delegator.exe gives the whole path to the .bat file. The same is true for .cmd files.""",
        "Double click \"this & that\": the black window shows the whole path.").does(Draft.set("mytools", Draft.item("mylist", "bat_viewer.bat", rocket))),
      Step.of("A path that is not valid unicode", """
        The name of this program has one half of an emoji: \\uD83D in Java, an empty box in the folder. Windows accepts that name, but that name is not valid unicode.
        Most programs lose a part of such a name when they write it in a file.
        The library keeps a path as bytes, in the type FilePath. So every program works.""", "Double click list1: the program opens, with an orange window.").does(Draft.set("mytools", Draft.item("mylist", "half_\uD83D_viewer_v3", dragon))),
      Step.of("The person chooses in Windows", """
        The person can choose a program without this library. Try it now: Apply waits for your choice.
        Right click note1, then Open with, then Choose another app. Select Notepad, and press Always. (On Windows 10: Always use this app, then OK.)
        Now mytools registered .mynote, but another family opens .mynote. A call of the library wins again.""", "Double click note1: the window is blue again.").needs(note()).does(note()).choosing(),
      reserved(), square(),
      Step.of("A path that is too long", """
        Windows does not start a program from a setting when the path has more than 256 characters.
        A call with such a path throws your exception for NotAble, and nothing changes.""", "").does(Draft.set("mytools", new Draft.Item("mynote", java.util.Optional.of(new Opening(tooLong, java.util.Optional.empty())), java.util.Optional.of(Demo.picture(cat)), false))).fails("NotAble"),
      Step.of("A family that only an administrator can change", """
        Microsoft Edge is installed for all the users of the computer. So the family msedgemht is in a place that only an administrator can change.
        For that family, releaseExtensions and eradicateAll throw your exception for NotAble. For an administrator, they work.
        Your family can still take .mht from msedgemht.""", "").scene(famous("msedgemht", "mht", edge, "msedgemht", "newspaper_globe"), famous("msedgemht", "mhtml", edge, "msedgemht", "newspaper_globe")).does(Draft.eradicate("msedgemht")).fails("NotAble").told(),
      Step.of("Windows asks the person too", """
        For some extensions, Windows puts the old program back when a call changes the choice of the person. On many computers, .dib is one of them.
        Then the library opens the window "Select an app" of Windows, after your own question. Only the person can confirm there.
        Without that confirmation, the call throws your exception for NotAble, and everything is as before.
        A family with a name such as appx43hnxt... is a program from the Microsoft Store: Windows invents that name.""", "").scene(famous(photos, "dib", "C:/Program Files/WindowsApps/Microsoft.Windows.Photos/Photos.exe", photos, "file_image")).does(Draft.set("mytools", Draft.asked("dib", "text_viewer_v1", cat))).told());
  }
  private static List<Step> linux(){
    return List.of(maps(), first(), waits(), returns(), eradicates(), asks(),
      Step.of("A path that is not valid unicode", """
        On Linux, the name of a file is a list of bytes, and some lists of bytes are not valid text.
        Linux keeps each program in a text file, the desktop entry. A text file can not hold such a path.
        The library makes it work: next to the desktop entry, the library writes a very small file that only starts your program.""", "Double click list1: the program opens, with an orange window.").does(Draft.set("mytools", Draft.item("mylist", "%FF%FE_viewer_v3", dragon))),
      Step.of("Registered by another family", """
        Linux gives each extension a type name first, such as text/x-log for .log. The programs then ask for that type name.
        The family that declares the type name can be different from the family of the program.
        Such an extension has stripes in this picture. You call the library in the same way for every extension.""", "").scene(famous("org.gnome.TextEditor.desktop", "log", "/usr/bin/gnome-text-editor", "freedesktop.org", "book"))
        .does(Draft.set("mytools", Draft.item("log", "text_viewer_v1", cat))).told(),
      together(famous("org.gnome.Loupe.desktop", "tif", "/usr/bin/loupe", "freedesktop.org", "file_image"), famous("org.gnome.Loupe.desktop", "tiff", "/usr/bin/loupe", "freedesktop.org", "file_image")), reserved(), square());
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
        Your family can still take an extension from that family.""", "").scene(preview("png"), preview("jpg"), preview("jpeg")).does(Draft.eradicate("com.apple.Preview")).fails("NotAble").told(),
      together(preview("jpg"), preview("jpeg")),
      Step.of("One file with its own program", """
        In the Finder, the person can choose a program for one file only.
        That choice stays: a call of the library changes the extension, but not that one file.""", "").does(note()).told(),
      reserved(), square());
  }
}

package fileassociationmanager;

import java.nio.file.Path;
import java.util.Set;

record Program(Path path, String name, Set<Clue> clues, Set<String> claims, int uses){
  enum Clue{ opensFiles, declared, menu, installed, store, running, used, folder }
}

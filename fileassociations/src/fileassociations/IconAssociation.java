package fileassociations;

import java.util.Optional;

public record IconAssociation(FamilyId familyId, Extension extension, Optional<FilePath> program, AbstractIcon icon, FamilyId owner){
  IconAssociation(FamilyId familyId, String extension, Optional<FilePath> program, AbstractIcon icon, FamilyId owner){ this(familyId, new Extension(extension), program, icon, owner); }
}

package fileassociations;

import java.util.Optional;

public record IconAssociation(FamilyId familyId, String extension, Optional<FilePath> program, AbstractIcon icon, FamilyId owner){}

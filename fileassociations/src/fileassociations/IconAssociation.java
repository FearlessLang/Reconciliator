package fileassociations;

import java.nio.file.Path;

public record IconAssociation(FamilyId familyId, Extension extension, Path program, AbstractIcon icon){}

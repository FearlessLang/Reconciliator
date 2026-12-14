package fileassociations;

import java.nio.file.Path;

public record IconAssociation(FamilyId familyId, String extension, Path program, AbstractIcon icon){}

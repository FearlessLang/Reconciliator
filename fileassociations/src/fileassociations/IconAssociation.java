package fileassociations;

public record IconAssociation(FamilyId familyId, String extension, FilePath program, AbstractIcon icon, FamilyId owner){}

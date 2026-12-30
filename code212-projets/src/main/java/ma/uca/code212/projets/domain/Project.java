package ma.uca.code212.projets.domain;

import java.util.Objects;
import java.util.UUID;

public record Project(UUID id, String name) {
    public Project {
        Objects.requireNonNull(id, "L'identifiant du projet est obligatoire");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Le nom du projet est obligatoire");
        }
    }
}

package ma.uca.code212.projets.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository {
    /** Insère une nouvelle soumission ou persiste une transition depuis son état enregistré. */
    void save(Submission submission);

    Optional<Submission> findById(UUID id);

    Optional<Submission> findByProjectIdAndRevision(UUID projectId, int revision);

    /** Plusieurs révisions du même projet peuvent viser un même commit. */
    List<Submission> findByProjectIdAndSha(UUID projectId, String sha);

    /** Retourne les soumissions du projet par révision croissante. */
    List<Submission> findByProjectId(UUID projectId);
}

package ma.uca.code212;

public record Submission(
        long id,
        String project,
        String revision,
        String sha,
        SubmissionStatus status,
        Long buildNumber,
        String digest
) {
}
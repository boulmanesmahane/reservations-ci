package ma.uca.code212.projets.domain;

import java.util.Locale;
import java.util.regex.Pattern;

public record BuildResult(String commitSha, long buildNumber, boolean passed) {
    private static final Pattern COMMIT_SHA = Pattern.compile("[0-9a-fA-F]{40}");

    public BuildResult {
        commitSha = normalizeCommitSha(commitSha);
        if (buildNumber <= 0) {
            throw new IllegalArgumentException("Le numéro de build doit être strictement positif");
        }
    }

    public static String normalizeCommitSha(String commitSha) {
        if (commitSha == null || !COMMIT_SHA.matcher(commitSha).matches()) {
            throw new IllegalArgumentException("Le SHA du commit doit contenir 40 caractères hexadécimaux");
        }
        return commitSha.toLowerCase(Locale.ROOT);
    }
}

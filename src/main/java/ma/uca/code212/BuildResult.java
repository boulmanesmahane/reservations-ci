package ma.uca.code212;

public record BuildResult(
        String commit,
        long buildNumber,
        boolean passed
) {
}
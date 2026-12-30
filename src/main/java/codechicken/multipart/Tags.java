package codechicken.multipart;

/**
 * Version reported to FML by every {@code @Mod} in this jar.
 * <p>
 * The release is named after the git tag ({@code v2}, {@code v3}, ...), and the tag also names the published jar files
 * and the GitHub release. This constant is the version FML compares dependency ranges against, so it stays a plain
 * semver inside the {@code ForgeMultipart@[2.0.0,)} range that the project documentation and dependent mods declare.
 * The maintainer guide has the bump checklist.
 */
public final class Tags {

    public static final String VERSION = "2.0.0";

    private Tags() {}
}

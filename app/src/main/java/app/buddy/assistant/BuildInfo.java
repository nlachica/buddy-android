package app.buddy.assistant;

/** Single source of the app version; read by build.sh and app/build.gradle.kts. */
final class BuildInfo {
    static final String VERSION = "2.9.0-fork.13";
    static final int VERSION_CODE = 509;

    private BuildInfo() {
    }
}

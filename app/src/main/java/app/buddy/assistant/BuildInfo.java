package app.buddy.assistant;

/** Single source of the app version; read by build.sh and app/build.gradle.kts. */
final class BuildInfo {
    static final String VERSION = "2.9.0-fork.16";
    static final int VERSION_CODE = 512;

    private BuildInfo() {
    }
}

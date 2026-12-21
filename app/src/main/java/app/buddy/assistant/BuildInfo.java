package app.buddy.assistant;

/** Single source of the app version; read by build.sh and app/build.gradle.kts. */
final class BuildInfo {
    static final String VERSION = "2.9.1-fork.2";
    static final int VERSION_CODE = 563;

    private BuildInfo() {
    }
}

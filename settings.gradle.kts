plugins {
    // Downloads Java 25 for the build if the machine has only another version.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "isee"

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

include("cholsey")
include("reading")
include("donnington")
include("wallingford")
include("brightwell")
include("newbury")
include("windsor")
include("legacy")
include("mockup")
include("installer")

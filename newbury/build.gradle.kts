// The command line: ./gradlew :newbury:installDist, then newbury/build/install/nmode/bin/nmode
plugins {
    id("nmode.java-module")
    application
}

dependencies {
    implementation(project(":cholsey"))
    implementation(project(":reading"))
    implementation(project(":donnington"))
    implementation(project(":wallingford"))
    implementation(project(":brightwell"))
}

application {
    applicationName = "nmode"
    mainModule = "nmode.newbury"
    mainClass = "nmode.newbury.Main"
}

tasks.test {
    // The tests run the examples.
    inputs.dir(rootProject.layout.projectDirectory.dir("examples")).withPathSensitivity(PathSensitivity.RELATIVE)
}

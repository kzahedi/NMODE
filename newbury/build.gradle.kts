// The command line: ./gradlew :newbury:installDist, then newbury/build/install/isee/bin/isee
plugins {
    id("isee.java-module")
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
    applicationName = "isee"
    mainModule = "isee.newbury"
    mainClass = "isee.newbury.Main"
}

tasks.test {
    // The tests run the examples.
    inputs.dir(rootProject.layout.projectDirectory.dir("examples")).withPathSensitivity(PathSensitivity.RELATIVE)
}

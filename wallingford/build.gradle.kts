// The evolution: mutation, selection, evaluation on all cores, run folders.
plugins {
    id("nmode.java-module")
}

dependencies {
    api(project(":cholsey"))
    api(project(":donnington"))
    implementation(project(":reading"))
    implementation(libs.jackson)
}

// Files: networks as JSON, the XML files of the original ISEE, export to GML and C.
plugins {
    id("isee.java-module")
}

dependencies {
    api(project(":cholsey"))
    implementation(libs.jackson)
}

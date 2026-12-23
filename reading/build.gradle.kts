// Files: networks as JSON, the XML files of the original ISEE, export to GML and C.
plugins {
    id("nmode.java-module")
}

dependencies {
    api(project(":cholsey"))
    // api, because genomes are also given as ObjectNode, for embedding them in other files.
    api(libs.jackson)
}

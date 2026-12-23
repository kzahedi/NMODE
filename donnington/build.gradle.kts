// Runs a network in a simulator: the interface to simulators, the built-in tasks and YARS.
plugins {
    id("nmode.java-module")
}

dependencies {
    api(project(":cholsey"))
}

tasks.test {
    // With these two, one test runs against the real YARS: the program, and its braitenberg_controller_tcpip.json.
    inputs.property("yars", providers.environmentVariable("YARS").orElse(""))
    inputs.property("yarsVehicle", providers.environmentVariable("YARS_VEHICLE").orElse(""))
}

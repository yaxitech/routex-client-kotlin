allprojects {
    repositories {
        // YAXI's Maven repository for the `tech.yaxi:routex-*` artifacts.
        maven("https://maven.yaxi.tech/maven2") {
            content { includeGroup("tech.yaxi") }
        }
        mavenCentral()
    }
}

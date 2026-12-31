allprojects {
    repositories {
        maven("https://maven.yaxi.tech/maven2") {
            content { includeGroup("tech.yaxi") }
        }
        mavenCentral()
    }
}

plugins {
    kotlin("jvm") version "2.5.0"
    application
}

repositories {
    mavenCentral()
    exclusiveContent {
        forRepository {
            maven {
                name = "Fullbleed"
                url = uri(providers.gradleProperty("fullbleedRepository")
                    .orElse("https://fullbleed-engine.github.io/fullbleed-java/maven/").get())
            }
        }
        filter { includeModule("dev.fullbleed", "fullbleed") }
    }
}

dependencies {
    implementation("dev.fullbleed:fullbleed:0.1.0")
}

application {
    mainClass.set("PassKt")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

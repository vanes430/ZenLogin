plugins {
    java
    alias(libs.plugins.shadow)
    alias(libs.plugins.spotless)
}

group = "com.github.vanes430"
version = "1.0.0"
description = "Custom Velocity login plugin"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.diogotc.com/releases/")
    maven("https://repo.codemc.io/repository/maven-releases/")
}

dependencies {
    compileOnly(libs.velocity.api)
    annotationProcessor(libs.velocity.api)
    compileOnly(libs.sqlite.jdbc)
    compileOnly(libs.boosted.yaml)
    compileOnly(libs.spring.security.crypto)
    compileOnly(libs.bouncycastle)
    compileOnly(libs.netty.transport)
    compileOnly(libs.packetevents.velocity)
    implementation(libs.libby.velocity)
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
    }

    shadowJar {
        archiveBaseName.set("ZenLogin")
        archiveVersion.set(project.version.toString())
        archiveClassifier.set("")
        relocate("net.byteflux.libby", "com.github.vanes430.zenlogin.lib.libby")
    }

    jar {
        enabled = false
    }

    build {
        dependsOn(shadowJar)
    }
}

spotless {
    java {
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
        leadingTabsToSpaces(4)
    }
}

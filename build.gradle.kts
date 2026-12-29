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
    compileOnly(libs.packetevents.velocity)
    implementation(libs.libby.velocity)
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(libs.spring.security.crypto)
    testImplementation(libs.bouncycastle)
    testImplementation("commons-logging:commons-logging:1.3.5")
}

tasks {
    test {
        useJUnitPlatform()
    }
    compileJava {
        options.encoding = "UTF-8"
    }

    processResources {
        exclude("bad-passwords.txt")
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

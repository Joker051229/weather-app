plugins {
    kotlin("jvm") version "2.3.21"
    application
}
repositories {
    // Optional local-network mirror; deployment/CI defaults to Maven Central.
    providers.gradleProperty("dependencyMirror").orNull?.let { maven(it) }
    mavenCentral()
}
dependencies {
    implementation("io.ktor:ktor-server-cio-jvm:3.6.2")
    implementation("org.xerial:sqlite-jdbc:3.51.1.0")
    implementation("org.json:json:20250517")
    implementation("com.twelvemonkeys.imageio:imageio-webp:3.12.0")
    runtimeOnly("org.slf4j:slf4j-simple:2.0.20")
    testImplementation("junit:junit:4.13.2")
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
application {
    mainClass.set("weather.server.ImageServerKt")
    applicationDefaultJvmArgs=listOf("-Djava.awt.headless=true","--enable-native-access=ALL-UNNAMED")
}

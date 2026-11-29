import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Vida Saludable para Windows. Usa el mismo cerebro (módulo core) que la app del celular.
plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    // Para saber qué ventana está al frente y cuánto lleva el usuario sin tocar el teclado.
    implementation("net.java.dev.jna:jna-platform:5.14.0")
}

application {
    mainClass.set("com.vidasaludable.desktop.MainKt")
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

// Nombre fijo del jar (desktop.jar) para empaquetarlo con jpackage en GitHub Actions.
tasks.jar { archiveVersion.set("") }

dependencies { testImplementation(kotlin("test")) }
tasks.test { useJUnitPlatform() }

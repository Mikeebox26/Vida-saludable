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
    // La esfera de IA habla con Claude (SDK oficial de Anthropic).
    implementation("com.anthropic:anthropic-java:3.3.0")
}

application {
    mainClass.set("com.vidasaludable.desktop.MainKt")
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

// Nombre fijo del jar (desktop.jar) para empaquetarlo con jpackage en GitHub Actions.
tasks.jar { archiveVersion.set("") }

dependencies { testImplementation(kotlin("test")) }

// Íconos .ico/.png de Vida Saludable y sus apps (los dibuja AppIcons): para el .exe y el instalador.
val iconos by tasks.registering(JavaExec::class) {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.vidasaludable.desktop.AppIcons")
    jvmArgs("-Djava.awt.headless=true", "-Dfile.encoding=UTF-8")
    val out = layout.buildDirectory.dir("iconos")
    args(out.get().asFile.absolutePath)
    outputs.dir(out)
}
tasks.test { useJUnitPlatform() }

// ID de cliente de Google para "Iniciar sesión con Google" (secretos de GitHub; si faltan, se puede pegar en la app).
val googleProps = layout.buildDirectory.dir("generated/google")
val writeGoogle by tasks.registering {
    val id = System.getenv("GOOGLE_CLIENT_ID") ?: ""
    val secret = System.getenv("GOOGLE_CLIENT_SECRET") ?: ""
    val key = System.getenv("YOUTUBE_API_KEY") ?: ""
    val version = System.getenv("VS_VERSION") ?: "0.2.0"
    val facebook = System.getenv("FACEBOOK_APP_ID") ?: ""
    inputs.property("facebook", facebook)
    inputs.property("id", id)
    inputs.property("key", key)
    inputs.property("version", version)
    inputs.property("secret", secret)
    outputs.dir(googleProps)
    doLast {
        val f = googleProps.get().file("google.properties").asFile
        f.parentFile.mkdirs()
        f.writeText("client_id=$id\nclient_secret=$secret\napi_key=$key\nversion=$version\nfacebook_app_id=$facebook\n")
    }
}
sourceSets.main { resources.srcDir(writeGoogle) }

import java.net.URI
import java.security.DigestInputStream
import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Music Assistant distributes sendspin-kmp through a registry that requires a personal token.
// Compile its Android sources without executing any build scripts from the upstream archive.
val revision = "5695ff396b82962ac09c2cefaa8f729dd4053e45"
val sha256 = "e6bd4870a3c9125b3b3152f7775aa390c202213eeee6743da37ccd68ba0d6ac5"
val archive = layout.buildDirectory.file("downloads/mobile-app-$revision.zip")
val fetchSources = tasks.register("fetchSendspin") {
    inputs.property("sha256", sha256)
    outputs.file(archive)
    doLast {
        val destination = archive.get().asFile
        val source = URI("https://codeload.github.com/music-assistant/mobile-app/legacy.zip/$revision")
        val connection = source.toURL().openConnection().apply {
            connectTimeout = 30_000
            readTimeout = 60_000
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val download = temporaryDir.resolve("mobile-app.zip")
        connection.getInputStream().use { input ->
            DigestInputStream(input, digest).use { stream ->
                download.outputStream().use { stream.copyTo(it) }
            }
        }
        check(digest.digest().toHexString() == sha256) { "Sendspin source checksum mismatch" }
        download.copyTo(destination, overwrite = true)
    }
}

fun extractSources(task: String, sourceSet: String) = tasks.register<Sync>(task) {
    dependsOn(fetchSources)
    into(layout.buildDirectory.dir("generated/sendspin/$sourceSet/kotlin"))
    from(zipTree(archive)) {
        include("*/sendspin-kmp/src/$sourceSet/kotlin/**/*.kt")
        exclude("**/AudioManagerVolumeControl.kt")
        includeEmptyDirs = false
        eachFile { path = path.substringAfter("/$sourceSet/kotlin/") }
    }
}

val commonSources = extractSources("extractSendspinCommon", "commonMain")
val androidSources = extractSources("extractSendspinAndroid", "androidMain")

kotlin {
    android {
        namespace = "io.music_assistant.sendspin"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(commonSources)
            dependencies {
                api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
                implementation("org.jetbrains.kotlinx:atomicfu:0.33.0")
                api("io.ktor:ktor-client-core:3.5.2")
                implementation("io.ktor:ktor-client-websockets:3.5.2")
                implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.2")
                implementation("co.touchlab:kermit:2.1.0")
                implementation("dev.whyoleg.cryptography:cryptography-core:0.6.0")
            }
        }
        androidMain {
            kotlin.srcDir(androidSources)
            dependencies {
                api("io.ktor:ktor-client-okhttp:3.5.2")
                implementation("dev.whyoleg.cryptography:cryptography-provider-jdk:0.6.0")
                implementation("org.bouncycastle:bcprov-jdk18on:1.85.2")
                implementation("io.github.jaredmdobson:concentus:1.0.2")
            }
        }
    }
}

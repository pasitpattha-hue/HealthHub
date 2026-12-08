import java.util.Base64

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven { url = uri("https://developer.huawei.com/repo/") }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://developer.huawei.com/repo/") }
    }
}

// Ensure debug.keystore and .env exist before any project build.gradle.kts is evaluated
val keystoreFile = File(rootDir, "debug.keystore")
val keystoreBase64File = File(rootDir, "debug.keystore.base64")
val userAndroidKeystore = File(System.getProperty("user.home"), ".android/debug.keystore")
if (!keystoreFile.exists()) {
    runCatching {
        if (keystoreBase64File.exists()) {
            val cleanBase64 = keystoreBase64File.readText().replace("\\s+".toRegex(), "")
            keystoreFile.writeBytes(Base64.getDecoder().decode(cleanBase64))
        } else if (userAndroidKeystore.exists()) {
            userAndroidKeystore.copyTo(keystoreFile, overwrite = false)
        }
    }
}

val dotEnvFile = File(rootDir, ".env")
val dotEnvExampleFile = File(rootDir, ".env.example")
if (!dotEnvFile.exists()) {
    runCatching {
        if (dotEnvExampleFile.exists()) {
            dotEnvExampleFile.copyTo(dotEnvFile, overwrite = false)
        } else {
            dotEnvFile.writeText("# Optional local secrets\n")
        }
    }
}

rootProject.name = "HealthHub"
include(":app")

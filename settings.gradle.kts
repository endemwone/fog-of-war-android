import java.io.File

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

fun resolveMapboxDownloadsToken(): String {
    val envFile = File("C:/Users/aadel/.env")
    if (envFile.exists()) {
        val lines = envFile.readLines()
        for (key in listOf("MAPBOX_TOKEN_SK=", "MAPBOX_SECRET_TOKEN=", "MAPBOX_DOWNLOADS_TOKEN=")) {
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith(key)) {
                    return trimmed
                        .substringAfter(key)
                        .trim()
                        .removeSurrounding("\"")
                        .removeSurrounding("'")
                }
            }
        }
    }
    return System.getenv("MAPBOX_TOKEN_SK") ?: System.getenv("MAPBOX_DOWNLOADS_TOKEN") ?: ""
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://api.mapbox.com/downloads/v2/releases/maven")
            authentication {
                create<BasicAuthentication>("basic")
            }
            credentials {
                username = "mapbox"
                password = resolveMapboxDownloadsToken()
            }
        }
    }
}

rootProject.name = "Fog of War"
include(":app")
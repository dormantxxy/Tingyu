pluginManagement {
    repositories {
        // Miuix/Compose 本地种子仓库（本机 Java 出网 Maven Central 被代理拦，
        // curl 种子仓见 film-camera/tools/seed_miuix_repo.py）；不存在时自动跳过。
        maven { url = uri("${gradle.gradleUserHomeDir}/miuix-maven-repo") }
        google()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("${gradle.gradleUserHomeDir}/miuix-maven-repo") }
        google()
        mavenCentral()
    }
}
rootProject.name = "Xmly"
include(":app")

pluginManagement {
    val officialReposOnly = providers.gradleProperty("officialReposOnly").orNull == "true"

    repositories {
        if (!officialReposOnly) {
            // 国内镜像优先：中国大陆直连 google()/mavenCentral() 经常超时
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/central")
            maven("https://maven.aliyun.com/repository/public")
        }

        // 官方源兜底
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

dependencyResolutionManagement {
    val officialReposOnly = providers.gradleProperty("officialReposOnly").orNull == "true"

    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository {
                maven {
                    name = "upcPocketCore"
                    url = uri("https://raw.githubusercontent.com/dlam12138/UPCPocketCore/5eaf49d67d4d463144094b24e5321ea8f69c41f9/maven")
                }
            }
            filter { includeGroup("io.github.dlam12138.upcpocket") }
        }
        if (!officialReposOnly) {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/central")
            maven("https://maven.aliyun.com/repository/public")
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "UPCPocket"
include(
    ":app",
    ":core:designsystem",
    ":core:account-api",
    ":core:account",
    ":core:platform",
    ":core:community-auth",
    ":core:mcp-mobile",
    ":core:plugin-api",
    ":core:plugin-runtime",
    ":core:plugin-ui",
    ":core:upc-auth",
    ":feature:card",
    ":feature:campus-assistant",
    ":feature:power",
    ":feature:classroom",
    ":feature:library",
    ":feature:focus",
    ":feature:timetable",
    ":feature:grades",
    ":feature:todo",
    ":feature:shiguang",
    ":feature:service-portal",
    ":feature:campusmap",
    ":feature:directory",
    ":feature:floorplan",
    ":feature:jwxt",
    ":feature:curriculum",
    ":feature:weizhen",
    ":feature:learning-platforms",
    ":feature:lost-found",
    ":feature:dining",
    ":feature:course-eval",
)

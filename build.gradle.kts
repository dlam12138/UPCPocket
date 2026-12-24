import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.plugins.JavaPluginExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import java.util.Properties

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

// Only these modules have edition-specific implementations. Other modules stay unflavored.
val editionModules = setOf(
    ":app", ":core:upc-auth", ":feature:card", ":feature:power",
    ":feature:classroom", ":feature:library", ":feature:timetable", ":feature:grades",
    ":feature:jwxt", ":feature:shiguang", ":feature:service-portal", ":feature:weizhen",
    ":feature:campus-assistant", ":feature:campusmap", ":feature:floorplan",
)
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
// A present command-line property (including an empty value) overrides local.properties.
val overlaySetting = providers.gradleProperty("upcpocket.privateOverlayDir").orNull
    ?: localProperties.getProperty("upcpocket.privateOverlayDir")
val overlayRoot = overlaySetting?.trim()?.takeIf { it.isNotEmpty() }
    ?.let { rootProject.file(it) }
    ?.takeIf { it.isDirectory && it.resolve("overlay").isDirectory }
val requestedTasks = gradle.startParameter.taskNames
val explicitPrivateRequest = requestedTasks.any { it.contains("privateFull", ignoreCase = true) }
// Never attach an overlay for an ambiguous or public-only invocation. Require separate
// invocations for editions so abbreviated and aggregate task names cannot expose it.
if (explicitPrivateRequest && requestedTasks.any {
        !it.contains("privateFull", ignoreCase = true) && it.substringAfterLast(':') != "checkModuleBoundaries"
    }) {
    throw GradleException("Run privateFull tasks separately, using their full names; only checkModuleBoundaries may be combined with them.")
}

gradle.taskGraph.whenReady {
    val privateTasks = allTasks.filter { it.name.contains("privateFull", ignoreCase = true) }
    if (privateTasks.isNotEmpty() && !explicitPrivateRequest) {
        throw GradleException("Use full privateFull task names in a separate Gradle invocation.")
    }
    if (privateTasks.isNotEmpty() && allTasks.any { it.name.contains("publicOss", ignoreCase = true) }) {
        throw GradleException("Run publicOss and privateFull tasks in separate Gradle invocations.")
    }
    if (privateTasks.isNotEmpty() && overlayRoot == null) {
        throw GradleException("privateFull requires a valid overlay directory; set upcpocket.privateOverlayDir in local.properties or with -P.")
    }
    // A partial overlay may build Debug for staged integration. Only Release artifacts
    // require the completed overlay marker; aggregate tasks include their Release tasks.
    val producesPrivateReleaseArtifact = privateTasks.any { task ->
        task.name.matches(Regex("^assemblePrivateFullRelease$", RegexOption.IGNORE_CASE)) ||
            task.name.matches(Regex("^bundle(PrivateFullRelease|LibAarPrivateFullRelease)$", RegexOption.IGNORE_CASE)) ||
            (task.project.path == ":app" && task.name.matches(
                Regex("^packagePrivateFullRelease(UniversalApk)?$", RegexOption.IGNORE_CASE),
            ))
    }
    if (producesPrivateReleaseArtifact) {
        val root = overlayRoot!!
        val marker = root.resolve("overlay/COMPLETE")
        val missing = editionModules.map { module ->
            root.resolve("overlay/${module.removePrefix(":").replace(':', '/')}/src/privateFull")
        }.filterNot { it.isDirectory }.map { it.relativeTo(root).invariantSeparatorsPath }.toMutableList()
        listOf(
            "overlay/feature/campusmap/src/privateFull/AndroidManifest.xml",
            "overlay/app/src/privateFull/res/xml/network_security_config.xml",
            "overlay/feature/campusmap/src/privateFull/assets/campus_map.json",
            "overlay/feature/floorplan/src/privateFull/assets/zhuoyue-floor-plans/a.json",
            "overlay/feature/floorplan/src/privateFull/assets/zhuoyue-floor-plans/b.json",
            "overlay/feature/floorplan/src/privateFull/assets/zhuoyue-floor-plans/c2.json",
            "overlay/feature/floorplan/src/privateFull/assets/zhuoyue-floor-plans/page-5.json",
        ).filterTo(missing) { !root.resolve(it).isFile }
        if (!marker.isFile || marker.readLines().firstOrNull()?.trim() != "upcpocket-overlay-v1" || missing.isNotEmpty()) {
            throw GradleException("privateFull artifact requires a complete verified overlay and overlay/COMPLETE marker (upcpocket-overlay-v1). Missing: ${missing.joinToString().ifEmpty { "completion marker" }}")
        }
    }
}

// 集中管理各模块的 SDK、JVM 与通用测试配置，避免 24 个子模块各自重复声明。
subprojects {
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<ApplicationExtension> {
            if (project.path in editionModules) {
                flavorDimensions += "edition"
                productFlavors {
                    create("publicOss") { dimension = "edition"; isDefault = true }
                    create("privateFull") { dimension = "edition" }
                }
                if (explicitPrivateRequest && overlayRoot != null) {
                    val base = overlayRoot.resolve("overlay/${project.path.removePrefix(":").replace(':', '/')}/src")
                    sourceSets.getByName("privateFull").apply {
                        java.srcDirs(base.resolve("privateFull/kotlin"), base.resolve("privateFull/java"))
                        res.srcDir(base.resolve("privateFull/res"))
                        assets.srcDir(base.resolve("privateFull/assets"))
                        base.resolve("privateFull/AndroidManifest.xml").takeIf { it.isFile }?.let { manifest.srcFile(it) }
                    }
                    sourceSets.getByName("testPrivateFull").apply {
                        java.srcDirs(base.resolve("testPrivateFull/kotlin"), base.resolve("testPrivateFull/java"))
                        resources.srcDir(base.resolve("testPrivateFull/resources"))
                        resources.srcDir(base.resolve("privateFull/assets"))
                    }
                }
            }
            compileSdk = 36
            defaultConfig {
                minSdk = 31
                targetSdk = 36
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            testOptions {
                unitTests {
                    // Robolectric 需要真实的资源与清单（Room 的 schema 校验、Context 都依赖它们）
                    isIncludeAndroidResources = true
                }
            }
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
            extensions.configure<ApplicationExtension> {
                buildFeatures {
                    compose = true
                }
            }
        }
    }

    pluginManager.withPlugin("com.android.library") {
        extensions.configure<LibraryExtension> {
            if (project.path in editionModules) {
                flavorDimensions += "edition"
                productFlavors {
                    create("publicOss") { dimension = "edition"; isDefault = true }
                    create("privateFull") { dimension = "edition" }
                }
                if (explicitPrivateRequest && overlayRoot != null) {
                    val base = overlayRoot.resolve("overlay/${project.path.removePrefix(":").replace(':', '/')}/src")
                    sourceSets.getByName("privateFull").apply {
                        java.srcDirs(base.resolve("privateFull/kotlin"), base.resolve("privateFull/java"))
                        res.srcDir(base.resolve("privateFull/res"))
                        assets.srcDir(base.resolve("privateFull/assets"))
                        base.resolve("privateFull/AndroidManifest.xml").takeIf { it.isFile }?.let { manifest.srcFile(it) }
                    }
                    sourceSets.getByName("testPrivateFull").apply {
                        java.srcDirs(base.resolve("testPrivateFull/kotlin"), base.resolve("testPrivateFull/java"))
                        resources.srcDir(base.resolve("testPrivateFull/resources"))
                        resources.srcDir(base.resolve("privateFull/assets"))
                    }
                }
            }
            compileSdk = 36
            defaultConfig {
                minSdk = 31
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            testOptions {
                unitTests {
                    isIncludeAndroidResources = true
                }
            }
        }
        pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
            extensions.configure<LibraryExtension> {
                buildFeatures {
                    compose = true
                }
            }
        }
    }

    pluginManager.withPlugin("org.jetbrains.kotlin.android") {
        extensions.configure<KotlinAndroidProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }

    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }
}

/**
 * M0 依赖边界检查：feature 实现之间、core 到 feature、模块到 app 的反向依赖
 * 都在这里失败。新增模块时同步更新白名单，不允许用“全部塞进公共模块”绕过。
 */
tasks.register("checkModuleBoundaries") {
    group = "verification"
    description = "检查 Gradle 模块依赖方向（M0 架构约束）"

    doLast {
        val violations = mutableListOf<String>()

        fun projectDependenciesOf(project: Project): Set<String> {
            val result = mutableSetOf<String>()
            project.configurations.forEach { configuration ->
                configuration.allDependencies.forEach { dependency ->
                    if (dependency is org.gradle.api.artifacts.ProjectDependency) {
                        val target = dependency.path
                        // AGP 会在部分可消费配置上生成指向自身的依赖，不构成架构边。
                        if (target != project.path) result += target
                    }
                }
            }
            return result
        }

        subprojects.forEach { current ->
            val path = current.path
            val dependencies = projectDependenciesOf(current)
            val internal = dependencies.filter { it.startsWith(":") }

            when {
                path.startsWith(":feature:") -> internal.forEach { dependency ->
                    if (dependency == ":app") {
                        violations += "$path 不能依赖 :app"
                    } else if (dependency == ":core:account") {
                        // 明文凭据读取只允许认证适配；业务 feature 只能依赖 account-api。
                        violations += "$path 不能依赖账号实现 :core:account"
                    } else if (
                        dependency.startsWith(":feature:") &&
                        dependency != path &&
                        !dependency.startsWith("$path:")
                    ) {
                        violations += "$path 不能依赖其他 feature 实现：$dependency"
                    }
                }

                path.startsWith(":core:") -> internal.forEach { dependency ->
                    if (dependency == ":app" || dependency.startsWith(":feature:")) {
                        violations += "$path 不能依赖 $dependency"
                    }
                }
            }

            if (path == ":core:plugin-api" && internal.isNotEmpty()) {
                violations += ":core:plugin-api 必须保持无内部依赖，实际：${internal.sorted()}"
            }
            if (path == ":core:account-api" && internal.isNotEmpty()) {
                violations += ":core:account-api 必须保持无内部依赖，实际：${internal.sorted()}"
            }
            if (path == ":core:mcp-mobile" && internal.isNotEmpty()) {
                violations += ":core:mcp-mobile 必须保持无内部依赖，实际：${internal.sorted()}"
            }
            if (path == ":feature:campus-assistant" && ":core:upc-auth" in internal) {
                violations += ":feature:campus-assistant 不能依赖 :core:upc-auth"
            }
            if (path == ":core:plugin-runtime") {
                internal.filter { it != ":core:plugin-api" }.forEach {
                    violations += ":core:plugin-runtime 只允许依赖 :core:plugin-api，实际包含 $it"
                }
            }
            if (path == ":core:plugin-ui") {
                internal.filter { it != ":core:plugin-api" }.forEach {
                    violations += ":core:plugin-ui 只允许依赖 :core:plugin-api，实际包含 $it"
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "模块依赖边界检查失败：\n" + violations.distinct().sorted().joinToString("\n"),
            )
        }
        logger.lifecycle("模块依赖边界检查通过")
    }
}

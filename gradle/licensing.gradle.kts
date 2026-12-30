import java.util.zip.ZipFile

import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.bundling.Jar

val legalFiles = listOf(
    "LICENSE", "NOTICE.md",
    "LICENSE-CC-BY-NC-ND.txt", "LICENSE-MCAL.md", "legal/asset-scope.json",
    "LICENSES/AGPL-3.0-only.txt", "LICENSES/VendingMachine-MIT.txt"
)

tasks.withType<Jar>().configureEach {
    from(rootProject.projectDir) { include(legalFiles) }
}

// Include only reviewed runtime media. A clean public checkout builds without the private tree.
val latteMedia = layout.projectDirectory.dir("plan/latte/runtime")
val latteIndex = layout.projectDirectory.file("gradle/latte-runtime.txt")
val latteNotice = layout.projectDirectory.file("README/latte/COPYRIGHT.txt")
val latteRoots = listOf(
    "assets/gtit/latte/", "assets/gtit/textures/latte/", "assets/gtit/textures/items/latte/",
    "assets/gtit/textures/blocks/latte/", "assets/gtit/sounds/latte/"
)
val lattePaths = providers.fileContents(latteIndex).asText.get().lineSequence().filter { it.isNotBlank() }.toList()
require(lattePaths.isNotEmpty() && lattePaths.size == lattePaths.distinct().size) {
    "Expected a nonempty list of unique Latte runtime paths"
}
for (path in lattePaths) {
    require(latteRoots.any(path::startsWith) && path.none { it in "*?\\:" } &&
        path.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
        "Invalid Latte runtime path: $path"
    }
}

// RFG uses jar for the dev artifact and reobfuscates it to produce the ordinary JAR.
tasks.named<Jar>("jar") {
    from(latteMedia) { include(lattePaths) }
    if (latteMedia.asFile.isDirectory) {
        latteRoots.forEach { path -> from(latteNotice) { into(path) } }
    }
}

val verifyLicenseBundle = tasks.register("verifyLicenseBundle") {
    group = "verification"
    description = "Verify license files and Latte media in the ordinary, dev and sources JARs."
    val root = rootProject.layout.projectDirectory
    val legal = legalFiles.associateWith { root.file(it).asFile }
    val packaged = listOf("jar", "reobfJar", "sourcesJar").associateWith { name ->
        tasks.named<AbstractArchiveTask>(name).flatMap { it.archiveFile }
    }
    inputs.files(legal.values).withPropertyName("projectLicenses")
    val roots = latteRoots
    val paths = lattePaths
    val runtime = latteMedia.asFile
    val notice = latteNotice.asFile
    inputs.file(notice).withPropertyName("latteNotice")
    inputs.file(latteIndex).withPropertyName("latteRuntimeIndex")
    inputs.files(latteMedia.asFileTree.matching { include(paths) }).withPropertyName("latteRuntime")
    packaged.forEach { (name, file) -> inputs.file(file).withPropertyName(name) }
    doLast {
        val media = if (!runtime.isDirectory) emptyMap() else paths.associateWith { name ->
            val file = runtime.resolve(name)
            check(file.canonicalFile.toPath().startsWith(runtime.canonicalFile.toPath())) { "Link outside pack: $name" }
            file
        } + roots.associate { it + notice.name to notice }
        packaged.forEach { (taskName, file) ->
            val expected = if (taskName == "sourcesJar") legal else legal + media
            ZipFile(file.get().asFile).use { archive ->
                val counts = archive.entries().asSequence().filterNot { it.isDirectory }.groupingBy { it.name }.eachCount()
                for (name in counts.keys) {
                    if (name.startsWith("legal/") || name.startsWith("LICENSES/") || roots.any(name::startsWith)) {
                        check(name in expected) { "$taskName contains an unexpected file: $name" }
                    }
                }
                expected.forEach { (name, source) ->
                    check(source.isFile) { "Missing distribution input: $name" }
                    check(counts[name] == 1) { "$taskName missing or duplicate file: $name" }
                    val actual = archive.getInputStream(archive.getEntry(name)).use { it.readBytes() }
                    check(actual.contentEquals(source.readBytes())) { "$taskName stale file: $name" }
                }
            }
        }
    }
}

tasks.named("check") { dependsOn(verifyLicenseBundle) }

import java.util.zip.ZipFile

import org.gradle.api.tasks.bundling.Jar

val legalFiles = listOf(
    "LICENSE", "AGPL-ADDITIONAL-TERMS.md", "AGPL-ADDITIONAL-TERMS.zh-CN.md",
    "ASSET-LICENSE.md", "ASSET-LICENSE.zh-CN.md", "NOTICE.md", "NOTICE.zh-CN.md"
)

tasks.withType<Jar>().configureEach {
    // The complete testlab replacement already inherits the ordinary jar CopySpec.
    if (name != "testlabJar") {
        from(rootProject.projectDir) {
            include(legalFiles)
            include("LICENSES/**")
        }
    }
}

val ordinaryJar = tasks.named<Jar>("jar")

// Include only reviewed runtime media. A clean public checkout builds without the private tree.
val latteMedia = layout.projectDirectory.dir("plan/latte/runtime")
val latteIndex = layout.projectDirectory.file("gradle/latte-runtime.txt")
val lattePaths = providers.fileContents(latteIndex).asText.get().lineSequence().filter { it.isNotBlank() }.toList()
require(lattePaths.isNotEmpty() && lattePaths.size == lattePaths.distinct().size && lattePaths.all {
    it.startsWith("assets/gtit/") && it.none { ch -> ch == '*' || ch == '?' } && ".." !in it
}) { "Expected an exact list of reviewed Latte runtime paths" }

ordinaryJar.configure {
    from(latteMedia) { include(lattePaths) }
}

val verifyLicenseBundle = tasks.register("verifyLicenseBundle") {
    group = "verification"
    description = "Verify exact project license bytes and asset designations in the ordinary JAR."
    val root = rootProject.layout.projectDirectory
    val sources = legalFiles.map { root.file(it) }
    val designations = root.dir("LICENSES")
    val packaged = ordinaryJar.flatMap { it.archiveFile }
    inputs.files(sources).withPropertyName("projectLicenses")
    inputs.dir(designations).withPropertyName("assetLicenses")
    val index = latteIndex.asFile
    val runtime = latteMedia.asFile
    inputs.file(index).withPropertyName("latteRuntimeIndex")
    inputs.files(latteMedia.asFileTree.matching { include(lattePaths) }).withPropertyName("latteRuntime")
    inputs.file(packaged).withPropertyName("ordinaryJar")
    doLast {
        val legal = sources.map { it.asFile } + designations.asFileTree.files.sortedBy { it.path }
        val expected = legal.associateBy { it.relativeTo(root.asFile).invariantSeparatorsPath }.toMutableMap()
        val privatePaths = index.readLines().filter { it.isNotBlank() }
        if (runtime.isDirectory) {
            for (name in privatePaths) {
                val media = runtime.resolve(name)
                check(media.canonicalFile.toPath().startsWith(runtime.canonicalFile.toPath())) { "Link outside pack: $name" }
                expected[name] = media
            }
        }
        ZipFile(packaged.get().asFile).use { archive ->
            val counts = archive.entries().asSequence().groupingBy { it.name }.eachCount()
            if (!runtime.isDirectory) check(privatePaths.none(counts::containsKey)) {
                "The public build contains private media"
            }
            expected.forEach { (name, source) ->
                check(source.isFile) { "Missing distribution input: $name" }
                check(counts[name] == 1) { "Missing or duplicate packaged file: $name" }
                val actual = archive.getInputStream(archive.getEntry(name)).use { it.readBytes() }
                check(actual.contentEquals(source.readBytes())) { "Stale packaged file: $name" }
            }
        }
    }
}

tasks.named("check") { dependsOn(verifyLicenseBundle) }

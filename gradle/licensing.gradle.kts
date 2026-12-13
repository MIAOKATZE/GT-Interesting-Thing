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
val verifyLicenseBundle = tasks.register("verifyLicenseBundle") {
    group = "verification"
    description = "Verify exact project license bytes and asset designations in the ordinary JAR."
    val root = rootProject.layout.projectDirectory
    val sources = legalFiles.map { root.file(it) }
    val designations = root.dir("LICENSES")
    val packaged = ordinaryJar.flatMap { it.archiveFile }
    inputs.files(sources).withPropertyName("projectLicenses")
    inputs.dir(designations).withPropertyName("assetLicenses")
    inputs.file(packaged).withPropertyName("ordinaryJar")
    doLast {
        val expected = sources.map { it.asFile } + designations.asFileTree.files.sortedBy { it.path }
        ZipFile(packaged.get().asFile).use { archive ->
            expected.forEach { source ->
                check(source.isFile) { "Missing license source: $source" }
                val name = source.relativeTo(root.asFile).invariantSeparatorsPath
                val entry = archive.getEntry(name) ?: error("Missing packaged license: $name")
                val actual = archive.getInputStream(entry).use { it.readBytes() }
                check(actual.contentEquals(source.readBytes())) { "Stale packaged license: $name" }
                check(archive.entries().asSequence().count { it.name == name } == 1) {
                    "Duplicate packaged license: $name"
                }
            }
        }
    }
}

tasks.named("check") { dependsOn(verifyLicenseBundle) }

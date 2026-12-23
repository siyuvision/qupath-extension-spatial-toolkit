plugins {
    groovy
    id("com.gradleup.shadow") version "9.2.2"
    id("qupath-conventions")
}

qupathExtension {
    name = "qupath-extension-spatial-toolkit"
    group = "qupath.ext.spatialtoolkit"
    version = "0.5.10"
    description = "多重荧光空间分析工具集：分割、表型判定、空间分析与作图"
    automaticModule = "qupath.ext.spatialtoolkit"
}

dependencies {
    shadow(libs.bundles.qupath)
    shadow(libs.bundles.logging)
    shadow(libs.qupath.fxtras)

    // QuPath ships Groovy 5.0.4, so compile against it but do not bundle it.
    compileOnly("org.apache.groovy:groovy:5.0.4")

    // Segmentation without Python. QuPath 0.7 already carries the DJL PyTorch
    // engine, so only InstanSeg's inference core is needed on top; it is shaded
    // in below so this stays a single jar.
    //
    // Vendored rather than resolved: QuPath extensions ship through GitHub
    // releases, not Maven, so a coordinate would not resolve. See libs/README.md.
    implementation(files("libs/qupath-extension-instanseg-0.1.6.jar"))

    // DJL is bundled inside QuPath itself, so compile against it but never ship it.
    compileOnly("ai.djl:api:0.36.0")
    // JNA is bundled in QuPath too; used only to fix the Windows DLL search path.
    compileOnly("net.java.dev.jna:jna:5.17.0")
}

tasks.shadowJar {
    // Relocated so a student who also installs the official InstanSeg extension
    // ends up with two independent copies rather than a clash.
    relocate("qupath.ext.instanseg.core", "qupath.ext.spatialtoolkit.shaded.instanseg")
    // Only the inference core is wanted. Its own UI would register a second
    // extension and a duplicate menu.
    exclude("qupath/ext/instanseg/ui/**")

    // InstanSeg registers itself as an extension. That line has to go, since
    // the class it names is excluded above and ServiceLoader would fail on it.
    // Excluding the file outright is not an option -- it is the same path as
    // this extension's own registration, so the jar would stop being loaded at
    // all while still building cleanly.
    filesMatching("META-INF/services/qupath.lib.gui.extensions.QuPathExtension") {
        filter { line: String -> if (line.contains("instanseg")) null else line }
    }
}

// The panels are Groovy. Compiling them here rather than shipping .groovy files
// keeps the jar free of readable source, and means a syntax error fails the
// build instead of surfacing when a user opens the panel.
tasks.withType<GroovyCompile>().configureEach {
    options.encoding = "UTF-8"
    groovyOptions.encoding = "UTF-8"
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

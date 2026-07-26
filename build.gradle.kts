plugins {
    groovy
    id("com.gradleup.shadow") version "8.3.5"
    id("qupath-conventions")
}

qupathExtension {
    name = "qupath-extension-spatial-toolkit"
    group = "qupath.ext.spatialtoolkit"
    version = "0.1.0"
    description = "多重荧光空间分析工具集：分割、表型判定、空间分析与作图"
    automaticModule = "qupath.ext.spatialtoolkit"
}

dependencies {
    shadow(libs.bundles.qupath)
    shadow(libs.bundles.logging)
    shadow(libs.qupath.fxtras)

    // QuPath ships Groovy 5.0.4, so compile against it but do not bundle it.
    compileOnly("org.apache.groovy:groovy:5.0.4")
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

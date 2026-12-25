group = "app.template"

patches {
    about {
        name = "Heval's Morphe Patches"
        description = "Patches for apps I like"
        source = "https://github.com/heval99/Heval-Morphe-Patches"
        author = "heval99"
        contact = "https://github.com/heval99"
        website = "https://morphe.software/add-source?github=heval99/Heval-Morphe-Patches"
        license = "GPLv3"
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

// Separate configuration so gson is available at runtime for the
// generatePatchesList task but never bundled into the APK.
val patchListGeneratorClasspath = configurations.create("patchListGeneratorClasspath")

dependencies {
    compileOnly(libs.gson)
    patchListGeneratorClasspath(libs.gson)
    // Without it the option types in patches-list.json read "(Kotlin reflection is not available)".
    patchListGeneratorClasspath(kotlin("reflect"))

    // Provides app.morphe.util helpers (returnEarly, findMutableMethodOf, getReference, etc.)
    // used by patches ported from Heval-Patches.
    implementation(libs.morphe.patches.library)
}

tasks {
    register<JavaExec>("generatePatchesList") {
        description = "Build patch with patch list"

        // Not `build`: that runs the whole test suite too. A release calls this task three times, and the bundle's
        // build time makes the tests run again each time (7-13 of 13-24 minutes). The Test step of release.yml runs
        // them once, and check_release_bundle.py compares the released bundle with the tested one.
        dependsOn("buildAndroid")

        classpath = sourceSets["main"].runtimeClasspath + patchListGeneratorClasspath
        mainClass.set("util.PatchListGeneratorKt")
        // Read exactly patches-<version>.mpp, not a stale bundle left in build/libs.
        systemProperty("patches.version", project.version.toString())
    }

    // Used by gradle-semantic-release-plugin.
    publish {
        dependsOn("generatePatchesList")
    }
}

// Smoke-test harness: applies patches to a real APK and asserts on the emitted bytecode.
// Each test reads its APK from the gitignored `apks/` directory and skips (rather than fails)
// when that APK is absent, so CI stays green without the multi-hundred-MB inputs.
// See patches/src/test/kotlin/.
dependencies {
    testImplementation(kotlin("test"))
    // Truecaller smoke test reads resource ids from the stock resources.arsc (patcher 2.9.0 writes no decoded
    // public.xml); same ARSCLib build as morphe-patcher 2.9.0 (a runtime-only dependency there).
    testImplementation("com.github.MorpheApp:ARSCLib:e016e76dcc")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    // -Pmorphe.testPatcher=<version> runs the tests on a newer patcher than the bundle is built for, as a newer
    // Morphe Manager would.
    providers.gradleProperty("morphe.testPatcher").orNull?.let { testRuntimeOnly("io.github.morpheapp:morphe-patcher:$it") }
}

tasks.test {
    useJUnitPlatform()
    // Smoke tests load the built bundle and gitignored APKs at runtime, outside the Java
    // source set. Include both in Gradle's cache key so a changed/added/removed fixture or
    // patch bundle cannot reuse a result from another input. A plain :patches:test also
    // builds the bundle before the harness selects it. The harness loads exactly
    // patches-<version>.mpp (util.selectPatchBundle), so stale bundles are not inputs.
    dependsOn("buildAndroid")
    systemProperty("patches.version", project.version.toString())
    inputs.files(layout.buildDirectory.file("libs/patches-${project.version}.mpp"))
        .withPropertyName("patchBundle")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(rootProject.fileTree("apks") { include("*/base.apk") })
        .withPropertyName("apkFixtures")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // The smoke tests load the full APK (up to ~390 MB, multidex) and parse every emitted
    // dex in memory.
    maxHeapSize = "4g"
    // Fingerprints are top-level vals, so one instance is shared by every test in the JVM and
    // the patcher caches its match on it. In one JVM a later test's app (different R8 names)
    // then reuses the earlier app's cached class (Niagara/Sofascore failed on FotMob's Ljrg).
    // Manager and the CLI run one session per process; give each test class its own JVM too.
    forkEvery = 1
    // Test JVMs side by side, one class each. The Release workflow sets it; without APKs its smoke tests only skip.
    providers.gradleProperty("morphe.testForks").orNull?.let { maxParallelForks = it.toInt() }
}

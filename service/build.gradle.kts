import com.github.gradle.node.npm.task.NpxTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.springframework.boot.gradle.tasks.bundling.BootJar
import java.util.regex.Pattern

plugins {
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.spring") version "2.5.0"
    id("org.flywaydb.flyway") version "13.15.0"
    id("org.jlleitschuh.gradle.ktlint") version "14.2.0"
    id("com.github.node-gradle.node") version "7.1.0"
    kotlin("plugin.serialization") version "2.5.0"
    id("org.owasp.dependencycheck") version "13.1.0"

    idea
}

ktlint {
    version.set("1.6.0")
}

// ktlint 1.6.0 builds against an older kotlin-compiler-embeddable. The Kotlin plugin aligns it to the
// project's version, and the intellij-core ktlint bundles cannot initialise against 2.4.20:
// "Extensions storage is not registered". Only the ktlint classpath is pinned, so the compiler used to
// build the service stays on the project's version.
// Remove once ktlint ships a release supporting it.
configurations
    .matching { it.name.startsWith("ktlint") }
    .configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-compiler-embeddable") {
                useVersion("2.4.10")
            }
        }
    }

buildscript {
    dependencies {
        classpath("org.postgresql:postgresql:42.7.15")
        classpath("org.flywaydb:flyway-database-postgresql:13.15.0")
    }
}

val downloadOnly: Configuration by configurations.creating {
    isTransitive = false
}

node {
    version.set("22.14.0") // Latest LTS version
    npmVersion.set("10.9.2")
    download.set(true)
    workDir = file("${project.projectDir}/.gradle/nodejs") // Set the node work directory
    npmWorkDir = file("${project.projectDir}/.gradle/npm") // Set the npm work directory
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
}

repositories {
    mavenCentral()
}

// Override Spring Boot's managed kotlinx-coroutines version. Ktor 3.5.0 requires
// >=1.11.0; this keeps the WHOLE coroutines family (bom/core/reactor/reactive/slf4j)
// aligned via Spring's dependency management, which otherwise force-pins it back to
// 1.10.2 and breaks the suspend->Mono bridge (NoSuchMethodError in MonoCoroutine).
extra["kotlin-coroutines.version"] = "1.11.0"

// OWASP: override Spring Boot 4.1.0's managed versions to the CVE-patched releases.
// No Spring Boot 4.1.1 has shipped these yet; drop each override once a Spring Boot
// patch brings the fixed version. Same dependency-management override mechanism as the
// coroutines pin above.
extra["tomcat.version"] = "11.0.25" // 11.0.24 CVEs + CVE-2026-65637,65182,65183,65905,65927,68763,73180,68525,68569,66422,66299
extra["netty.version"] = "4.2.18.Final" // CVE-2026-56820,55851,56745,56817,44891,55831,55833,56816,56819,56746,89044
extra["httpcore5.version"] = "5.4.3" // CVE-2026-54399,54428
extra["httpclient5.version"] = "5.6.4" // CVE-2026-64607 (Spring Boot manages httpclient5 down to 5.6.1; AWS SDK apache5-client)
// NB: jackson-2-bom.version is Jackson 2 (com.fasterxml); jackson-bom.version is Jackson 3 (tools.jackson) - do not touch that one.
extra["jackson-2-bom.version"] = "2.22.4" // CVE-2026-54515,89407,68497,91776
extra["log4j2.version"] = "2.25.5" // CVE-2026-49844

sourceSets {
    register("e2eTest") {
        compileClasspath += main.get().output + test.get().output
        runtimeClasspath += main.get().output + test.get().output
    }
    register("integrationTest") {
        compileClasspath += main.get().output + test.get().output
        runtimeClasspath += main.get().output + test.get().output
    }
}

val e2eTestImplementation: Configuration by configurations.getting {
    extendsFrom(configurations.testImplementation.get())
}
val integrationTestImplementation: Configuration by configurations.getting {
    extendsFrom(configurations.testImplementation.get())
}

configurations["e2eTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())
configurations["integrationTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())

idea {
    module {
        testSources = testSources + sourceSets["e2eTest"].kotlin.sourceDirectories
        testSources = testSources + sourceSets["integrationTest"].kotlin.sourceDirectories
    }
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation("org.jetbrains.kotlin:kotlin-reflect")

    // cve fixes
    implementation("org.yaml:snakeyaml:2.7")

    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-flyway")

    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.flywaydb:flyway-core:13.15.0")
    implementation("org.flywaydb:flyway-database-postgresql:13.15.0")
    implementation("org.postgresql:postgresql:42.7.15")
    implementation(platform("org.jdbi:jdbi3-bom:3.55.0"))
    implementation("org.jdbi:jdbi3-core")
    implementation("org.jdbi:jdbi3-jackson2")
    implementation("org.jdbi:jdbi3-kotlin")
    implementation("org.jdbi:jdbi3-postgres")

    implementation(platform("com.fasterxml.jackson:jackson-bom:2.23.1"))
    implementation("com.fasterxml.jackson.core:jackson-core")
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")

    implementation("com.auth0:java-jwt:4.6.2")

    implementation("net.logstash.logback:logstash-logback-encoder:9.0")
    implementation("ch.qos.logback.access:logback-access-tomcat:2.0.16")

    implementation("io.github.oshai:kotlin-logging-jvm:8.0.7")

    testImplementation(kotlin("test"))
    testImplementation(kotlin("test-junit5"))
    implementation(platform("org.junit:junit-bom:6.1.3"))
    implementation("org.jetbrains.kotlinx:kotlinx-html-jvm:0.12.0")
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("com.microsoft.playwright:playwright:1.56.0")

    developmentOnly("org.springframework.boot:spring-boot-devtools")
    implementation("io.ktor:ktor-client-core:3.6.3")
    implementation("io.ktor:ktor-client-cio:3.6.3") // CIO engine
    implementation("io.ktor:ktor-client-content-negotiation:3.6.3") // Content negotiation
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.6.3") // kotlinx serialization
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0-0.6.x-compat")
    // Version managed by Spring Boot via the kotlin-coroutines.version override above.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    implementation("org.reactivestreams:reactive-streams:1.0.4")

    // AWS dependencies
    implementation(platform("software.amazon.awssdk:bom:2.61.2"))
    implementation("software.amazon.awssdk:ses")
    implementation("software.amazon.awssdk:regions")
    implementation("software.amazon.awssdk:s3")

    implementation("com.sun.mail:jakarta.mail:2.0.2")

    implementation("org.springframework.boot:spring-boot-starter-aspectj")
    implementation("org.commonmark:commonmark:0.33.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:6.4.0")
    implementation("org.unbescape:unbescape:1.1.8.RELEASE")

    implementation("ch.qos.logback:logback-classic:1.6.9")
    implementation("ch.qos.logback:logback-core:1.6.9")
    implementation("commons-codec:commons-codec:1.23.0")

    downloadOnly("com.datadoghq:dd-java-agent:1.70.0")
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    outputs.upToDateWhen { false }
}

tasks.getByName<Jar>("jar") {
    archiveClassifier.set("")
}

tasks.getByName<BootJar>("bootJar") {
    archiveClassifier.set("boot")
}

tasks.register("resolveDependencies") {
    description = "Resolves all dependencies"
    doLast {
        configurations
            .matching { it.isCanBeResolved }
            .map {
                val files = it.resolve()
                it.name to files.size
            }.groupBy({ (_, count) -> count }) { (name, _) -> name }
            .forEach { (count, names) ->
                println(
                    "Resolved $count dependency files for configurations: ${names.joinToString(", ")}"
                )
            }
    }
}

tasks.register("compileSass", NpxTask::class) {
    dependsOn("npmInstall") // Dependencies from package.json are installed
    command = "sass"
    args =
        listOf(
            "--load-path=node_modules",
            "src/main/resources/public/virkailija/static/sass:src/main/resources/public/virkailija/static/css"
        )
}

tasks.register("bundleJs", NpxTask::class) {
    dependsOn("npmInstall")
    command = "webpack"
    args = listOf("--config", "webpack.config.js") // Optional: specify config path if needed
}

tasks {
    bootRun {
        dependsOn("compileSass", "bundleJs")
        systemProperty("spring.profiles.active", "local")
    }

    register("e2eTestDeps", JavaExec::class) {
        group = "build"
        classpath = sourceSets["e2eTest"].runtimeClasspath
        mainClass = "com.microsoft.playwright.CLI"
        args("install-deps")
    }

    register("e2eTest", Test::class) {
        useJUnitPlatform()
        group = "verification"
        testClassesDirs = sourceSets["e2eTest"].output.classesDirs
        classpath = sourceSets["e2eTest"].runtimeClasspath
        shouldRunAfter("test")
        outputs.upToDateWhen { false }
        testLogging {
            showStandardStreams = true
            events("passed", "skipped", "failed", "started")
        }

        afterTest(
            KotlinClosure2<TestDescriptor, TestResult, Any>({ descriptor, result ->
                val className = descriptor.className ?: "UNKNOWN"
                val testName = descriptor.name
                val duration = result.endTime - result.startTime

                println("E2ETEST '$className.$testName' ${duration}ms")
            })
        )
    }
    register("integrationTest", Test::class) {
        useJUnitPlatform()
        group = "verification"
        testClassesDirs = sourceSets["integrationTest"].output.classesDirs
        classpath = sourceSets["integrationTest"].runtimeClasspath
        shouldRunAfter("test")
        outputs.upToDateWhen { false }
        testLogging {
            showStandardStreams = true
            events("passed", "skipped", "failed")
        }
    }

    register("copyDownloadOnlyDeps", Copy::class) {
        from(downloadOnly)
        into(layout.buildDirectory.dir("download-only"))
        // remove version numbers from jar filenames
        rename(Pattern.compile("-([0-9]+[.]?)+.jar"), ".jar")
    }

    dependencyCheck {
        failBuildOnCVSS = 0.0f
        // In CI, use only the prebuilt nightly NVD cache mounted by owasp-cache-get
        // and never fetch updates at analyze time. Locally keep autoUpdate on so a
        // dev run can populate/refresh its own database.
        autoUpdate = System.getenv("CI") != "true"
        analyzers.apply {
            assemblyEnabled = false
            nodeAudit.apply { enabled = false }
            nodePackage.apply { enabled = false }
            nuspecEnabled = false
            ossIndex.apply { enabled = false }
        }
        nvd.apply { apiKey = System.getenv("NVD_API_KEY") }
        suppressionFile = "$projectDir/owasp-suppressions.xml"
    }
}

flyway {
    url = "jdbc:postgresql://localhost:5432/vekkuli"
    user = "vekkuli"
    password = "postgres"
    cleanDisabled = false
}

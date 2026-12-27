plugins {
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.openapi.generator") version "7.14.0"
    id("com.google.cloud.tools.jib") version "3.5.6"
    kotlin("jvm") version "2.2.21"
    kotlin("plugin.spring") version "2.2.21"
}

group = "com.nevis"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.postgresql:postgresql")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.13")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("org.springframework:spring-context-support")
    implementation("javax.annotation:javax.annotation-api:1.3.2")

    implementation(platform("ai.djl:bom:0.41.0"))
    implementation("ai.djl:api")
    implementation("ai.djl.huggingface:tokenizers")
    runtimeOnly("ai.djl.pytorch:pytorch-engine")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("io.mockk:mockk:1.13.17")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val generatedOpenApiDir = "${layout.buildDirectory.get()}/generated/openapi"

openApiGenerate {
    generatorName.set("kotlin-spring")
    inputSpec.set("$projectDir/src/main/resources/openapi/search-api.yaml")
    outputDir.set(generatedOpenApiDir)
    modelPackage.set("com.nevis.search.generated.model")
    globalProperties.set(mapOf("apis" to "false", "models" to ""))
    generateApiTests.set(false)
    generateModelTests.set(false)
    configOptions.set(
        mapOf(
            "packageName" to "com.nevis.search.generated",
            "useSpringBoot3" to "true",
            "useBeanValidation" to "true",
            "annotationLibrary" to "none",
            "documentationProvider" to "none",
            "dateLibrary" to "java8",
            "enumPropertyNaming" to "original",
            "serializationLibrary" to "jackson"
        )
    )
}

sourceSets {
    main {
        java.srcDir("$generatedOpenApiDir/src/main/kotlin")
    }
}

tasks.named("compileKotlin") {
    dependsOn("openApiGenerate")
}

tasks.test {
    useJUnitPlatform()
}

val jibArchitecture = providers.gradleProperty("jibArchitecture").orElse(
    if (System.getProperty("os.arch") == "aarch64") "arm64" else "amd64"
)

jib {
    containerizingMode = "exploded"
    from {
        image = "eclipse-temurin:21-jre@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b"
        platforms {
            platform {
                architecture = jibArchitecture.get()
                os = "linux"
            }
        }
    }
    to {
        image = "nevis-search-api:local"
    }
    container {
        mainClass = "com.nevis.search.NevisSearchApplicationKt"
        user = "10001:10001"
        workingDirectory = "/app"
        ports = listOf("8181")
        environment = mapOf(
            "SERVER_PORT" to "8181",
            "DJL_CACHE_DIR" to "/home/app/.djl.ai"
        )
    }
    extraDirectories {
        // Docker copies this directory into a new named volume with its mode intact.
        permissions = mapOf(
            "/home/app/.djl.ai" to "777",
            "/home/app/.djl.ai/.gitkeep" to "644"
        )
    }
}

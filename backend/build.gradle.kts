
plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    kotlin("plugin.jpa") version "2.4.21"
}

group = "com.studymind"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

// Quản lý phiên bản Spring AI
dependencyManagement {
    imports {
        mavenBom("org.springframework.ai:spring-ai-bom:2.1.0")
    }
}

dependencies {

    // Spring Boot
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")

    // Kotlin và JSON
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")

    // PostgreSQL và JPA
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    runtimeOnly("org.postgresql:postgresql")

    // Spring AI - Ollama
    implementation("org.springframework.ai:spring-ai-starter-model-ollama")

    // Spring AI - OpenAI compatible (OpenRouter)
    implementation("org.springframework.ai:spring-ai-starter-model-openai")

    // Spring AI - Qdrant
    implementation("org.springframework.ai:spring-ai-starter-vector-store-qdrant")

    // PDF & Office Document Processing (Apache PDFBox + Apache POI)
    implementation("org.apache.pdfbox:pdfbox:3.0.8")
    implementation("org.apache.poi:poi-ooxml:5.4.1")

    // OpenAPI / Swagger UI (Spring Boot 4 compatible)
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.1")

    // Development
    developmentOnly("org.springframework.boot:spring-boot-devtools")

    // Testing
    testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	// Flyway Database Migration
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.flywaydb:flyway-database-postgresql")

    implementation(
        "org.springframework.boot:spring-boot-starter-security"
    )

    implementation(
        "org.springframework.boot:spring-boot-starter-security-oauth2-resource-server"
    )

    testImplementation(
        "org.springframework.boot:spring-boot-starter-security-test"
    )
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xjsr305=strict",
            "-Xemit-jvm-type-annotations"
        )
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("user.timezone", "Asia/Ho_Chi_Minh")
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    systemProperty("user.timezone", "Asia/Ho_Chi_Minh")
}

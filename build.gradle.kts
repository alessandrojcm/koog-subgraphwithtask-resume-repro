plugins {
	kotlin("jvm") version "2.3.10"
	kotlin("plugin.spring") version "2.3.10"
	kotlin("plugin.serialization") version "2.3.10"
	id("org.springframework.boot") version "3.5.13"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
	maven(url = "https://packages.jetbrains.team/maven/p/grazi/grazie-platform-public")
}

configurations.all {
	resolutionStrategy {
		eachDependency {
			if (requested.group == "org.jetbrains.kotlinx" && requested.name.startsWith("kotlinx-coroutines")) {
				useVersion("1.10.2")
			}//https://github.com/JetBrains/koog/issues/273
			if (requested.group == "org.jetbrains.kotlinx" && requested.name.startsWith("kotlinx-serialization")) {
				useVersion("1.10.0")
			}//because of two kotlinx-serialization versions in classpath (1.6.3 and 1.8.1)
		}
	}
}

extra["springAiVersion"] = "1.1.4"

dependencies {
	implementation("ai.koog:koog-agents-jvm:1.4.0")
	implementation("ai.koog:koog-spring-ai-starter-model-chat:1.4.0-beta")
	implementation("ai.koog:koog-spring-ai-starter-chat-memory:1.4.0-beta")
	implementation("ai.koog:koog-spring-ai-starter-vector-store:1.4.0-beta")
	implementation("ai.koog:agents-features-persistence-jdbc:1.4.0")
	implementation("ai.koog:agents-features-longterm-memory:1.4.0-beta")
	implementation("ai.koog:prompt-executor-google-client:1.4.0-beta")

    // Vector store (REQUIRED for QuestionAnswerAdvisor)
    implementation("org.springframework.ai:spring-ai-advisors-vector-store")

	implementation("org.springframework.boot:spring-boot-starter-web")
	implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
	implementation("org.jetbrains.kotlin:kotlin-reflect")
	implementation("org.springframework.ai:spring-ai-starter-model-chat-memory-repository-jdbc")
	implementation("org.springframework.ai:spring-ai-starter-model-openai")
	implementation("org.springframework.ai:spring-ai-starter-vector-store-pgvector")
	testImplementation("org.springframework.boot:spring-boot-starter-test")
	// CustomerSupportResumeTest: Koog's mock LLM, and an embedded PostgreSQL for the checkpoints (no Docker).
	testImplementation("ai.koog:agents-test:1.4.0")
	testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test")
	testImplementation("io.zonky.test:embedded-postgres:2.2.3")
	testImplementation(platform("io.zonky.test.postgres:embedded-postgres-binaries-bom:17.12.0"))
	// embedded-postgres bundles binaries for Linux, macOS and Windows on amd64; these add arm64.
	testRuntimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8")
	testRuntimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-linux-arm64v8")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
	imports {
		mavenBom("org.springframework.ai:spring-ai-bom:${property("springAiVersion")}")
	}
}

kotlin {
	compilerOptions {
		freeCompilerArgs.addAll("-Xjsr305=strict")
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
}

plugins {
	java
	id("org.springframework.boot") version "4.2.1"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "io.github.nixel2007"
version = "0.0.1-SNAPSHOT"
description = "MCP server for Gramps Web"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

extra["springAiVersion"] = "2.1.1"

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-actuator")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-restclient")
	implementation("org.springframework.boot:spring-boot-starter-security-oauth2-authorization-server")
	implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
	implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("com.drewnoakes:metadata-extractor:2.22.0")
	implementation("com.github.ben-manes.caffeine:caffeine")
	implementation("com.twelvemonkeys.common:common-image:3.15.3")
	implementation("org.apache.pdfbox:pdfbox:3.0.8")
	implementation("org.springaicommunity:mcp-authorization-server-spring-boot:0.1.15")
	implementation("org.springaicommunity:mcp-server-security-spring-boot:0.1.15")
	implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")
	runtimeOnly("com.h2database:h2")
	// Formats that Java cannot read itself: WebP, JPEG in the colors of printers, black-and-white scans in PDF
	runtimeOnly("com.twelvemonkeys.imageio:imageio-jpeg:3.15.3")
	runtimeOnly("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
	runtimeOnly("org.apache.pdfbox:jbig2-imageio:3.0.5")
	testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
	testImplementation("org.springframework.boot:spring-boot-starter-restclient-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-oauth2-authorization-server-test")
	testImplementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

dependencyManagement {
	imports {
		mavenBom("org.springframework.ai:spring-ai-bom:${property("springAiVersion")}")
	}
}

tasks.bootBuildImage {
	// Links the image to this repository in the GitHub registry
	environment.put("BP_OCI_SOURCE", "https://github.com/nixel2007/gramps-mcp")
	environment.put("BP_OCI_DESCRIPTION", project.description.toString())
	environment.put("BP_OCI_LICENSES", "MIT")
}

tasks.withType<Test> {
	useJUnitPlatform()
	testLogging {
		events("passed", "failed", "skipped")
		exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
		showStackTraces = false
	}
}

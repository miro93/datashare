plugins {
    java
    jacoco
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.graalvm.buildtools.native") version "1.1.18"
    id("io.freefair.lombok") version "9.8.3"
}

group = "io.github.miro93"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("com.bucket4j:bucket4j_jdk17-core:8.23.0")
    implementation("com.github.ben-manes.caffeine:caffeine")
    implementation("org.flywaydb:flyway-database-postgresql")
    // Module cœur seul, utilisé par programme : ni AOP ni starter Spring.
    implementation("io.github.resilience4j:resilience4j-circuitbreaker:2.4.0")
    implementation("xyz.capybara:clamav-client:2.3.0")
    implementation(platform("software.amazon.awssdk:bom:2.59.15"))
    implementation("software.amazon.awssdk:s3")
    // tika-core seul : détection du type réel par signature, sans les analyseurs de contenu.
    implementation("org.apache.tika:tika-core:3.4.0")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jdbc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Tests unitaires : sans contexte Spring ni Docker.
tasks.test {
    useJUnitPlatform { excludeTags("integration") }
    finalizedBy(tasks.jacocoTestReport)
}

// Tests d'intégration : contexte Spring complet et vrai PostgreSQL (Testcontainers).
val integrationTest = tasks.register<Test>("integrationTest") {
	description = "Exécute les tests d'intégration (classes marquées @Tag(\"integration\"))."
	group = "verification"
	testClassesDirs = sourceSets.test.get().output.classesDirs
	classpath = sourceSets.test.get().runtimeClasspath
	useJUnitPlatform { includeTags("integration") }
	// La tâche de nettoyage du stockage ne doit pas tourner pendant les tests.
	systemProperty("app.storage.cleanup-enabled", "false")
	systemProperty("app.storage.purge-enabled", "false")
	shouldRunAfter(tasks.test)
	finalizedBy("jacocoIntegrationTestReport")
}

tasks.check {
    dependsOn(integrationTest)
}

// Un rapport de couverture par niveau de test : build/reports/jacoco/<niveau>/html/index.html
fun JacocoReport.configureFor(level: String, executionFile: String) {
    group = "verification"
    executionData.setFrom(layout.buildDirectory.file("jacoco/$executionFile"))
    sourceSets(sourceSets.main.get())
    reports {
        xml.required = true
        csv.required = true
        html.outputLocation = layout.buildDirectory.dir("reports/jacoco/$level/html")
        xml.outputLocation = layout.buildDirectory.file("reports/jacoco/$level/jacoco.xml")
        csv.outputLocation = layout.buildDirectory.file("reports/jacoco/$level/jacoco.csv")
    }
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    configureFor("unit", "test.exec")
}

tasks.register<JacocoReport>("jacocoIntegrationTestReport") {
    description = "Rapport de couverture des tests d'intégration."
    dependsOn(integrationTest)
    configureFor("integration", "integrationTest.exec")
}

// Couverture du code de l'API pendant les scénarios de bout en bout : l'API est lancée avec
// l'agent JaCoCo (voir TESTING.md), qui écrit build/jacoco/e2e.exec à son arrêt.
tasks.register<JacocoReport>("jacocoE2eReport") {
    description = "Rapport de couverture de l'API pendant les tests de bout en bout."
    configureFor("e2e", "e2e.exec")
}

tasks.register<JacocoReport>("jacocoAllTestsReport") {
    description = "Rapport de couverture cumulé des tests unitaires et d'intégration."
    dependsOn(tasks.test, integrationTest)
    configureFor("all", "test.exec")
    executionData.from(layout.buildDirectory.file("jacoco/integrationTest.exec"))
}

tasks.check {
    dependsOn("jacocoAllTestsReport")
}

// Tâche Sync plutôt qu'un copy {} dans doLast : compatible avec le cache de configuration.
tasks.register<Sync>("jacocoAgentPath") {
    description = "Affiche le chemin de l'agent JaCoCo à passer à la JVM (-javaagent)."
    group = "verification"
    val agentArchive: FileCollection = configurations["jacocoAgent"]
    from({ zipTree(agentArchive.singleFile) }) { include("jacocoagent.jar") }
    into(layout.buildDirectory.dir("jacoco-agent"))
    val agentJar = layout.buildDirectory.file("jacoco-agent/jacocoagent.jar")
    // Toujours exécutée : le chemin doit s'afficher même quand l'agent est déjà extrait.
    doNotTrackState("Affiche le chemin de l'agent à chaque appel")
    doLast { println(agentJar.get().asFile.absolutePath) }
}

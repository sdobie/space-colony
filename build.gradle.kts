plugins {
    application
    java
}

version = "0.6.0"

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.10.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "spacecolony.Main"
}

tasks.named<ProcessResources>("processResources") {
    inputs.property("version", project.version)
    filesMatching("spacecolony/version.properties") { expand("version" to project.version) }
}

tasks.named<Test>("test") {
    useJUnitPlatform()
    jvmArgs("-ea")
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.named<JavaExec>("run") {
    standardInput = System.`in`
    jvmArgs("-ea")
}

tasks.register<JavaExec>("render-demo") {
    group = "application"
    description = "Render one flat-map + sphere PNG per BodyType for visual inspection."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "spacecolony.render.RenderDemo"
}

/**
 * GUI play-test harness (Plan 4, Task 19 Step 4). Needs a desktop session: it shows a real
 * window and drives the real menus and dialogs. Screenshots land in build/playtest.
 */
tasks.register<JavaExec>("playTest") {
    group = "verification"
    description = "Drive the Swing UI through the Plan 4 manual play-test checklist."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.PlayTestDriver"
    jvmArgs("-ea")
}

tasks.register<JavaExec>("cacheCheck") {
    group = "verification"
    description = "Verify the per-body flat-map cache is invalidated on WorldReplaced."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.CacheDriver"
    jvmArgs("-ea")
}

tasks.register<JavaExec>("play") {
    group = "application"
    description = "Launch the game: splash, title screen, then a game (--seed N skips to a game)."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "spacecolony.SpaceColonyApp"
    standardInput = System.`in`
    jvmArgs("-ea")
    // `./gradlew play --debug` sets Gradle's own log level and never reaches the app, so
    // `-Pdebug` is the Gradle-side spelling of the app's --debug flag.
    if (project.hasProperty("debug")) args("--debug")
}

/**
 * Continuous play-tester: plays the real window one move per interval (a minute by default)
 * and checks invariants, conservation, the save round trip and a headless replay every move.
 */
tasks.register<JavaExec>("continuousPlayTest") {
    group = "verification"
    description = "Play the game continuously on a random seed and report rule violations."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.ContinuousPlayTester"
    jvmArgs("-ea")
}

/** Plan 16: how each play style fares on the road to space, without a window. */
tasks.register<JavaExec>("openingReport") {
    group = "verification"
    description = "Play many games of each style and report when the first launch comes."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.OpeningReport"
}

/** Plan 9: explorer survey, Resources section, ORE overlay and place-site yields. */
tasks.register<JavaExec>("surveyPlayTest") {
    group = "verification"
    description = "Survey Mars with an explorer and found a colony on its best ORE spot."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.SurveyDriver"
    jvmArgs("-ea")
}

/** Every ship class on the system map and in the left column, for screenshots. */
tasks.register<JavaExec>("shipGraphicsShot") {
    group = "verification"
    description = "Screenshot docked, orbiting and in-flight ships of every class."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.ShipGraphicsDriver"
    jvmArgs("-ea")
}

/** The resource and building icons in the panels and the build dialog, for screenshots. */
tasks.register<JavaExec>("iconsShot") {
    group = "verification"
    description = "Screenshot the icon set, a colony, a ship's cargo and the build dialog."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.IconsDriver"
    jvmArgs("-ea")
}

/** Plan 11's event consequences in the event strip and colony panel, for screenshots. */
tasks.register<JavaExec>("eventsShot") {
    group = "verification"
    description = "Screenshot one of each event and what it cost."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.EventsDriver"
    jvmArgs("-ea")
}

tasks.register<JavaExec>("debugPlayTest") {
    group = "verification"
    description = "Drive debug mode (Ctrl+D, overlay, step, inspector, log viewer) in the real window."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.DebugModeDriver"
    jvmArgs("-ea")
}

/**
 * Plan 6 startup play-test: splash, title, Options, the whole tutorial, Save As, Main Menu.
 * Options and saves live under build/playtest/startup, wiped at the start of each run.
 */
tasks.register<JavaExec>("startupPlayTest") {
    group = "verification"
    description = "Drive the real app from launch through the tutorial and back to the title."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.StartupDriver"
    jvmArgs("-ea")
    val dir = layout.buildDirectory.dir("playtest/startup").get().asFile
    systemProperty("spacecolony.savesDir", File(dir, "saves").absolutePath)
    systemProperty("spacecolony.optionsFile", File(dir, "options.properties").absolutePath)
    systemProperty("user.home", File(dir, "home").absolutePath)
    doFirst { dir.deleteRecursively(); dir.mkdirs() }
}

/** Plan 10: ship builds, lab and shipyard progress, the fuel plant. */
tasks.register<JavaExec>("shipsAndFuelShot") {
    group = "verification"
    description = "Screenshot a ship under construction, progress bars and badges, and a fuel plant."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.ShipsAndFuelDriver"
    jvmArgs("-ea")
}

/** Plan 12: days-left gauges, Next goal, auto-pause, supply routes, electrolysis plant. */
tasks.register<JavaExec>("funAndFlowShot") {
    group = "verification"
    description = "Screenshot days-left gauges, the Next goal readout, a supply route and the electrolysis plant."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.FunAndFlowDriver"
    jvmArgs("-ea")
}

/** Plan 13: a route ship waiting for fuel and the route form's fuel line. */
tasks.register<JavaExec>("routeFuelShot") {
    group = "verification"
    description = "Screenshot a route ship waiting for fuel and the route form's burn-against-made line."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.RouteFuelDriver"
    jvmArgs("-ea")
}

tasks.register<JavaExec>("deadEndShot") {
    group = "verification"
    description = "Screenshot a stuck Earth Hub with aid coming, a stuck outpost and a demolish warning."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.DeadEndDriver"
    jvmArgs("-ea")
}

tasks.register<JavaExec>("colonyShot") {
    group = "verification"
    description = "Screenshot and film the 3D colony view, and time its frames."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "spacecolony.playtest.ColonyViewDriver"
    jvmArgs("-ea")
}

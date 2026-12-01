plugins {
    java
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
}

val javaCardApiJar = providers.environmentVariable("JC_API_JAR")
    .orElse("C:/JavaCardKit/SDK/Tools/ChipPack/JAVACOS/lib/java_card_kit/3_0_5/lib/api_classic.jar")
val appletClasses = layout.buildDirectory.dir("applet-classes")
val compileApplet by tasks.registering(JavaCompile::class) {
    source = fileTree("applet/src") { include("**/*.java") }
    classpath = files(javaCardApiJar)
    destinationDirectory.set(appletClasses)
    sourceCompatibility = "1.7"
    targetCompatibility = "1.7"
    options.encoding = "UTF-8"
    options.isDebug = true
    options.debugOptions.debugLevel = "source,lines,vars"
    options.isFork = true
    options.forkOptions.executable = providers.environmentVariable("JC_JAVAC")
        .orElse("C:/JavaCardKit/SDK/Tools/JCIDE/builder/JDK/bin/javac.exe").get()
}

tasks.compileJava { dependsOn(compileApplet) }
tasks.register<Sync>("runtimeJars") {
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("runtime"))
}
application { mainClass.set("com.smarteshop.bridge.RuntimeWorker") }


tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

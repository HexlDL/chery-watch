import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun secretFromLocalOrEnv(name: String): String =
    localProperties.getProperty(name) ?: System.getenv(name) ?: ""

val generatedSecretsAssetsDir = layout.buildDirectory.dir("generated/sdkSecrets/assets").get().asFile

val generateSdkSecrets = tasks.register("generateSdkSecrets") {
    val ntspSecret = secretFromLocalOrEnv("NTSP_APP_SECRET")
    val stspSecret = secretFromLocalOrEnv("STSP_APP_SECRET")
    inputs.property("ntspAppSecret", ntspSecret)
    inputs.property("stspAppSecret", stspSecret)
    outputs.dir(generatedSecretsAssetsDir)
    doLast {
        val dir = outputs.files.singleFile
        dir.mkdirs()
        val ntsp = inputs.properties["ntspAppSecret"] as String
        val stsp = inputs.properties["stspAppSecret"] as String
        val n = ntsp.replace("\\", "\\\\").replace("\"", "\\\"")
        val s = stsp.replace("\\", "\\\\").replace("\"", "\\\"")
        File(dir, "sdk_secrets.json").writeText(
            "{\n" +
                "  \"ntsp_app_secret\": \"$n\",\n" +
                "  \"stsp_app_secret\": \"$s\"\n" +
                "}\n"
        )
    }
}

android {
    namespace = "com.hexl.chery.sdk"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 32

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    sourceSets["main"].assets.srcDir(generatedSecretsAssetsDir)

}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    implementation("androidx.webkit:webkit:1.12.1")

}
tasks.named("preBuild") { dependsOn(generateSdkSecrets) }
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(generateSdkSecrets)
}

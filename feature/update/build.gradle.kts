import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.lhacenmed.sona.feature.update"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        val push = firebaseConfig()
        buildConfigField("String", "FIREBASE_APP_ID", "\"${push["appId"].orEmpty()}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${push["apiKey"].orEmpty()}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${push["projectId"].orEmpty()}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${push["senderId"].orEmpty()}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:datastore"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.work.runtime)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/**
 * Push's Firebase config, read from the `google-services.json` the Firebase console gives, at the project's root - for the
 * release app, `com.lhacenmed.sona`. Without the file, a build has no push and finds updates by checking alone.
 */
fun firebaseConfig(): Map<String, String> {
    val file = rootProject.file("google-services.json").takeIf { it.exists() } ?: return emptyMap()
    @Suppress("UNCHECKED_CAST")
    val json = JsonSlurper().parse(file) as Map<String, Any?>
    val project = json["project_info"] as Map<String, Any?>
    val client = (json["client"] as List<Map<String, Any?>>).first {
        ((it["client_info"] as Map<*, *>)["android_client_info"] as Map<*, *>)["package_name"] == "com.lhacenmed.sona"
    }
    return mapOf(
        "appId" to (client["client_info"] as Map<*, *>)["mobilesdk_app_id"].toString(),
        "apiKey" to ((client["api_key"] as List<Map<*, *>>).first()["current_key"]).toString(),
        "projectId" to project["project_id"].toString(),
        "senderId" to project["project_number"].toString(),
    )
}

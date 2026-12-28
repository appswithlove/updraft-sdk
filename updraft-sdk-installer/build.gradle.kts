import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.maven.publish)
}

android {
    namespace = "com.appswithlove.updraft.installer"
    compileSdk = 36

    defaultConfig {
        minSdk = 23
    }

    compileOptions {
        targetCompatibility = JavaVersion.VERSION_11
        sourceCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    api(project(":updraft-core"))
    implementation(libs.core.ktx)
    implementation(libs.androidx.startup)
    implementation(libs.lifecycle.process)
    implementation(libs.kotlinx.coroutines.android)
}

mavenPublishing {
    publishToMavenCentral(automaticRelease = true)
    signAllPublications()
}

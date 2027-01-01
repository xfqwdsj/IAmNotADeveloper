import com.android.build.api.variant.HostTestBuilder
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.spotless)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    id("kotlin-parcelize")
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xexplicit-context-arguments")
        freeCompilerArgs.add("-Xname-based-destructuring=complete")
    }
}

android {
    val appId = "top.ltfan.notdeveloper"
    val keyStoreFile = file("key.p12")
    val keyPropertiesFile = file("key.properties")

    namespace = appId
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    val releaseSigning =
        if (keyStoreFile.exists() || keyPropertiesFile.exists()) {
            check(keyStoreFile.isFile && keyPropertiesFile.isFile) {
                "Release signing requires both app/key.p12 and app/key.properties"
            }
            val properties =
                Properties().apply {
                    keyPropertiesFile.inputStream().use { load(it) }
                }
            listOf("storePassword", "keyAlias", "keyPassword").forEach { name ->
                check(!properties.getProperty(name).isNullOrBlank()) {
                    "Missing release signing property: $name"
                }
            }
            signingConfigs.create("release") {
                storeFile = keyStoreFile
                storeType = "PKCS12"
                storePassword = properties.getProperty("storePassword")
                keyAlias = properties.getProperty("keyAlias")
                keyPassword = properties.getProperty("keyPassword")
            }
        } else {
            null
        }

    defaultConfig {
        applicationId = appId
        minSdk = 28
        targetSdk = 37
        versionName = "2.0.0-alpha01"
        versionCode = 14
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = releaseSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.jvmArgs("--enable-native-access=ALL-UNNAMED")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    beforeVariants(selector().all()) { variant ->
        variant.hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
}

dependencies {
    testImplementation(libs.kotlin.test)
    testImplementation(libs.sqlite.jdbc)
    implementation(libs.kotlin.reflect)
    implementation(libs.kotlinx.serialization.cbor)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtimeCompose)
    implementation(libs.splashscreen)
    implementation(libs.activity)
    implementation(libs.navigation.runtime)
    implementation(libs.navigation.ui)
    implementation(platform(libs.compose))
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(platform(libs.m3x.bom))
    ksp(platform(libs.m3x.bom))
    implementation(libs.m3x.material.bundle)
    implementation(libs.m3x.runtime)
    implementation(libs.m3x.settingsPage.core)
    implementation(libs.m3x.settingsPage.material)
    implementation(libs.m3x.settingsPage.datastore)
    ksp(libs.m3x.settingsPage.processor)
    implementation(libs.m3x.resource.compose)
    implementation(libs.m3x.datastore.compose)
    implementation(libs.m3x.datastore.core)
    ksp(libs.m3x.datastore.processor)
    implementation(libs.coil)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.room.ktx)
    implementation(libs.preference)
    ksp(libs.kaidl.compiler)
    implementation(libs.kaidl.runtime)
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
}

room {
    schemaDirectory("$projectDir/schemas")
}

spotless {
    kotlin {
        target("src/*/kotlin/**/*.kt")
        ktfmt().kotlinlangStyle()
    }
    kotlinGradle {
        ktfmt().kotlinlangStyle()
    }
}

plugins {
    kotlin("multiplatform") version "2.1.20"
}

group = "com.fi.shared"
version = "0.7.0"

repositories {
    mavenCentral()
}

kotlin {
    jvm()
    js(IR) {
        browser()
    }
    sourceSets {
        commonMain
        commonTest {
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

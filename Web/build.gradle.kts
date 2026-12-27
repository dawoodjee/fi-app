plugins {
    kotlin("multiplatform") version "2.1.20"
}

group = "com.fi.web"
version = "0.7.1"

repositories {
    mavenCentral()
}

kotlin {
    js(IR) {
        browser {
            commonWebpackConfig {
                outputFileName = "fi-web.js"
            }
        }
        binaries.executable()
    }
    sourceSets {
        jsMain {
            kotlin.srcDir("../SharedKotlin/src/commonMain/kotlin")
        }
    }
}

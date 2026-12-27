plugins {
    kotlin("js") version "2.1.20"
}

group = "com.fi.web"
version = "0.3.1"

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
}

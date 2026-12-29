plugins {
    id("com.android.application")
}

android {
    namespace = "org.pole.survey"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.pole.survey"
        minSdk = 23
        targetSdk = 28
        versionCode = 1
        versionName = "0.1"
    }
}

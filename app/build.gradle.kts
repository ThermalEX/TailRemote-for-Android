plugins { id("com.android.application") }

android {
    namespace = "dev.thermalex.deskshell"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.thermalex.deskshell"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            // 测试版用独立包名，和以后的正式版互不影响，可以同时安装
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            // 测试签名放在仓库外，路径由环境变量给出；没有就用本机默认的 debug 签名
            System.getenv("TEST_KEYSTORE")?.let { path ->
                signingConfig = signingConfigs.create("test") {
                    storeFile = file(path)
                    storePassword = "android"
                    keyAlias = "androiddebugkey"
                    keyPassword = "android"
                }
            }
        }
        release { isMinifyEnabled = false }
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // 只用它的 addDocumentStartJavaScript：在网页脚本运行前、只对指定来源注入 inject.js
    implementation("androidx.webkit:webkit:1.18.0")
    testImplementation("junit:junit:4.13.2")
}

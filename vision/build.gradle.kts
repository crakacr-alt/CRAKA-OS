import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.DefaultTask
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application)
}

extensions.configure<ApplicationExtension> {
    namespace = "io.craka.os.vision"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "io.craka.os.vision"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0-preview"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // MediaPipe maps the stock model directly from the APK asset.
    androidResources { noCompress += "tflite" }
    buildTypes {
        release { isMinifyEnabled = false }
    }
}

dependencies {
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.camera:camera-core:1.5.2")
    implementation("androidx.camera:camera-camera2:1.5.2")
    implementation("androidx.camera:camera-lifecycle:1.5.2")
    implementation("androidx.camera:camera-view:1.5.2")
    implementation("com.google.mediapipe:tasks-vision:0.10.32")
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.17.0")
    testImplementation(libs.junit)
}

abstract class VerifyVisionManifest : DefaultTask() {
    @get:InputFile
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun verify() {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val root = factory.newDocumentBuilder().parse(manifest.get().asFile).documentElement
        val forbidden = setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.ACCESS_LOCAL_NETWORK", "android.permission.RECORD_AUDIO")
        val nodes = root.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as org.w3c.dom.Element
            if (node.tagName.startsWith("uses-permission")) {
                check(node.getAttribute("android:name") !in forbidden) { "Vision must not acquire network or audio access" }
            }
        }
        check(!root.hasAttribute("android:sharedUserId")) { "Vision must have its own UID" }
        val app = root.getElementsByTagName("application").item(0) as org.w3c.dom.Element
        check(app.getAttribute("android:allowBackup") == "false")
        val providers = root.getElementsByTagName("provider")
        for (i in 0 until providers.length) {
            check((providers.item(i) as org.w3c.dom.Element).getAttribute("android:exported") == "false")
        }
    }
}

extensions.getByType<ApplicationAndroidComponentsExtension>().let { components ->
    components.onVariants(components.selector().all()) { variant ->
        val capital = variant.name.replaceFirstChar { it.uppercase() }
        val verify = tasks.register<VerifyVisionManifest>("verify${capital}VisionPrivacy") {
            manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        }
        tasks.configureEach {
            if (name == "assemble$capital" || name == "check") dependsOn(verify)
        }
    }

}

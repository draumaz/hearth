import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing from the gitignored keystore.properties at the repo root. Without it,
// release builds are left unsigned so the project still builds on other machines.
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f ->
    Properties().apply { f.inputStream().use { load(it) } }
}

android {
    namespace = "xyz.draumaz.hearth"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "xyz.draumaz.hearth"
        // 30 for VibrationEffect compositions (the thud, rise and spin haptics) and
        // RenderNode outlines from paths, which the glass needs.
        minSdk = 30
        targetSdk = 37
        versionCode = 3
        versionName = "1.0.2"
    }

    signingConfigs {
        if (keystoreProps != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (keystoreProps != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.animation.ExperimentalSharedTransitionApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
        )
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.window)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.material.color.utilities)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    // Flow <-> java.util.concurrent.Flow.Publisher, for the device controls service.
    implementation(libs.kotlinx.coroutines.jdk9)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.androidx.concurrent.futures.ktx)
    implementation(libs.zxing)
    implementation(libs.play.services.wearable)

    testImplementation(libs.junit)
}

// Android 17 SystemUI looks up an AnimatedVectorDrawable's animators in its own theme.
// AnimationDrawable can load all its frames from our package instead. Generate both
// directions from the same vectors, so they agree exactly at rest and after a reversal.
@CacheableTask
abstract class GenerateTileIcons : DefaultTask() {
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = output.get().asFile.resolve("drawable").apply { mkdirs() }
        val ns = """xmlns:android="http://schemas.android.com/apk/res/android""""
        fun sequence(name: String, steps: Int, duration: Int, draw: (Double, Double) -> String) {
            fun frame(i: Int, t: Double, bounce: Double = 0.0, stretch: Double = bounce) {
                val body = draw(t, bounce)
                // Keep the threshold planted as the door compresses and rebounds.
                val icon = if (name == "door") {
                    """<group android:pivotY="21" android:scaleY="${1 + 0.075 * stretch}">$body</group>"""
                } else body
                dir.resolve("qs_${name}_$i.xml").writeText(
                    """<vector $ns android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">
                       ${icon}
                       </vector>"""
                )
            }
            for (i in 0..steps) frame(i, i.toDouble() / steps)
            for ((state, order) in listOf("on" to (0..steps), "off" to (steps downTo 0))) {
                // A single still frame primes SystemUI, which skips the first Animatable
                // it sees when the shade opens. The first actual tap then plays normally.
                fun frames(suffix: String, indices: Iterable<Int>) {
                    val items = indices.joinToString("\n") {
                        """<item android:duration="$duration" android:drawable="@drawable/qs_${name}_$it" />"""
                    }
                    dir.resolve("qs_${name}_$state$suffix.xml").writeText(
                        """<animation-list $ns android:oneshot="true">$items</animation-list>"""
                    )
                }
                frames("", listOf(order.last))
                // Keep the new state throughout the recoil. Only the geometry springs back.
                val end = order.last.toDouble() / steps
                val recoil = listOf(0.58, 1.0, 0.75, 0.26, -0.12, -0.08)
                val tail = recoil.mapIndexed { index, amount ->
                    val id = steps + 1 + index + if (state == "on") recoil.size else 0
                    frame(id, end, if (state == "on") amount else -amount)
                    id
                }
                // The swing frames are shared in reverse. Only the first three moving
                // frames need direction-specific copies for the wind-up.
                val swing = if (name == "door") {
                    val start = steps + 1 + 2 * recoil.size + if (state == "on") 0 else 3
                    order.mapIndexed { index, source ->
                        if (index !in 1..3) return@mapIndexed source
                        val id = start + index - 1
                        val amount = if (index == 2) 1.0 else 0.5
                        frame(id, source.toDouble() / steps, stretch = if (state == "on") -amount else amount)
                        id
                    }
                } else order.toList()
                frames("_motion", swing + tail + order.last)
            }
        }

        sequence("door", 15, 24) { t, bounce ->
            // Project a left-hinged panel from 0 to 70 degrees, including the knob cutout.
            val angle = Math.toRadians(70 * t * t * (3 - 2 * t) +
                if (t == 0.0) 8 * (-bounce).coerceAtLeast(0.0) else 5 * bounce)
            fun scale(x: Double) = 1 / (1 + x * Math.sin(angle) / 43.2)
            fun x(d: Double) = 5 + d * Math.cos(angle) * scale(d)
            val right = x(14.0)
            val top = 12 - 9 * scale(14.0)
            val r = (right - 5) / 7
            val knob = r / 2
            """<path android:fillColor="#FFFFFFFF" android:fillAlpha="${1 - 0.48*t}" android:fillType="evenOdd"
                   android:pathData="M5,20 V5 Q5,3 7,3 H17 Q19,3 19,5 V20 Z M7,20 V5 H17 V20 Z" />
               <path android:fillColor="#FFFFFFFF" android:pathData="M4,19 H20 A1,1 0,0 1,20 21 H4 A1,1 0,0 1,4 19 Z" />
               <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd"
                   android:pathData="M5,5 Q5,3 ${5+r},${3+(top-3)/7} L${right-r},${top-(top-3)/7} Q$right,$top $right,${top+2} V${24-top} L5,21 Z
                   M${x(9.0)-knob},12 a$knob,1 0,1 0,${2*knob} 0 a$knob,1 0,1 0,${-2*knob} 0" />"""
        }

        sequence("bulb", 12, 26) { t, bounce ->
            val scale = 1 + 0.05 * bounce
            val glass = "M9,17 C9,14 6,14 6,10 A6,6 0,1 1,18 10 C18,14 15,14 15,17 Z"
            """<group android:pivotX="12" android:pivotY="12" android:scaleX="$scale" android:scaleY="$scale">
               <path android:strokeColor="#FFFFFFFF" android:strokeLineJoin="round" android:strokeWidth="1.8"
                   android:pathData="$glass" />
               <path android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:strokeLineCap="round"
                   android:pathData="M10,20 H14 M11.5,22 H12.5" />
               <group>
                   <clip-path android:pathData="$glass" />
                   <path android:fillColor="#FFFFFFFF" android:pathData="M5,${17 - 14 * (t*1.3).coerceAtMost(1.0)} H19 V17 H5 Z" />
               </group>
               <path android:strokeColor="#FFFFFFFF" android:strokeAlpha="${(t*3-2).coerceAtLeast(0.0)}"
                   android:strokeWidth="1.7" android:strokeLineCap="round"
                   android:pathData="M1.5,10 H3 M21,10 H22.5 M4,3 L5.1,4.1 M20,3 L18.9,4.1 M4,17 L5.1,15.9 M20,17 L18.9,15.9" />
               </group>"""
        }

        sequence("lamp", 12, 26) { t, bounce ->
            // The shade rocks around the top of the stem. The base stays planted.
            val shade = "M7,3 H17 Q18,3 18.4,4 L21.5,12 Q22,13.5 20.4,13.5 H3.6 Q2,13.5 2.5,12 L5.6,4 Q6,3 7,3 Z"
            """<path android:fillColor="#FFFFFFFF" android:pathData="M10.8,13 H13.2 V19 H16 Q17.5,19 17.5,21 Q17.5,22 16.5,22 H7.5 Q6.5,22 6.5,21 Q6.5,19 8,19 H10.8 Z M16.4,13 H17.6 V16 A1.2,1.2 0,1 1,16.4 16 Z" />
               <group android:pivotX="12" android:pivotY="13" android:rotation="${4.5 * bounce}">
                   <path android:strokeColor="#FFFFFFFF" android:strokeWidth="1.7" android:pathData="$shade" />
                   <clip-path android:pathData="$shade" />
                   <path android:fillColor="#FFFFFFFF" android:pathData="M1,${13.5 - 11 * t} H23 V14 H1 Z" />
               </group>"""
        }

        sequence("fairy", 10, 30) { t, bounce ->
            val wire = """<group android:pivotY="4" android:scaleY="${1 + 0.075 * bounce}">
                <path android:strokeColor="#FFFFFFFF" android:strokeWidth="1.65" android:strokeLineCap="round"
                android:pathData="M1,4 Q12,13 23,4 M3,5.5 V9 M7.5,7.7 V13 M12,8.5 V11 M16.5,7.7 V13 M21,5.5 V9" />"""
            // Alternate across the strand, with a brief swell as each bulb lights.
            val bulbs = listOf(0, 3, 1, 4, 2).mapIndexed { i, order ->
                val p = (t*5 - order).coerceIn(0.0, 1.0)
                val y = listOf(11, 15, 13, 15, 11)[i]
                val ry = 2.2 + 0.4*p + 1.1*4*p*(1-p)
                """<path android:fillColor="#FFFFFFFF" android:fillAlpha="${0.32 + 0.68*p}"
                    android:pathData="M${1 + i*4.5},$y a2,$ry 0,1 0,4 0 a2,$ry 0,1 0,-4 0" />"""
            }
            wire + bulbs.joinToString("\n") + "</group>"
        }
    }
}

androidComponents.onVariants { variant ->
    val icons = tasks.register<GenerateTileIcons>("generate${variant.name.replaceFirstChar { it.uppercase() }}TileIcons")
    variant.sources.res?.addGeneratedSourceDirectory(icons, GenerateTileIcons::output)
}

import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "it.example.docscan"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.example.docscan"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            // Obbligatorio insieme a isMinifyEnabled: senza, R8 riduce il codice
            // ma lascia dentro tutte le risorse, comprese quelle irraggiungibili.
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
    }

    // L'app ha un selettore di lingua nelle impostazioni, quindi cambia la
    // lingua a runtime. Di norma un App Bundle installa solo le lingue di
    // sistema del telefono: chi ha il telefono in inglese e sceglie l'italiano
    // nell'app non troverebbe le stringhe italiane, mai scaricate. Con tutte le
    // lingue nel bundle il selettore funziona sempre, al costo di qualche
    // decina di kilobyte.
    bundle {
        language {
            enableSplit = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// I test girano sul computer e creano immagini con ImageIO, che fa parte di Java
// ma non di Android. Qui si dà al compilatore dei soli test tutta la libreria di
// Java; il codice dell'app continua a vedere solo quella di Android.
tasks.withType<KotlinCompile>().configureEach {
    if (name.endsWith("UnitTestKotlin")) compilerOptions.noJdk.set(false)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")

    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    // Transizioni. Arriva già con material3, ma dichiararla rende chiaro che il
    // progetto la usa.
    implementation("androidx.compose.animation:animation")
    // Serve per le icone fuori dal set base (Folder, ContentCopy, Download...).
    implementation("androidx.compose.material:material-icons-extended")

    // Acquisizione: interfaccia propria, rilevamento dei bordi, raddrizzamento,
    // pagine in JPEG. Gira tramite Google Play services e il modulo si scarica
    // al primo uso, ma le immagini non lasciano il dispositivo.
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")

    // OCR con il modello incluso nell'APK, quindi senza rete.
    implementation("com.google.mlkit:text-recognition:16.0.1")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Blocco dell'app con impronta, volto o PIN del telefono, su tutte le
    // versioni di Android supportate.
    implementation("androidx.biometric:biometric:1.1.0")
    // biometric porta con sé fragment 1.2.5, che rifiuta i codici di richiesta
    // usati da activity 1.9 per aprire scanner e selettori. Senza questa riga
    // l'app si chiuderebbe al primo tocco su "Scansiona".
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    testImplementation("junit:junit:4.13.2")
}

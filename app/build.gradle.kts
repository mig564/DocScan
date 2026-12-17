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
    // lingua a runtime. Per impostazione predefinita un App Bundle scarica solo
    // le lingue di sistema del telefono: chi ha il telefono in inglese e
    // sceglie l'italiano nell'app troverebbe le stringhe non tradotte, perché
    // quelle risorse non sono mai state scaricate. Tenendo tutte le lingue
    // dentro il bundle il selettore funziona sempre — costa qualche decina di
    // chilobyte, che con due sole lingue è niente.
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

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")

    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    // Transizioni: material3 la porta già di suo, ma dichiararla rende
    // esplicito che il progetto la usa.
    implementation("androidx.compose.animation:animation")
    // Serve per le icone fuori dal set base (Folder, ContentCopy, Download...).
    implementation("androidx.compose.material:material-icons-extended")

    // Acquisizione: UI propria, rilevamento bordi, deskew, pagine in JPEG.
    // Gira via Google Play services; il modulo si scarica al primo uso, ma le
    // immagini non lasciano il dispositivo.
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")

    // OCR con modello bundled nell'APK: nessuna rete.
    implementation("com.google.mlkit:text-recognition:16.0.1")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Blocco dell'app con impronta, volto o PIN del telefono, su tutte le
    // versioni di Android supportate.
    implementation("androidx.biometric:biometric:1.1.0")
    // biometric porta con sé fragment 1.2.5, che rifiuta i codici di richiesta
    // usati da activity 1.9 per lanciare scanner e selettori: senza questa
    // riga l'app si chiuderebbe al primo tocco su "Scansiona".
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    testImplementation("junit:junit:4.13.2")
}

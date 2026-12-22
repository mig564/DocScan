// Build di root: dichiara i plugin senza applicarli.
// Le tre versioni Kotlin devono coincidere, perché i plugin Compose e
// serialization fanno parte della toolchain Kotlin 2.x. Versioni diverse sono
// la causa più frequente di una sync fallita.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.20" apply false
}

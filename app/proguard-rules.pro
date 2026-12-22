# kotlinx.serialization. Senza queste regole le classi @Serializable si rompono
# solo nelle build release con minify attivo, quindi in debug non si vede.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# Solo data/, l'unico package con classi @Serializable. Una regola su tutto
# it.example.docscan.** terrebbe oltre cento classi senza motivo.
-keepclassmembers class it.example.docscan.data.** {
    *** Companion;
}
-keepclasseswithmembers class it.example.docscan.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class it.example.docscan.data.**$$serializer { *; }

# ML Kit e Play services portano le proprie regole ProGuard dentro l'AAR
# (consumer-rules.pro), applicate in automatico. Ripeterle qui non serve, e
# una regola generica su com.google.mlkit.** terrebbe oltre cento classi.
# Se in una build di release l'OCR smette di funzionare, guardare qui.

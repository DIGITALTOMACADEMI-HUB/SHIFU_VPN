# Le moteur Xray (Go) appelle ces classes par leur nom depuis le code natif : ne jamais les renommer.
-keep class go.** { *; }
-keep class libv2ray.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn go.**
-dontwarn libv2ray.**

# Profil SSH (sshlib / Trilead)
-keep class com.trilead.ssh2.** { *; }
-dontwarn com.trilead.ssh2.**
-dontwarn com.google.crypto.tink.**
-dontwarn org.connectbot.**
-dontwarn com.jcraft.jzlib.**

# Évite les erreurs R8 « Missing classes » (bibliothèques Java 17 / Kotlin récentes)
-dontwarn kotlin.**
-dontwarn kotlinx.**
-dontwarn javax.**
-dontwarn java.lang.invoke.**
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn sun.**
-ignorewarnings

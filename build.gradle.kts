// Kök build dosyası: eklentileri burada yalnızca "tanıtırız" (apply false),
// asıl uygulama app/build.gradle.kts içinde etkinleştirilir.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

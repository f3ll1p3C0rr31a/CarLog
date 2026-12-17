plugins {
    alias(libs.plugins.android.application) apply false
    // O AGP 9 já compila Kotlin sozinho; declarar o plugin do Compose aqui
    // também fixa a versão do Kotlin usada no projeto inteiro.
    alias(libs.plugins.kotlin.compose) apply false
}

package com.fellipecorreia.carlog.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Petrol = Color(0xFF1F4E5F)
private val PetrolLight = Color(0xFF8CCFE4)
private val Amber = Color(0xFFB86E00)
private val AmberLight = Color(0xFFFFB960)

private val LightColors = lightColorScheme(
    primary = Petrol,
    secondary = Amber,
)

private val DarkColors = darkColorScheme(
    primary = PetrolLight,
    secondary = AmberLight,
)

/**
 * No Android 12+ usa as cores do papel de parede (Material You); antes disso,
 * a paleta fixa do app.
 */
@Composable
fun CarLogTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

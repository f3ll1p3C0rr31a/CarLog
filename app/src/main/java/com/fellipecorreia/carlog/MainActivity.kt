package com.fellipecorreia.carlog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.fellipecorreia.carlog.ui.garage.GarageScreen
import com.fellipecorreia.carlog.ui.theme.CarLogTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CarLogTheme {
                GarageScreen()
            }
        }
    }
}

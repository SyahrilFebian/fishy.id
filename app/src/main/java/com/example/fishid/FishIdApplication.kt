package com.example.fishid

import android.app.Application
import com.example.fishid.di.FishIdAppContainer

class FishIdApplication : Application() {
    val container: FishIdAppContainer by lazy {
        FishIdAppContainer(this)
    }
}

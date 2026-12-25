package com.camarasc.phone.app

import android.app.Application

class CamaraApplication : Application() {
    /** Uno solo para toda la app: la pantalla puede cerrarse y volver sin cortar la transmisión. */
    val controller by lazy { PhoneController(this) }
}

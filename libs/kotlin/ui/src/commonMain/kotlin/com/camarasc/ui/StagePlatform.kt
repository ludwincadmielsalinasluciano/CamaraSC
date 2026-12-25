package com.camarasc.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontFamily

/** Tipografía general de la interfaz. */
expect val StageUiFont: FontFamily

/** Tipografía técnica (tipo DIN) para medidas: las cifras no "bailan". */
expect val StageNumberFont: FontFamily

/** Deja la imagen lista para dibujarse muchas veces sin volver a copiarla a la tarjeta gráfica. */
internal expect fun ImageBitmap.freeze(): ImageBitmap

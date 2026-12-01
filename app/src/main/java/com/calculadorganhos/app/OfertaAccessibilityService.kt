package com.calculadorganhos.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class OfertaAccessibilityService : AccessibilityService() {

    companion object {
        const val PREFS_NAME = "calculador_ganhos_prefs"
        const val KEY_MIN_KM = "min_km"
        const val KEY_MIN_HORA = "min_hora"
        const val KEY_MIN_MINUTO = "min_minuto"

        private const val DEFAULT_MIN_KM = 1.50
        private const val DEFAULT_MIN_HORA = 26.00
        private const val DEFAULT_MIN_MINUTO = 0.40
        private const val INTERVALO_LEITURA_MS = 600L

        private val PACOTES_PERMITIDOS = setOf(
            "com.ubercab.driver",
            "com.sdu.didi.psnger",
            "com.didi.global.passtravel",
            "com.xiaojukeji.didi.global.customer",
            "com.didi.driver.brazil",
            "com.didi.driver",
            "br.com.99app",
            "com.99taxi.driver"
        )

        @Volatile
        var ultimaLeitura: String = "Aguardando oferta na tela (Uber / 99 / 99Food)..."

        fun getMinKm(context: Context): Double =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MIN_KM, null)?.replace(",", ".")?.toDoubleOrNull() ?: DEFAULT_MIN_KM

        fun getMinHora(context: Context): Double =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MIN_HORA, null

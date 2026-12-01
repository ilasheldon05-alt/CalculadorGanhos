package com.calculadorganhos.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var textoUltimaLeitura: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val minKm = OfertaAccessibilityService.MIN_KM
        val minHora = OfertaAccessibilityService.MIN_HORA
        val minMinuto = OfertaAccessibilityService.MIN_MINUTO

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#121212")) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
        }

        fun label(txt: String, size: Float = 16f, bold: Boolean = false) = TextView(this).apply {
            text = txt
            textSize = size
            setTextColor(Color.WHITE)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 14, 0, 8)
        }

        fun input(hintTxt: String) = EditText(this).apply {
            hint = hintTxt
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setPadding(24, 22, 24, 22)
        }

        fun card() = TextView(this).apply {
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 12) }
        }

        box.addView(label("Calculadora de Ganhos", 24f, true))

        box.addView(Button(this).apply {
            text = "1. ATIVAR ACESSIBILIDADE (LER T

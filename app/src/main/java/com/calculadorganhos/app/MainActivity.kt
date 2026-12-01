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

    private val minimoPorKm = OfertaAccessibilityService.MIN_KM
    private val minimoPorHora = OfertaAccessibilityService.MIN_HORA
    private val minimoPorMinuto = OfertaAccessibilityService.MIN_MINUTO
    private lateinit var textoUltimaLeitura: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
        }

        fun criarRotulo(texto: String, tamanho: Float = 16f, negrito: Boolean = false): TextView {
            return TextView(this).apply {
                text = texto
                textSize = tamanho
                setTextColor(Color.WHITE)
                if (negrito) {
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }
                setPadding(0, 16, 0, 8)
            }
        }

        fun criarCampoNumero(dica: String): EditText {
            return EditText(this).apply {
                hint = dica
                setHintTextColor(Color.GRAY)
                setTextColor

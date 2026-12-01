package com.calculadorganhos.app

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val textView = TextView(this)
        textView.text = "Calculador de Ganhos"
        textView.textSize = 24f
        textView.setPadding(32, 64, 32, 32)
        setContentView(textView)
    }
}

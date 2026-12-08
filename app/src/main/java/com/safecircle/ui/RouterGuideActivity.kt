package com.safecircle.ui

import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.safecircle.R

/**
 * Optional router setup guide, as its own screen so the steps are readable and copyable.
 * The dialog wrapper is used from the Protect tab; this activity exists for the widget
 * and for deep links from the docs.
 */
class RouterGuideActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_router_guide)
        findViewById<Button>(R.id.btnCloseRouter)?.setOnClickListener { finish() }
        findViewById<Button>(R.id.btnCopyDns)?.setOnClickListener {
            RouterGuideDialog.copyDns(this)
        }
    }
}

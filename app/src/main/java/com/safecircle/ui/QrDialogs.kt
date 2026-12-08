package com.safecircle.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.safecircle.R

/**
 * Shows a QR code plus the raw string underneath.
 *
 * The raw string matters: a cracked camera, a projector, or a phone with a broken
 * back-light should never be the reason two friends cannot pair. The string is also
 * copy-pasteable, which is what most people will actually do.
 */
object QrDialogs {

    fun show(context: Context, payload: String, title: String) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_show_qr, null)
        view.findViewById<TextView>(R.id.tvQrTitle).text = title
        view.findViewById<TextView>(R.id.tvQrString).text = payload
        val size = context.resources.getDimensionPixelSize(R.dimen.qr_size)
        val bitmap = QrCode.render(payload, size)
        if (bitmap != null) {
            view.findViewById<ImageView>(R.id.ivQr).setImageBitmap(bitmap)
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setView(view)
            .setPositiveButton(R.string.close, null)
            .create()
        view.findViewById<android.widget.Button>(R.id.btnCopyQr).setOnClickListener {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SafeCircle", payload))
            Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
        }
        dialog.show()
    }
}

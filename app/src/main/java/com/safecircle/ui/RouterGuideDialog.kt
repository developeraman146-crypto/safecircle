package com.safecircle.ui

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.safecircle.R
import com.safecircle.security.FamilyResolver

/**
 * Optional router guide. Shown as a full-width dialog; copy actions put the resolver
 * hostname and the two plain-DNS addresses on the clipboard so nobody has to retype them.
 */
object RouterGuideDialog {

    fun show(context: Context) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_router_guide, null)
        val dialog: Dialog = MaterialAlertDialogBuilder(context)
            .setView(view)
            .create()

        view.findViewById<android.widget.Button>(R.id.btnCopyDns).setOnClickListener {
            copyDns(context)
        }
        view.findViewById<android.widget.Button>(R.id.btnCloseRouter).setOnClickListener { dialog.dismiss() }

        dialog.show()
    }

    /** Puts the audited resolver names and addresses on the clipboard. */
    fun copyDns(context: Context) {
        val text = buildString {
            appendLine("${FamilyResolver.CLOUDFLARE_FAMILIES.labelEn}: ${FamilyResolver.CLOUDFLARE_FAMILIES.hostname} (1.1.1.3, 1.0.0.3)")
            append("${FamilyResolver.CLEANBROWSING_FAMILY.labelEn}: ${FamilyResolver.CLEANBROWSING_FAMILY.hostname}")
        }
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("SafeCircle DNS", text))
        Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
    }
}

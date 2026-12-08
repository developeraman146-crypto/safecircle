package com.safecircle.ui

import android.content.Context
import android.view.LayoutInflater
import android.widget.RadioButton
import android.widget.RadioGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.safecircle.R
import com.safecircle.core.AppLanguage
import com.safecircle.core.Intervention
import com.safecircle.core.Plan
import com.safecircle.core.SettingsKeys
import com.safecircle.data.CircleRepository

/**
 * The when-then plan picker.
 *
 * The default ([Plan.DEFAULT_ACTION_KEY] = splash cold water) is pre-selected, so a user
 * who opens this dialog and immediately saves still ends up with a working plan. That is
 * deliberate: at 2am, "good enough already set up" beats "empty field".
 */
object PlanDialog {

    fun show(context: Context, onSaved: () -> Unit) {
        val repo = CircleRepository(context)
        val inflater = LayoutInflater.from(context)
        val view = inflater.inflate(R.layout.dialog_plan_edit, null)
        val group = view.findViewById<RadioGroup>(R.id.rgActions)
        val current = repo.plan.get()
        val language = AppLanguage.fromCode(repo.settings.get(SettingsKeys.LANGUAGE))

        for ((index, item) in Intervention.ALL.withIndex()) {
            val rb = RadioButton(context).apply {
                id = 1000 + index
                text = if (language == AppLanguage.BENGALI) item.titleBn else item.titleEn
                textSize = 17f
                minHeight = context.resources.getDimensionPixelSize(R.dimen.touch_min)
                isChecked = item.key == current.whenThen
                tag = item.key
            }
            group.addView(rb)
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.home_plan_title)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                val checked = view.findViewById<RadioGroup>(R.id.rgActions).checkedRadioButtonId
                val selected = (view.findViewById<RadioGroup>(R.id.rgActions)
                    .findViewById<RadioButton>(checked)?.tag as? String) ?: Plan.DEFAULT_ACTION_KEY
                repo.plan.save(current.copy(whenThen = selected))
                onSaved()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

package com.project1.psira

import android.app.Activity
import android.view.View
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.project1.psira.error.PsiRaError
import com.project1.psira.error.PsiRaLogger

/**
 * Standardized UI error presentation for PsiRa Android screens.
 * Ensures every failure displays a particular error message, its unique [PsiRaError.code],
 * and an actionable recovery option instead of silent catches or raw exception strings.
 */
object PsiRaErrorDialogs {

    fun showDialog(
        activity: Activity,
        error: PsiRaError,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        PsiRaLogger.error("UI", error, activity::class.java.simpleName)

        activity.runOnUiThread {
            val builder = MaterialAlertDialogBuilder(activity)
                .setTitle("${error.title} (${error.code})")
                .setMessage("${error.userMessage}\n\n${error.recoveryHint}")
                .setNegativeButton("Dismiss", null)

            if (actionLabel != null && onAction != null) {
                builder.setPositiveButton(actionLabel) { _, _ -> onAction() }
            }
            builder.show()
        }
    }

    fun showSnackbar(
        anchorView: View,
        error: PsiRaError,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        PsiRaLogger.warn("UI", "Snackbar error", error)
        val snackbar = Snackbar.make(
            anchorView,
            "[${error.code}] ${error.userMessage}",
            if (actionLabel != null) Snackbar.LENGTH_LONG else Snackbar.LENGTH_SHORT
        )
        if (actionLabel != null && onAction != null) {
            snackbar.setAction(actionLabel) { onAction() }
        }
        snackbar.show()
    }
}

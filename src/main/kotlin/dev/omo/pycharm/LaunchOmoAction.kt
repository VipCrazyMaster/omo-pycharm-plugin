package dev.omo.pycharm

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service

/**
 * Tools | Launch OMO Standalone. Opens the OMO terminal tab or focuses the existing one.
 */
class LaunchOmoAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        project.service<OmoTerminalService>().launchOrFocus()
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project?.isDisposed == false
    }
}

package dev.omo.pycharm

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.ui.content.ContentFactory
import javax.swing.JPanel

/**
 * Click-catcher for the right-stripe OMO icon. It owns no UI: the window is shown,
 * the launch is triggered, and the window hides immediately. Merely opening the
 * project does not launch the TUI.
 */
class OmoToolWindowFactory : ToolWindowFactory {

    override fun shouldBeAvailable(project: Project): Boolean = true

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val content = ContentFactory.getInstance().createContent(JPanel(), "", false)
        toolWindow.contentManager.addContent(content)

        if (toolWindow.isVisible) {
            toolWindow.hide()
        }

        project.messageBus.connect(toolWindow.disposable).subscribe(
            ToolWindowManagerListener.TOPIC,
            object : ToolWindowManagerListener {
                override fun toolWindowShown(window: ToolWindow) {
                    if (window.id == "OMO") {
                        project.service<OmoTerminalService>().launchOrFocus()
                        window.hide()
                    }
                }
            }
        )
    }
}

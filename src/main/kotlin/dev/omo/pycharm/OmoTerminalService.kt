package dev.omo.pycharm

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.util.EnvironmentUtil
import dev.omo.pycharm.launcher.OmoInstallation
import dev.omo.pycharm.launcher.OmoLauncherResolver
import dev.omo.pycharm.launcher.OmoResolution
import dev.omo.pycharm.launcher.OmoSettings
import dev.omo.pycharm.launcher.OmoSettingsStore
import dev.omo.pycharm.terminal.OmoTerminalFileEditorProvider
import dev.omo.pycharm.terminal.OmoTerminalVirtualFile
import org.jetbrains.plugins.terminal.ShellTerminalWidget
import org.jetbrains.plugins.terminal.TerminalView

/**
 * Owns the single OMO terminal tab per project.
 *
 * First click resolves the engine off the EDT, creates the shell widget at the project
 * root, wraps it in an editor tab, and runs the TUI argv. Later clicks focus that tab.
 * Creating a tool window or opening the project never launches anything on its own.
 */
@Service(Service.Level.PROJECT)
class OmoTerminalService(private val project: Project) {

    private var terminalFile: OmoTerminalVirtualFile? = null
    private var terminalWidget: ShellTerminalWidget? = null

    @Volatile
    private var resolving = false

    fun launchOrFocus() {
        if (project.isDisposed) return

        val existingFile = terminalFile
        val existingWidget = terminalWidget
        if (existingFile != null && existingWidget != null &&
            FileEditorManager.getInstance(project).isFileOpen(existingFile)
        ) {
            FileEditorManager.getInstance(project).openFile(existingFile, true)
            return
        }

        if (resolving) return
        resolving = true

        val settings = OmoSettingsStore.load()
        ApplicationManager.getApplication().executeOnPooledThread {
            val resolution = try {
                resolver().resolve(settings)
            } catch (t: Throwable) {
                OmoResolution.Failure("OMO launcher resolution failed: ${t.message ?: t.toString()}")
            }
            ApplicationManager.getApplication().invokeLater {
                resolving = false
                if (project.isDisposed) return@invokeLater
                when (resolution) {
                    is OmoResolution.Failure -> notifyError(resolution.message)
                    is OmoResolution.Success -> openTerminal(resolution.installation, settings)
                }
            }
        }
    }

    private fun openTerminal(installation: OmoInstallation, settings: OmoSettings) {
        val workingDirectory = settings.resolveWorkingDirectory(
            project.basePath,
            System.getProperty("user.home")
        )
        val spec = resolver().buildLaunchSpec(installation, settings, workingDirectory)

        @Suppress("DEPRECATION")
        val widget = TerminalView.getInstance(project)
            .createLocalShellWidget(workingDirectory, "OMO")

        val file = OmoTerminalVirtualFile()
        OmoTerminalFileEditorProvider.register(file, widget)

        val oldFile = terminalFile
        val oldWidget = terminalWidget
        if (oldWidget != null && oldWidget !== widget) {
            if (oldFile != null) {
                OmoTerminalFileEditorProvider.unregister(oldFile)
            }
            oldWidget.dispose()
        }
        terminalFile = file
        terminalWidget = widget

        FileEditorManager.getInstance(project).openFile(file, true)
        widget.executeCommand(spec.toShellCommand())
    }

    private fun notifyError(message: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("OMO Standalone")
            .createNotification("OMO Standalone", message, NotificationType.ERROR)
            .notify(project)
    }

    private fun resolver(): OmoLauncherResolver {
        val path = EnvironmentUtil.getValue("PATH") ?: System.getenv("PATH")
        return OmoLauncherResolver(pathEnv = path)
    }
}

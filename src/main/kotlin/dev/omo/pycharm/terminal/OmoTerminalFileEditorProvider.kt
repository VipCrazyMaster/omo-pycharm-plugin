package dev.omo.pycharm.terminal

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.concurrency.AppExecutorUtil
import org.jetbrains.plugins.terminal.ShellTerminalWidget
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Presents the widget created by TerminalView as an editor tab. The widget map is the
 * bridge between the service (which creates the widget) and this provider.
 */
class OmoTerminalFileEditorProvider : FileEditorProvider, DumbAware {

    override fun accept(project: Project, file: VirtualFile): Boolean =
        file is OmoTerminalVirtualFile

    override fun createEditor(project: Project, file: VirtualFile): FileEditor {
        require(file is OmoTerminalVirtualFile) { "Not an OMO terminal file: $file" }
        cancelDisposal(file)
        return OmoTerminalFileEditor(project, file, widgets[file])
    }

    override fun getEditorTypeId(): String = "omo-terminal-editor"

    override fun getPolicy(): FileEditorPolicy = FileEditorPolicy.HIDE_DEFAULT_EDITOR

    companion object {
        private val widgets = ConcurrentHashMap<OmoTerminalVirtualFile, ShellTerminalWidget>()
        private val disposalTasks =
            ConcurrentHashMap<OmoTerminalVirtualFile, ScheduledFuture<*>>()
        private const val DISPOSAL_DELAY_SECONDS = 3L

        fun register(file: OmoTerminalVirtualFile, widget: ShellTerminalWidget) {
            cancelDisposal(file)
            widgets[file] = widget
        }

        fun unregister(file: OmoTerminalVirtualFile) {
            cancelDisposal(file)
            widgets.remove(file)
        }

        /**
         * A tab move disposes and immediately recreates the editor; a real close does not.
         * Delay the check so only a closed tab kills its terminal process.
         */
        fun scheduleDisposal(project: Project, file: OmoTerminalVirtualFile) {
            cancelDisposal(file)
            val task = try {
                AppExecutorUtil.getAppScheduledExecutorService().schedule({
                    ApplicationManager.getApplication().invokeLater {
                        if (project.isDisposed) return@invokeLater
                        if (!FileEditorManager.getInstance(project).isFileOpen(file)) {
                            disposalTasks.remove(file)
                            widgets.remove(file)?.dispose()
                        }
                    }
                }, DISPOSAL_DELAY_SECONDS, TimeUnit.SECONDS)
            } catch (_: RuntimeException) {
                return
            }
            disposalTasks[file] = task
        }

        private fun cancelDisposal(file: OmoTerminalVirtualFile) {
            disposalTasks.remove(file)?.cancel(false)
        }
    }
}

package dev.omo.pycharm.terminal

import com.intellij.codeHighlighting.BackgroundEditorHighlighter
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorLocation
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.plugins.terminal.ShellTerminalWidget
import java.beans.PropertyChangeListener
import java.beans.PropertyChangeSupport
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.SwingConstants

/**
 * Editor wrapper around the proven TerminalView-created ShellTerminalWidget, so the
 * terminal lives in an editor tab exactly as the reference plugin does.
 */
class OmoTerminalFileEditor(
    private val project: Project,
    private val virtualFile: OmoTerminalVirtualFile,
    val terminalWidget: ShellTerminalWidget?
) : UserDataHolderBase(), FileEditor {

    private val propertyChangeSupport = PropertyChangeSupport(this)
    private val disposed = AtomicBoolean(false)
    private val placeholder by lazy {
        JLabel("OMO terminal is not attached. Close this tab and launch OMO again.", SwingConstants.CENTER)
    }

    override fun getComponent(): JComponent = terminalWidget?.component ?: placeholder

    override fun getPreferredFocusedComponent(): JComponent? = terminalWidget?.preferredFocusableComponent

    override fun getName(): String = "OMO"

    override fun setState(state: FileEditorState) = Unit

    override fun isModified(): Boolean = false

    override fun isValid(): Boolean = !disposed.get() && !project.isDisposed

    override fun addPropertyChangeListener(listener: PropertyChangeListener) {
        propertyChangeSupport.addPropertyChangeListener(listener)
    }

    override fun removePropertyChangeListener(listener: PropertyChangeListener) {
        propertyChangeSupport.removePropertyChangeListener(listener)
    }

    override fun getBackgroundHighlighter(): BackgroundEditorHighlighter? = null

    override fun getCurrentLocation(): FileEditorLocation? = null

    override fun getFile(): VirtualFile = virtualFile

    override fun dispose() {
        if (disposed.compareAndSet(false, true)) {
            OmoTerminalFileEditorProvider.scheduleDisposal(project, virtualFile)
            propertyChangeSupport.propertyChangeListeners.forEach {
                propertyChangeSupport.removePropertyChangeListener(it)
            }
        }
    }
}

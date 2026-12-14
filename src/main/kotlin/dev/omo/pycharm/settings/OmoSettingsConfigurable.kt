package dev.omo.pycharm.settings

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.FormBuilder
import dev.omo.pycharm.launcher.OmoSettings
import dev.omo.pycharm.launcher.OmoSettingsStore
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Tools | OMO Standalone. Four persisted fields, no secrets.
 */
class OmoSettingsConfigurable : Configurable {

    private var panel: JPanel? = null

    private val projectPath = TextFieldWithBrowseButton()
    private val launcherPath = TextFieldWithBrowseButton()
    private val nodePath = TextFieldWithBrowseButton()
    private val engineRoot = TextFieldWithBrowseButton()
    private val agentDir = TextFieldWithBrowseButton()

    override fun getDisplayName(): String = "OMO Standalone"

    override fun createComponent(): JComponent {
        panel?.let { return it }

        projectPath.addBrowseFolderListener(
            "Select Project Folder",
            "Folder the OMO TUI starts in; leave blank to use the open PyCharm project",
            null,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
        )
        launcherPath.addBrowseFolderListener(
            "Select OMO Launcher",
            "Choose the OMO binary (or omo.js) to launch",
            null,
            FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
        )
        nodePath.addBrowseFolderListener(
            "Select Node",
            "Choose the absolute Node executable used for a .js launcher",
            null,
            FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
        )
        engineRoot.addBrowseFolderListener(
            "Select OMO Engine Root",
            "senpi/packages/coding-agent root passed as OMO_SENPI_PACKAGE_ROOT",
            null,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
        )
        agentDir.addBrowseFolderListener(
            "Select OMO Agent Directory",
            "Optional OMO_CODING_AGENT_DIR value",
            null,
            FileChooserDescriptorFactory.createSingleFolderDescriptor()
        )

        val built = FormBuilder.createFormBuilder()
            .addLabeledComponent("Project path (blank = current PyCharm project):", projectPath)
            .addLabeledComponent("Launcher path (binary or .js):", launcherPath)
            .addLabeledComponent("Node path (required for .js):", nodePath)
            .addLabeledComponent("Engine root (required for .js):", engineRoot)
            .addLabeledComponent("Agent dir (optional):", agentDir)
            .addComponent(
                JBLabel(
                    "<html>An explicit launcher path must be a working OMO engine; if it is invalid " +
                        "the launch fails instead of falling back. The TUI runs as " +
                        "<code>--omo-side-panel --tui-mode fullscreen</code> in the project path above, " +
                        "or in the current project when it is blank.</html>"
                )
            )
            .addComponentFillVertically(JPanel(), 0)
            .panel

        panel = built
        reset()
        return built
    }

    override fun isModified(): Boolean = current() != OmoSettingsStore.load()

    @Throws(ConfigurationException::class)
    override fun apply() {
        OmoSettingsStore.save(current())
    }

    override fun reset() {
        val settings = OmoSettingsStore.load()
        projectPath.text = settings.projectPath
        launcherPath.text = settings.launcherPath
        nodePath.text = settings.nodePath
        engineRoot.text = settings.engineRoot
        agentDir.text = settings.agentDir
    }

    override fun disposeUIResources() {
        panel = null
    }

    private fun current(): OmoSettings = OmoSettings(
        projectPath = projectPath.text,
        launcherPath = launcherPath.text,
        nodePath = nodePath.text,
        engineRoot = engineRoot.text,
        agentDir = agentDir.text
    )
}

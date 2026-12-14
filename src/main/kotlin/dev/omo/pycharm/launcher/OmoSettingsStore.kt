package dev.omo.pycharm.launcher

import com.intellij.ide.util.PropertiesComponent

/**
 * Per-user persistence via the application PropertiesComponent. No secrets are stored.
 */
object OmoSettingsStore {
    private const val LAUNCHER_PATH = "dev.omo.pycharm.launcherPath"
    private const val NODE_PATH = "dev.omo.pycharm.nodePath"
    private const val ENGINE_ROOT = "dev.omo.pycharm.engineRoot"
    private const val AGENT_DIR = "dev.omo.pycharm.agentDir"
    private const val PROJECT_PATH = "dev.omo.pycharm.projectPath"

    fun load(): OmoSettings {
        val properties = PropertiesComponent.getInstance()
        return OmoSettings(
            launcherPath = properties.getValue(LAUNCHER_PATH, ""),
            nodePath = properties.getValue(NODE_PATH, ""),
            engineRoot = properties.getValue(ENGINE_ROOT, ""),
            agentDir = properties.getValue(AGENT_DIR, ""),
            projectPath = properties.getValue(PROJECT_PATH, "")
        )
    }

    fun save(settings: OmoSettings) {
        val properties = PropertiesComponent.getInstance()
        properties.setValue(LAUNCHER_PATH, settings.launcherPath.trim())
        properties.setValue(NODE_PATH, settings.nodePath.trim())
        properties.setValue(ENGINE_ROOT, settings.engineRoot.trim())
        properties.setValue(AGENT_DIR, settings.agentDir.trim())
        properties.setValue(PROJECT_PATH, settings.projectPath.trim())
    }
}

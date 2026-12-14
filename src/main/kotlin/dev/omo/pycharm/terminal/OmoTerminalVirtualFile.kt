package dev.omo.pycharm.terminal

import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.fileTypes.ex.FakeFileType
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.LightVirtualFile
import java.util.UUID
import javax.swing.Icon

/**
 * Virtual file backing the OMO terminal editor tab. A unique path per instance keeps
 * FileEditorManager from conflating it with stale files after a tab is closed.
 */
class OmoTerminalVirtualFile(
    private val terminalName: String = "OMO"
) : LightVirtualFile(terminalName) {

    private val uniqueId = UUID.randomUUID().toString()

    override fun getFileType(): FileType = OmoTerminalFileType

    override fun isWritable(): Boolean = false

    override fun getPath(): String = "omo-terminal://$terminalName/$uniqueId"

    override fun toString(): String = "OmoTerminalVirtualFile($terminalName-$uniqueId)"

    object OmoTerminalFileType : FakeFileType() {
        override fun getName(): String = "OMO Terminal"
        override fun getDescription(): String = "OMO Terminal"
        override fun isMyFileType(file: VirtualFile): Boolean = file is OmoTerminalVirtualFile
        override fun getIcon(): Icon? = null
    }
}

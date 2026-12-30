package scanner

import com.codeteam.scanner.findUnimportedProjects
import com.intellij.openapi.Disposable
import com.intellij.openapi.externalSystem.autolink.ExternalSystemProjectLinkListener
import com.intellij.openapi.externalSystem.autolink.ExternalSystemUnlinkedProjectAware
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files

class UnimportedProjectsTest : BasePlatformTestCase() {

    private class FakeSystem(private val buildFile: String, private val linked: List<String> = emptyList()) :
        ExternalSystemUnlinkedProjectAware {
        override val systemId = ProjectSystemId(buildFile)
        override fun isBuildFile(project: Project, buildFile: VirtualFile) = buildFile.name == this.buildFile
        override fun isLinkedProject(project: Project, externalProjectPath: String) =
            linked.any { externalProjectPath.endsWith(it) }
        override suspend fun unlinkProject(project: Project, externalProjectPath: String) {}
        override fun subscribe(project: Project, listener: ExternalSystemProjectLinkListener, parentDisposable: Disposable) {}
    }

    // Real folders on disk: subfolders inside the light fixture break its tearDown (see AGENTS.md).
    private fun root(vararg files: String): VirtualFile {
        val root = Files.createTempDirectory("mscadastro")
        files.forEach {
            val file = root.resolve(it)
            Files.createDirectories(file.parent)
            Files.createFile(file)
        }
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root)!!
            .also { VfsUtil.markDirtyAndRefresh(false, true, true, it) }
    }

    private fun found(root: VirtualFile, vararg systems: ExternalSystemUnlinkedProjectAware) =
        findUnimportedProjects(project, root, systems.toList()).map { VfsUtil.getRelativePath(it.directory, root) }

    fun `test a project kept in a subfolder is found, without its modules`() {
        val root = root("app/pom.xml", "app/core/pom.xml", "README.md")

        assertEquals(listOf("app"), found(root, FakeSystem("pom.xml")))
    }

    fun `test several projects and build tools are all found`() {
        val root = root("app/pom.xml", "batch/build.gradle")

        assertEquals(listOf("app", "batch"), found(root, FakeSystem("pom.xml"), FakeSystem("build.gradle")))
    }

    fun `test an imported project and its modules are not offered again`() {
        val root = root("app/pom.xml", "app/core/pom.xml")

        assertTrue(found(root, FakeSystem("pom.xml", linked = listOf("/app"))).isEmpty())
    }

    fun `test output, dependency and hidden folders and very deep ones are skipped`() {
        val root = root("target/pom.xml", "build/pom.xml", "node_modules/x/pom.xml", ".cache/pom.xml", "a/b/c/d/pom.xml")

        assertTrue(found(root, FakeSystem("pom.xml")).isEmpty())
    }
}

package com.codeteam.scanner

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs the IDE's own Maven/Gradle import, which is a suspending call. */
@Service(Service.Level.PROJECT)
internal class ProjectImporter(private val project: Project, private val scope: CoroutineScope) {

    /** [onFailure] receives what would otherwise only reach the log. */
    fun import(unimported: List<UnimportedProject>, onFailure: (Throwable) -> Unit) {
        scope.launch {
            unimported.forEach {
                try {
                    it.system.linkAndLoadProjectAsync(project, it.directory.path)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onFailure(e)
                }
            }
        }
    }

    companion object {
        fun getInstance(project: Project): ProjectImporter = project.service()
    }
}

package com.codeteam

import com.codeteam.model.Endpoint
import com.codeteam.scanner.ControllerScanner
import com.codeteam.scanner.ProjectImporter
import com.codeteam.scanner.UnimportedProject
import com.codeteam.scanner.findUnimportedProjects
import com.codeteam.settings.BrunoGeneratorConfigurable
import com.codeteam.settings.BrunoGeneratorSettings
import com.codeteam.settings.BrunoGeneratorState
import com.codeteam.ui.EndpointSelectionDialog
import com.codeteam.writer.BrunoWriter
import com.codeteam.writer.CollectionDiff
import com.intellij.ide.actions.RevealFileAction
import com.intellij.ide.trustedProjects.TrustedProjects
import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import java.nio.file.Path

class GenerateBrunoCollectionAction : AnAction(), DumbAware {

    private val scanner = ControllerScanner()
    private val writer = BrunoWriter()

    override fun getActionUpdateThread(): ActionUpdateThread {
        return ActionUpdateThread.BGT
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project?.basePath != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val basePath = project.basePath ?: return

        object : Task.Backgroundable(project, MyMessageBundle.message("task.scan"), true) {
            private lateinit var endpoints: List<Endpoint>
            private lateinit var settings: BrunoGeneratorState
            private var unimported: List<UnimportedProject> = emptyList()

            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                settings = BrunoGeneratorSettings.getInstance(project).state
                endpoints = scanner.scan(project)
                // Importing runs build scripts, so it is only offered on a trusted project.
                if (endpoints.isEmpty() && TrustedProjects.isProjectTrusted(project)) {
                    val root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(Path.of(basePath))
                    unimported = root?.let { findUnimportedProjects(project, it) }.orEmpty()
                }
            }

            override fun onSuccess() {
                if (unimported.isNotEmpty()) {
                    importNotification(project, basePath, unimported).notify(project)
                    return
                }
                try {
                    continueAfterScan(project, basePath, endpoints, settings)
                } catch (e: ProcessCanceledException) {
                    throw e
                } catch (e: Exception) {
                    // An invalid output directory or collection name surfaces here.
                    fail(project, "notification.title.writeFailed", e)
                }
            }

            override fun onThrowable(error: Throwable) {
                fail(project, "notification.title.scanFailed", error)
            }
        }.queue()
    }

    private fun continueAfterScan(
        project: Project,
        basePath: String,
        endpoints: List<Endpoint>,
        settings: BrunoGeneratorState
    ) {
        if (endpoints.isEmpty()) {
            notify(
                project, MyMessageBundle.message("notification.title.noEndpoints"),
                MyMessageBundle.message("notification.noEndpoints"), NotificationType.WARNING
            )
            return
        }

        val projectRoot = Path.of(basePath)
        val outputRoot = resolveOutputRoot(projectRoot, settings.outputDirectory)

        val dialog = EndpointSelectionDialog(project, endpoints, projectRoot, settings, outputRoot, writer)
        if (!dialog.showAndGet()) return
        val selected = dialog.selectedEndpoints()
        val folderStrategy = dialog.selectedFolderStrategy()

        // Not cancellable: stopping halfway would leave a partial collection.
        object : Task.Backgroundable(project, MyMessageBundle.message("task.write"), false) {
            private lateinit var brunoRoot: Path
            private lateinit var diff: CollectionDiff

            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                // Computed before writing so the notification can report what changed on disk.
                diff = writer.computeDiff(projectRoot, selected, settings, outputRoot, folderStrategy, endpoints)
                brunoRoot = writer.writeCollection(projectRoot, selected, settings, outputRoot, folderStrategy, endpoints)
                LocalFileSystem.getInstance().refreshAndFindFileByNioFile(brunoRoot)
            }

            override fun onSuccess() {
                successNotification(project, selected.size, brunoRoot, diff).notify(project)
            }

            override fun onThrowable(error: Throwable) {
                fail(project, "notification.title.writeFailed", error)
            }
        }.queue()
    }

    internal fun successNotification(project: Project, requestCount: Int, brunoRoot: Path, diff: CollectionDiff): Notification {
        val changes = listOfNotNull(
            "+${diff.added.size}",
            "~${diff.changed.size}".takeIf { diff.changed.isNotEmpty() },
            "-${diff.removed.size}"
        ).joinToString(", ")
        return NotificationGroupManager.getInstance()
            .getNotificationGroup("Bruno Generator")
            .createNotification(
                MyMessageBundle.message("notification.title.generated"),
                MyMessageBundle.message("notification.generated", requestCount, "${brunoRoot.fileName}", changes),
                NotificationType.INFORMATION
            )
            .addAction(NotificationAction.createSimple(MyMessageBundle.message("notification.openFolder")) {
                RevealFileAction.openDirectory(brunoRoot)
            })
            .addAction(NotificationAction.createSimple(MyMessageBundle.message("notification.settings")) {
                ShowSettingsUtil.getInstance().showSettingsDialog(project, BrunoGeneratorConfigurable::class.java)
            })
    }

    /** The scan came up empty and there is a build file the IDE never imported: offer to import it. */
    private fun importNotification(project: Project, basePath: String, unimported: List<UnimportedProject>): Notification {
        val folders = unimported.joinToString(", ") {
            it.directory.path.removePrefix(basePath).trim('/').ifEmpty { "." } + "/"
        }
        return NotificationGroupManager.getInstance()
            .getNotificationGroup("Bruno Generator")
            .createNotification(
                MyMessageBundle.message("notification.title.noEndpoints"),
                MyMessageBundle.message("notification.unimported", folders),
                NotificationType.WARNING
            )
            .addAction(NotificationAction.createSimpleExpiring(MyMessageBundle.message("notification.import")) {
                ProjectImporter.getInstance(project).import(unimported) { fail(project, "notification.title.importFailed", it) }
            })
    }

    /** Every failure reaches the user the same way, with the stack trace kept in the log. */
    private fun fail(project: Project, titleKey: String, error: Throwable) {
        logger<GenerateBrunoCollectionAction>().warn(error)
        notify(
            project, MyMessageBundle.message(titleKey),
            error.message ?: MyMessageBundle.message("error.unknown"), NotificationType.ERROR
        )
    }

    private fun notify(project: Project, title: String, content: String, type: NotificationType) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Bruno Generator")
            .createNotification(title, content, type)
            .notify(project)
    }

    private fun resolveOutputRoot(projectRoot: Path, outputDirectory: String): Path {
        val trimmed = outputDirectory.trim()
        if (trimmed.isBlank()) return projectRoot
        val configured = Path.of(trimmed)
        return if (configured.isAbsolute) configured else projectRoot.resolve(configured)
    }
}

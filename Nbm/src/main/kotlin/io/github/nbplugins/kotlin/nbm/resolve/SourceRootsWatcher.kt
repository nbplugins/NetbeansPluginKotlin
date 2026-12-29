/*******************************************************************************
 * Copyright 2000-2016 JetBrains s.r.o.
 * Copyright 2026 nbplugins contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 *******************************************************************************/
package io.github.nbplugins.kotlin.nbm.resolve

import org.openide.filesystems.FileChangeAdapter
import org.openide.filesystems.FileEvent
import org.openide.filesystems.FileRenameEvent
import org.openide.filesystems.FileUtil
import java.nio.file.Path

/**
 * Reports changes of Kotlin and Java sources under a set of source roots.
 *
 * A [KotlinAnalysisAPISession] reads its source files once, when it is built, so files created,
 * deleted, renamed or rewritten afterwards — by git, an agent or any other tool — stay invisible
 * to it until the session is rebuilt. This watcher tells the owner when that is needed.
 *
 * @param roots source root directories to watch recursively
 * @param onChange called for every relevant change, on the thread that delivers the file event
 */
class SourceRootsWatcher(
    val roots: Set<Path>,
    private val onChange: () -> Unit,
) : FileChangeAdapter() {

    /** Starts listening to all [roots]. */
    fun start() {
        roots.forEach { FileUtil.addRecursiveListener(this, FileUtil.normalizeFile(it.toFile())) }
    }

    /** Stops listening; safe to call only after [start]. */
    fun stop() {
        roots.forEach { FileUtil.removeRecursiveListener(this, FileUtil.normalizeFile(it.toFile())) }
    }

    /** Reports a new source file described by [fe]. */
    override fun fileDataCreated(fe: FileEvent) = reportIfRelevant(fe)

    /** Reports a new folder described by [fe]: it may have been moved in together with sources. */
    override fun fileFolderCreated(fe: FileEvent) = onChange()

    /** Reports rewritten content of the source file described by [fe]. */
    override fun fileChanged(fe: FileEvent) = reportIfRelevant(fe)

    /** Reports a deleted source file or folder described by [fe]. */
    override fun fileDeleted(fe: FileEvent) = reportIfRelevant(fe)

    /** Reports a renamed source file or folder; [fe] is relevant if either name is a source. */
    override fun fileRenamed(fe: FileRenameEvent) {
        if (fe.file.isFolder || isSource(fe.file.ext) || isSource(fe.ext)) onChange()
    }

    private fun reportIfRelevant(fe: FileEvent) {
        if (fe.file.isFolder || isSource(fe.file.ext)) onChange()
    }

    private fun isSource(extension: String?): Boolean = extension == "kt" || extension == "java"
}

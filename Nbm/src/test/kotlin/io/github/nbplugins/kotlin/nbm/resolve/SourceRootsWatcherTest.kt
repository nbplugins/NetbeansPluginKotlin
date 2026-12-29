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

import org.netbeans.junit.NbTestCase
import org.openide.filesystems.FileObject
import org.openide.filesystems.FileUtil

/**
 * Unit tests for [SourceRootsWatcher].
 */
class SourceRootsWatcherTest(name: String) : NbTestCase(name) {

    private lateinit var root: FileObject
    private lateinit var watcher: SourceRootsWatcher
    private var changes = 0

    override fun setUp() {
        super.setUp()
        clearWorkDir()
        root = FileUtil.toFileObject(FileUtil.normalizeFile(workDir)).createFolder("src")
        watcher = SourceRootsWatcher(setOf(FileUtil.toFile(root).toPath())) { changes++ }
        watcher.start()
    }

    override fun tearDown() {
        watcher.stop()
        super.tearDown()
    }

    /** Creating a source file, also in a nested package, is reported. */
    fun testCreatedSourceIsReported() {
        val pkg = root.createFolder("pkg")
        changes = 0
        pkg.createData("A", "kt")
        assertTrue(changes > 0)
    }

    /** Deleting a source file is reported. */
    fun testDeletedSourceIsReported() {
        val file = root.createData("A", "java")
        changes = 0
        file.delete()
        assertTrue(changes > 0)
    }

    /** Renaming a source file away from a source extension is reported. */
    fun testRenamedSourceIsReported() {
        val file = root.createData("A", "kt")
        changes = 0
        file.lock().let { lock -> try { file.rename(lock, "A", "bak") } finally { lock.releaseLock() } }
        assertTrue(changes > 0)
    }

    /** Rewriting a source file is reported. */
    fun testChangedSourceIsReported() {
        val file = root.createData("A", "kt")
        changes = 0
        file.outputStream.use { it.write("class A".toByteArray()) }
        assertTrue(changes > 0)
    }

    /** Files that are not part of the session are ignored. */
    fun testOtherFilesAreIgnored() {
        root.createData("notes", "txt").delete()
        assertEquals(0, changes)
    }

    /** After [SourceRootsWatcher.stop] nothing is reported. */
    fun testStopEndsReporting() {
        watcher.stop()
        root.createData("A", "kt")
        assertEquals(0, changes)
        watcher.start()
    }
}

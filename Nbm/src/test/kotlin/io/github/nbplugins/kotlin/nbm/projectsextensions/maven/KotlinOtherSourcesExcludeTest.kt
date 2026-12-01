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
package io.github.nbplugins.kotlin.nbm.projectsextensions.maven

import java.net.URLClassLoader
import java.nio.file.Path
import org.netbeans.api.project.Project
import org.netbeans.junit.NbTestCase
import org.openide.filesystems.FileObject
import org.openide.filesystems.FileUtil
import org.openide.util.Lookup

/** Tests the Maven "Other Sources" exclusion of the conventional Kotlin source roots. */
class KotlinOtherSourcesExcludeTest : NbTestCase("KotlinOtherSourcesExcludeTest") {

    /** Existing conventional Kotlin roots must be reported so Maven stops listing them as other sources. */
    fun testExcludedPaths_existingKotlinRoots_returnsTheirPaths() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val kotlinMain = FileUtil.createFolder(root, "src/main/kotlin")
        val kotlinTest = FileUtil.createFolder(root, "src/test/kotlin")
        val project = TestProject(root)

        val excluded = KotlinOtherSourcesExclude.excludedPaths(project)

        assertEquals(
            setOf(FileUtil.toFile(kotlinMain).toPath(), FileUtil.toFile(kotlinTest).toPath()),
            excluded
        )
    }

    /** A project without Kotlin roots must not exclude anything. */
    fun testExcludedPaths_noKotlinRoots_returnsEmptySet() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val project = TestProject(root)

        val excluded = KotlinOtherSourcesExclude.excludedPaths(project)

        assertTrue("no Kotlin roots must produce an empty exclusion set", excluded.isEmpty())
    }

    /** When the Maven SPI is visible the factory must return a working implementation of it. */
    fun testCreate_spiAvailable_returnsWorkingExcludeImplementation() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val kotlinMain = FileUtil.createFolder(root, "src/main/kotlin")
        val project = TestProject(root)

        val exclude = KotlinOtherSourcesExclude.create(project, javaClass.classLoader)

        assertNotNull("the Maven SPI is on the test classpath, so an implementation is expected", exclude)
        val spi = Class.forName(KotlinOtherSourcesExclude.SPI_CLASS_NAME, false, javaClass.classLoader)
        assertTrue("the proxy must implement Maven's other-sources SPI", spi.isInstance(exclude))
        @Suppress("UNCHECKED_CAST")
        val excluded = spi.getMethod("excludedFolders").invoke(exclude) as Set<Path>
        assertEquals(setOf(FileUtil.toFile(kotlinMain).toPath()), excluded)
    }

    /** A class loader without the Maven SPI must yield no exclusion instead of an exception. */
    fun testCreate_spiUnavailable_returnsNull() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val project = TestProject(root)
        val isolated = URLClassLoader(emptyArray(), ClassLoader.getPlatformClassLoader())
        try {
            assertNull(
                "an unknown SPI must be skipped so that Maven projects still open",
                KotlinOtherSourcesExclude.create(project, isolated)
            )
        } finally {
            isolated.close()
        }
    }

    /** The proxy must honour the Object contract, which the lookup machinery relies on. */
    fun testCreateProxy_objectContract_isBackedByProxyIdentity() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val project = TestProject(root)
        val proxy = KotlinOtherSourcesExclude.createProxy(
            project, javaClass.classLoader, ExcludeLike::class.java
        )

        assertEquals(proxy, proxy)
        assertEquals(System.identityHashCode(proxy), proxy.hashCode())
        assertTrue(proxy.toString().contains(project.projectDirectory.path))
        assertTrue("unrelated calls must not fail", (proxy as ExcludeLike).excludedFolders().isEmpty())
    }

    /** Stand-in for Maven's SPI so the proxy contract can be exercised without the module. */
    interface ExcludeLike {
        /** Returns the folders to hide. */
        fun excludedFolders(): Set<Path>
    }

    /** Minimal project exposing only a project directory. */
    private class TestProject(private val root: FileObject) : Project {
        override fun getProjectDirectory(): FileObject = root
        override fun getLookup(): Lookup = Lookup.EMPTY
    }
}

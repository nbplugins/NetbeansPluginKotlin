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
package io.github.nbplugins.kotlin.nbm.projectsextensions.maven.classpath

import java.beans.PropertyChangeListener
import javax.swing.Icon
import javax.swing.event.ChangeListener
import org.netbeans.api.java.classpath.ClassPath
import org.netbeans.api.project.Project
import org.netbeans.api.project.SourceGroup
import org.netbeans.api.project.Sources
import org.netbeans.junit.NbTestCase
import org.netbeans.spi.java.classpath.ClassPathProvider
import org.netbeans.spi.java.classpath.support.ClassPathSupport
import org.openide.filesystems.FileObject
import org.openide.filesystems.FileUtil
import org.openide.util.Lookup
import org.openide.util.lookup.Lookups

/**
 * Tests that the Maven extended classpath asks the NetBeans Maven provider for every `"java"`
 * source root — main and test — so test sources and test-scope dependencies reach K2 analysis.
 */
class MavenExtendedClassPathTest : NbTestCase("MavenExtendedClassPathTest") {

    /** Both source roots (main and test) must be present in the aggregated SOURCE classpath. */
    fun testGetProjectSourcesClassPath_source_containsMainAndTestRoots() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val mainRoot = FileUtil.createFolder(root, "src/main/java")
        val testRoot = FileUtil.createFolder(root, "src/test/java")
        val project = project(root, mainRoot, testRoot, provider(mainRoot, testRoot))

        val entries = MavenExtendedClassPath(project)
            .getProjectSourcesClassPath(ClassPath.SOURCE)
            .entries()
            .map { it.url }

        assertTrue("main source root must be present, entries=$entries", mainRoot.toURL() in entries)
        assertTrue("test source root must be present, entries=$entries", testRoot.toURL() in entries)
    }

    /** COMPILE must combine the main and test compile classpaths (test-scope JARs). */
    fun testGetProjectSourcesClassPath_compile_containsMainAndTestClasspaths() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val mainRoot = FileUtil.createFolder(root, "src/main/java")
        val testRoot = FileUtil.createFolder(root, "src/test/java")
        val mainCompile = FileUtil.createFolder(root, "deps/main")
        val testCompile = FileUtil.createFolder(root, "deps/test")
        val project = project(
            root, mainRoot, testRoot,
            provider(mainRoot, testRoot, mainCompile = mainCompile, testCompile = testCompile)
        )

        val entries = MavenExtendedClassPath(project)
            .getProjectSourcesClassPath(ClassPath.COMPILE)
            .entries()
            .map { it.url }

        assertTrue("main compile classpath must be present, entries=$entries", mainCompile.toURL() in entries)
        assertTrue("test compile classpath must be present, entries=$entries", testCompile.toURL() in entries)
    }

    /** A project without java source groups keeps the previous fallback to the project directory. */
    fun testGetProjectSourcesClassPath_noSourceGroups_fallsBackToProjectDirectory() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val expected = ClassPathSupport.createClassPath(root)
        val sources = TestSources(emptyMap())
        val provider = TestClassPathProvider(mapOf(root.path + "|" + ClassPath.SOURCE to expected))
        val project = TestProject(root, Lookups.fixed(sources, provider))

        val entries = MavenExtendedClassPath(project)
            .getProjectSourcesClassPath(ClassPath.SOURCE)
            .entries()
            .map { it.url }

        assertEquals(listOf(root.toURL()), entries)
    }

    /** Builds a provider that returns a distinct classpath for each (root, type) pair. */
    private fun provider(
        mainRoot: FileObject,
        testRoot: FileObject,
        mainCompile: FileObject = mainRoot,
        testCompile: FileObject = testRoot
    ): TestClassPathProvider = TestClassPathProvider(
        mapOf(
            mainRoot.path + "|" + ClassPath.SOURCE to ClassPathSupport.createClassPath(mainRoot),
            testRoot.path + "|" + ClassPath.SOURCE to ClassPathSupport.createClassPath(testRoot),
            mainRoot.path + "|" + ClassPath.COMPILE to ClassPathSupport.createClassPath(mainCompile),
            testRoot.path + "|" + ClassPath.COMPILE to ClassPathSupport.createClassPath(testCompile)
        )
    )

    /** Builds a fake Maven-shaped project with main and test java source groups. */
    private fun project(
        root: FileObject,
        mainRoot: FileObject,
        testRoot: FileObject,
        provider: ClassPathProvider
    ): Project = TestProject(
        root,
        Lookups.fixed(
            TestSources(
                mapOf(
                    "java" to arrayOf(
                        TestSourceGroup(mainRoot, "Source Packages"),
                        TestSourceGroup(testRoot, "Test Packages")
                    )
                )
            ),
            provider
        )
    )

    /** Minimal source provider with preconfigured type-to-group mappings. */
    private class TestSources(private val groups: Map<String, Array<SourceGroup>>) : Sources {
        override fun getSourceGroups(type: String): Array<SourceGroup> = groups[type] ?: emptyArray()
        override fun addChangeListener(listener: ChangeListener?) = Unit
        override fun removeChangeListener(listener: ChangeListener?) = Unit
    }

    /**
     * Project whose lookup exposes the given services and tolerates MavenHelper reflection.
     *
     * Deliberately public: `MavenHelper` reaches the Maven model through
     * `Class#getMethod(...).invoke(project)`, which fails on a private nested class and would
     * log a stack trace before falling back to the no-Maven-model path.
     */
    class TestProject(private val root: FileObject, private val lookup: Lookup) : Project {
        override fun getProjectDirectory(): FileObject = root
        override fun getLookup(): Lookup = lookup

        /** Returns no Maven model, so MavenHelper skips the kotlin-maven-plugin source-dir scan. */
        @Suppress("unused")
        fun getOriginalMavenProject(): Any? = null
    }

    /** ClassPathProvider returning a classpath keyed by `file.path|type`. */
    private class TestClassPathProvider(private val classPaths: Map<String, ClassPath>) : ClassPathProvider {
        override fun findClassPath(file: FileObject?, type: String?): ClassPath? =
            file?.let { classPaths[it.path + "|" + type] }
    }

    /** Immutable source group for test input. */
    private class TestSourceGroup(private val root: FileObject, private val label: String) : SourceGroup {
        override fun getRootFolder(): FileObject = root
        override fun getName(): String = root.path
        override fun getDisplayName(): String = label
        override fun getIcon(opened: Boolean): Icon? = null
        override fun contains(file: FileObject): Boolean = file == root || file.path.startsWith("${root.path}/")
        override fun addPropertyChangeListener(listener: PropertyChangeListener?) = Unit
        override fun removePropertyChangeListener(listener: PropertyChangeListener?) = Unit
    }
}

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
package io.github.nbplugins.kotlin.nbm.projectsextensions

import org.netbeans.api.java.classpath.ClassPath
import org.netbeans.junit.NbTestCase
import org.netbeans.spi.java.classpath.support.ClassPathSupport
import org.openide.filesystems.FileUtil

/** Tests the null-safe merging of per-source-root classpaths used by extended classpath providers. */
class ClassPathMergerTest : NbTestCase("ClassPathMergerTest") {

    /** A missing configuration must produce the empty classpath rather than null. */
    fun testMerge_emptyOrNullInputs_returnEmptyClassPath() {
        assertSame(ClassPath.EMPTY, ClassPathMerger.merge(emptyList()))
        assertSame(ClassPath.EMPTY, ClassPathMerger.merge(listOf(null, null)))
    }

    /** A single available classpath must be passed through without wrapping. */
    fun testMerge_singleInput_returnsSameInstance() {
        val only = ClassPathSupport.createClassPath(FileUtil.toFileObject(workDir))

        assertSame(only, ClassPathMerger.merge(listOf(null, only, null)))
    }

    /** Repeated references to one classpath must still yield that instance, not a proxy. */
    fun testMerge_repeatedSameInstance_returnsSameInstance() {
        val only = ClassPathSupport.createClassPath(FileUtil.toFileObject(workDir))

        assertSame(only, ClassPathMerger.merge(listOf(only, only)))
    }

    /** Several classpaths must all be visible through the merged result. */
    fun testMerge_multipleInputs_containsAllEntries() {
        clearWorkDir()
        val root = FileUtil.toFileObject(workDir)
        val first = FileUtil.createFolder(root, "first")
        val second = FileUtil.createFolder(root, "second")
        val firstPath = ClassPathSupport.createClassPath(first)
        val secondPath = ClassPathSupport.createClassPath(second)

        val merged = ClassPathMerger.merge(listOf(firstPath, secondPath))
        val urls = merged.entries().map { it.url }

        assertTrue("merged classpath must contain the first source root", first.toURL() in urls)
        assertTrue("merged classpath must contain the second source root", second.toURL() in urls)
    }
}

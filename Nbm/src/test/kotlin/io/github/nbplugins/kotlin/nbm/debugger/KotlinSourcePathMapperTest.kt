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
package io.github.nbplugins.kotlin.nbm.debugger

import java.io.File
import org.jetbrains.kotlin.builder.KotlinPsiManager
import org.jetbrains.kotlin.psi.KtFile
import org.openide.filesystems.FileUtil
import utils.KotlinTestCase

/**
 * Unit tests for [KotlinSourcePathMapper]: relation between debugger class paths and Kotlin
 * source files.
 */
class KotlinSourcePathMapperTest : KotlinTestCase("Kotlin source path mapper", "debugger") {

    /** Parses one of the files in the `debugger` fixture directory. */
    private fun ktFile(name: String): KtFile {
        val file = dir.getFileObject(name)
        assertNotNull("Fixture $name not found", file)
        val parsed = KotlinPsiManager.getParsedFile(file!!)
        assertNotNull("Fixture $name was not parsed", parsed)
        return parsed!!
    }

    fun testMatchesClass() {
        assertTrue(KotlinSourcePathMapper.matches(ktFile("DebugSample.kt"), "debugger/DebugSample"))
    }

    fun testMatchesNestedClassWithDollar() {
        assertTrue(KotlinSourcePathMapper.matches(ktFile("DebugSample.kt"), "debugger/DebugSample\$Nested"))
    }

    fun testMatchesNestedClassWithDots() {
        assertTrue(KotlinSourcePathMapper.matches(ktFile("DebugSample.kt"), "debugger/DebugSample.Nested"))
    }

    fun testMatchesAnonymousClass() {
        assertTrue(KotlinSourcePathMapper.matches(ktFile("DebugSample.kt"), "debugger/DebugSample\$1"))
    }

    fun testMatchesFacade() {
        assertTrue(KotlinSourcePathMapper.matches(ktFile("TopLevel.kt"), "debugger/TopLevelKt"))
    }

    fun testMatchesLambdaInFacade() {
        assertTrue(KotlinSourcePathMapper.matches(ktFile("TopLevel.kt"), "debugger/TopLevelKt\$topLevelFunction\$1"))
    }

    fun testDoesNotMatchFacadeWithoutKtSuffix() {
        assertFalse(KotlinSourcePathMapper.matches(ktFile("TopLevel.kt"), "debugger/TopLevel"))
    }

    fun testPackageMismatchIsIgnored() {
        val file = ktFile("MismatchedPackage.kt")
        assertTrue(KotlinSourcePathMapper.matches(file, "other/place/Hidden"))
        assertFalse(KotlinSourcePathMapper.matches(file, "debugger/Hidden"))
    }

    fun testUnknownPathDoesNotMatch() {
        assertFalse(KotlinSourcePathMapper.matches(ktFile("DebugSample.kt"), "debugger/NoSuchClass"))
    }

    fun testEmptyPathDoesNotMatch() {
        assertFalse(KotlinSourcePathMapper.matches(ktFile("DebugSample.kt"), ""))
    }

    fun testFindSourceFileForClass() {
        val file = KotlinSourcePathMapper.findSourceFile(project, "debugger/DebugSample")
        assertNotNull(file)
        assertEquals("DebugSample.kt", file!!.nameExt)
        assertEquals(dir, file.parent)
    }

    fun testFindSourceFileForNestedClass() {
        val file = KotlinSourcePathMapper.findSourceFile(project, "debugger/DebugSample\$Nested")
        assertNotNull(file)
        assertEquals("DebugSample.kt", file!!.nameExt)
    }

    fun testFindSourceFileForFacade() {
        val file = KotlinSourcePathMapper.findSourceFile(project, "debugger/TopLevelKt")
        assertNotNull(file)
        assertEquals("TopLevel.kt", file!!.nameExt)
    }

    fun testFindSourceFileForMismatchedPackage() {
        val file = KotlinSourcePathMapper.findSourceFile(project, "other/place/Hidden")
        assertNotNull(file)
        assertEquals("MismatchedPackage.kt", file!!.nameExt)
    }

    fun testFindSourceFileReturnsNullForUnknownClass() {
        assertNull(KotlinSourcePathMapper.findSourceFile(project, "debugger/NoSuchClass"))
    }

    fun testFindSourceFileReturnsNullForEmptyPath() {
        assertNull(KotlinSourcePathMapper.findSourceFile(project, ""))
    }

    fun testSourceFileExtensionIsNotTreatedAsNestedClass() {
        // `debugger/Foo.kt` normalizes to `debugger.Foo.kt`, a prefix of class `debugger.Foo`
        // declared in Early.kt; the class prefix rule must not claim it.
        assertFalse(KotlinSourcePathMapper.matches(ktFile("Early.kt"), "debugger/Foo.kt"))
        assertTrue(KotlinSourcePathMapper.matches(ktFile("Foo.kt"), "debugger/Foo.kt"))
    }

    fun testSourcePathIsMatchedByDeclaredPackage() {
        val file = KotlinSourcePathMapper.findSourceFile(project, "debugger/Foo.kt")
        assertNotNull(file)
        assertEquals("Foo.kt", file!!.nameExt)
        assertNull(KotlinSourcePathMapper.findSourceFile(project, "other/place/Foo.kt"))
    }

    fun testJavaSourcePathDoesNotMatchKotlinFile() {
        assertFalse(KotlinSourcePathMapper.matches(ktFile("Foo.kt"), "debugger/Foo.java"))
    }

    fun testFindSourceFileUnderRootsForFileInRoot() {
        val root = FileUtil.toFile(dir).absolutePath
        val file = KotlinSourcePathMapper.findSourceFileUnderRoots(
                project, "debugger/DebugSample", arrayOf(root))
        assertNotNull(file)
        assertEquals("DebugSample.kt", file!!.nameExt)
    }

    fun testFindSourceFileUnderRootsIgnoresFilesOutsideRoot() {
        val otherRoot = FileUtil.toFile(dir.getFileObject("TopLevel.kt")).absolutePath
        assertNull(KotlinSourcePathMapper.findSourceFileUnderRoots(
                project, "debugger/DebugSample", arrayOf(otherRoot)))
    }

    fun testFindSourceFileUnderRootsReturnsNullForNoRoots() {
        assertNull(KotlinSourcePathMapper.findSourceFileUnderRoots(
                project, "debugger/DebugSample", emptyArray()))
        assertNull(KotlinSourcePathMapper.findSourceFileUnderRoots(
                project, "debugger/DebugSample", null))
    }

    fun testFindSourceFileUnderRootsReturnsNullForEmptyPath() {
        val root = FileUtil.toFile(dir).absolutePath
        assertNull(KotlinSourcePathMapper.findSourceFileUnderRoots(
                project, "", arrayOf(root)))
    }

    fun testFindSourceFileUnderRootsAcceptsRootWithTrailingSeparator() {
        val root = FileUtil.toFile(dir).absolutePath + File.separator
        val file = KotlinSourcePathMapper.findSourceFileUnderRoots(
                project, "debugger/DebugSample", arrayOf(root))
        assertNotNull(file)
        assertEquals("DebugSample.kt", file!!.nameExt)
    }
}

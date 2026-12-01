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

import org.jetbrains.kotlin.builder.KotlinPsiManager
import org.jetbrains.kotlin.psi.KtFile
import utils.KotlinTestCase

/**
 * Unit tests for the class-name pattern that [KotlinDebugUtils] assigns to a Kotlin line
 * breakpoint: the outermost top-level class of the breakpoint line (or the file facade of
 * top-level declarations) followed by the `$*` suffix.
 */
class KotlinDebugUtilsTest : KotlinTestCase("Kotlin debug utils", "debugger") {

    /** Parses one of the files in the `debugger` fixture directory. */
    private fun ktFile(name: String): KtFile {
        val file = dir.getFileObject(name)
        assertNotNull("Fixture $name not found", file)
        val parsed = KotlinPsiManager.getParsedFile(file!!)
        assertNotNull("Fixture $name was not parsed", parsed)
        return parsed!!
    }

    /** Computes the preferred class name for the offset of [anchor] in the named fixture. */
    private fun preferredClassName(fileName: String, anchor: String): String? {
        val file = ktFile(fileName)
        val offset = file.text.indexOf(anchor)
        assertTrue("'$anchor' not found in $fileName", offset >= 0)
        return KotlinDebugUtils.getPreferredClassName(file, offset)
    }

    fun testTopLevelClassBodyReturnsOutermostClass() {
        assertEquals("debugger.Outer\$*", preferredClassName("OuterWithNested.kt", "inOuter"))
    }

    fun testNestedClassBodyReturnsOutermostClass() {
        assertEquals("debugger.Outer\$*", preferredClassName("OuterWithNested.kt", "inNested"))
    }

    fun testCompanionObjectBodyReturnsOutermostClass() {
        assertEquals("debugger.Outer\$*", preferredClassName("OuterWithNested.kt", "inCompanion"))
    }

    fun testTopLevelObjectBodyReturnsObject() {
        assertEquals("debugger.TopLevelObject\$*", preferredClassName("OuterWithNested.kt", "inObject"))
    }

    fun testTopLevelFunctionReturnsFileClass() {
        assertEquals("debugger.OuterWithNestedKt\$*", preferredClassName("OuterWithNested.kt", "inFunction"))
    }

    fun testOffsetOutsideDeclarationsReturnsFileClass() {
        assertEquals("debugger.OuterWithNestedKt\$*", preferredClassName("OuterWithNested.kt", "package debugger"))
    }

    fun testJvmNameFileUsesAnnotatedName() {
        assertEquals("debugger.CustomFacade\$*", preferredClassName("JvmNameFile.kt", "inJvmNameFile"))
    }

    fun testMultifilePartUsesPartClassName() {
        assertEquals("debugger.Shared__MultifilePartKt\$*",
                preferredClassName("MultifilePart.kt", "inMultifilePart"))
    }

    fun testUnknownUrlReturnsNull() {
        assertNull(KotlinDebugUtils.getPreferredClassName("file:/nonexistent/Foo.kt", 1))
    }
}

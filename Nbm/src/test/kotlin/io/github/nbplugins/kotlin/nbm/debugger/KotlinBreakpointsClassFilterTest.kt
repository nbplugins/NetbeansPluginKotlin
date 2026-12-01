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

import org.netbeans.api.debugger.jpda.JPDABreakpoint
import org.netbeans.api.debugger.jpda.LineBreakpoint
import org.netbeans.api.debugger.jpda.MethodBreakpoint
import org.netbeans.junit.NbTestCase
import org.netbeans.spi.debugger.jpda.BreakpointsClassFilter.ClassNames

/**
 * Unit tests for [KotlinBreakpointsClassFilter]: expansion of a `Outer$*` class pattern into
 * the exact `Outer` class name and the conditions under which the filter leaves the names alone.
 */
class KotlinBreakpointsClassFilterTest : NbTestCase("Kotlin breakpoints class filter") {

    private val filter = KotlinBreakpointsClassFilter()

    private fun kotlinBreakpoint(preferredClassName: String = "p.Outer\$*"): LineBreakpoint =
            LineBreakpoint.create("", 1).also {
                it.url = KOTLIN_URL
                it.preferredClassName = preferredClassName
            }

    private fun filterNames(vararg names: String,
                            breakpoint: JPDABreakpoint = kotlinBreakpoint(),
                            excluded: Array<String> = emptyArray()): ClassNames =
            filter.filterClassNames(ClassNames(arrayOf(*names), excluded), breakpoint)

    private fun assertEqualsNames(vararg expected: String, actual: ClassNames) {
        assertEquals(expected.toList(), actual.classNames.toList())
    }

    fun testAddsExactClassForDollarWildcard() {
        assertEqualsNames("p.Outer\$*", "p.Outer", actual = filterNames("p.Outer\$*"))
    }

    fun testDoesNotDuplicateExactClass() {
        assertEqualsNames("p.Outer\$*", "p.Outer", actual = filterNames("p.Outer\$*", "p.Outer"))
    }

    fun testPreservesExcludedClassNames() {
        val result = filterNames("p.Outer\$*", excluded = arrayOf("p.Excluded"))
        assertEqualsNames("p.Outer\$*", "p.Outer", actual = result)
        assertEquals(listOf("p.Excluded"), result.excludedClassNames.toList())
    }

    fun testNonKotlinUrlUnchanged() {
        val breakpoint = LineBreakpoint.create("", 1).also { it.url = JAVA_URL }
        val result = filterNames("p.Outer\$*", breakpoint = breakpoint)
        assertEqualsNames("p.Outer\$*", actual = result)
    }

    fun testNonLineBreakpointUnchanged() {
        val breakpoint = MethodBreakpoint.create("outerMethod", "p.Outer")
        val result = filterNames("p.Outer\$*", breakpoint = breakpoint)
        assertEqualsNames("p.Outer\$*", actual = result)
    }

    fun testPlainClassNameUnchanged() {
        assertEqualsNames("p.Outer", actual = filterNames("p.Outer"))
    }

    fun testLeadingWildcardUnchanged() {
        assertEqualsNames("*Outer", actual = filterNames("*Outer"))
    }

    fun testTrailingWildcardWithoutDollarUnchanged() {
        assertEqualsNames("p.Outer*", actual = filterNames("p.Outer*"))
    }

    fun testEmptyUrlUnchanged() {
        val breakpoint = LineBreakpoint.create("", 1)
        assertEqualsNames("p.Outer\$*", actual = filterNames("p.Outer\$*", breakpoint = breakpoint))
    }

    fun testBareSuffixUnchanged() {
        assertEqualsNames("\$*", actual = filterNames("\$*"))
    }

    fun testMultiplePatternsExpandedInOrder() {
        assertEqualsNames("p.A\$*", "p.A", "p.B\$*", "p.B",
                actual = filterNames("p.A\$*", "p.B\$*"))
    }

    private companion object {
        const val KOTLIN_URL = "file:/tmp/Foo.kt"
        const val JAVA_URL = "file:/tmp/Foo.java"
    }
}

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
import org.netbeans.spi.debugger.jpda.BreakpointsClassFilter
import org.netbeans.spi.debugger.jpda.BreakpointsClassFilter.ClassNames

/**
 * Submits Kotlin line breakpoints to the exact enclosing class in addition to the classes
 * matched by the breakpoint's `Outer$*` pattern.
 *
 * A Kotlin line breakpoint is submitted to a class-name pattern computed by
 * [KotlinDebugUtils.getPreferredClassName]: the outermost top-level class of the breakpoint line
 * followed by `$*`, or the file class followed by `$*` for top-level declarations. The suffix
 * pattern covers the classes the Kotlin compiler generates inside the top-level class (nested
 * and anonymous classes, companion objects, local classes and non-inline lambdas), but not the
 * top-level class itself: inline lambdas are compiled into it, and the body of a top-level
 * function is compiled into the file class. This filter therefore adds the exact class name
 * (the pattern without the `$*` suffix), so a breakpoint matches whether its line is compiled
 * into the enclosing class or into a synthetic one.
 *
 * The filter answers only for Kotlin line breakpoints; other breakpoints and Java files are
 * returned unchanged. Because the preferred class name of a Kotlin breakpoint ends with `*`,
 * the debugger does not mark it invalid when a particular matched class has no executable
 * location for the line, so the two class names cannot conflict with each other.
 *
 * Registered in `layer.xml` under `Debugger/netbeans-JPDASession`; the debugger instantiates it
 * through the [BreakpointsClassFilter.ContextAware] service provider.
 */
class KotlinBreakpointsClassFilter : BreakpointsClassFilter() {

    /**
     * Adds the exact enclosing class name for every `Outer$*` pattern of a Kotlin line
     * breakpoint.
     *
     * The input names keep their order, the exact class name is inserted right after its
     * pattern, excluded class names are preserved, and the input object is returned unchanged
     * when there is nothing to add.
     *
     * @param classNames the class names and excluded class names requested by the breakpoint
     * @param breakpoint the breakpoint being submitted
     * @return the expanded class names, or [classNames] when nothing was added
     */
    override fun filterClassNames(classNames: ClassNames, breakpoint: JPDABreakpoint): ClassNames {
        val url = (breakpoint as? LineBreakpoint)?.url
        if (url == null || !url.endsWith(KOTLIN_EXTENSION)) {
            return classNames
        }
        val names = classNames.classNames
        val expanded = LinkedHashSet<String>(names.size * 2)
        for (name in names) {
            expanded.add(name)
            if (name.endsWith(NESTED_CLASS_SUFFIX) && name.length > NESTED_CLASS_SUFFIX.length) {
                expanded.add(name.substring(0, name.length - NESTED_CLASS_SUFFIX.length))
            }
        }
        if (expanded.size == names.size) {
            return classNames
        }
        return ClassNames(expanded.toTypedArray(), classNames.excludedClassNames)
    }

    private companion object {
        /** Extension of Kotlin source files; the filter leaves other files to the debugger. */
        const val KOTLIN_EXTENSION = ".kt"

        /** Pattern suffix assigned to a Kotlin line breakpoint by [KotlinDebugUtils]. */
        const val NESTED_CLASS_SUFFIX = "\$*"
    }
}

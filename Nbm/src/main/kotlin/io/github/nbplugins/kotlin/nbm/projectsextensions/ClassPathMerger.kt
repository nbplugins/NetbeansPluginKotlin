/**
 * ******************************************************************************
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
 * ******************************************************************************
 */
package io.github.nbplugins.kotlin.nbm.projectsextensions

import org.netbeans.api.java.classpath.ClassPath
import org.netbeans.spi.java.classpath.support.ClassPathSupport

/**
 * Combines the per-source-root classpaths returned by a NetBeans [org.netbeans.spi.java.classpath.ClassPathProvider].
 *
 * NetBeans's standard provider API is file-oriented, so a project with several source roots
 * (for example Maven's main and test roots) exposes a different classpath for each root.
 * Callers that need the whole project classpath must merge those results instead of querying
 * a single representative root.
 */
object ClassPathMerger {

    /**
     * Merges [classPaths] into one classpath, preserving their order.
     *
     * Duplicate references — providers commonly return one shared instance per scope — are
     * collapsed. A missing configuration yields an empty classpath so callers never see null.
     *
     * @param classPaths classpaths obtained per source root; may contain nulls and repeats
     * @return [ClassPath.EMPTY] when nothing is available, the single remaining instance, or a
     *         proxy classpath over all of them
     */
    @JvmStatic
    fun merge(classPaths: Collection<ClassPath?>): ClassPath {
        val present = classPaths.filterNotNull().distinct()
        return when (present.size) {
            0 -> ClassPath.EMPTY
            1 -> present[0]
            else -> ClassPathSupport.createProxyClassPath(*present.toTypedArray())
        }
    }
}

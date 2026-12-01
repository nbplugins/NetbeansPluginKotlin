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
 *******************************************************************************/
package io.github.nbplugins.kotlin.nbm.projectsextensions.maven

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.nio.file.Path
import org.netbeans.api.project.Project
import org.openide.filesystems.FileUtil
import io.github.nbplugins.kotlin.nbm.projectsextensions.KotlinProjectSourceGroups

/**
 * Keeps the conventional Kotlin source roots out of Maven's **Other Sources** nodes.
 *
 * Maven reports every visible directory below `src/main`/`src/test` as an "other source"
 * unless it is excluded by an `OtherSourcesExclude` implementation from the project lookup.
 * `MavenSourcesImpl` itself only excludes `src/main/java` and `src/test/java`, so projects
 * that declare `src/main/kotlin` or `src/test/kotlin` as their build source directories show
 * those folders both in the Kotlin package nodes and in **Other Sources**.
 *
 * The `OtherSourcesExclude` interface lives in the Maven NetBeans module. Its public packages
 * can only be delegated to friend modules, and this plugin is not one (an implementation
 * dependency would have to name the exact Maven implementation version, which cannot be
 * predicted). A direct `implements OtherSourcesExclude` reference therefore fails with
 * `NoClassDefFoundError` when the class is loaded, which aborts loading of the whole Maven
 * project. The implementation is consequently created as a dynamic proxy whose interface is
 * resolved through the Maven module's own class loader.
 */
object KotlinOtherSourcesExclude {

    /** Fully qualified name of Maven's other-sources exclusion SPI. */
    const val SPI_CLASS_NAME = "org.netbeans.modules.maven.spi.nodes.OtherSourcesExclude"

    /**
     * Returns absolute paths of the existing conventional Kotlin roots of [project].
     *
     * Maven compares these paths for exact equality while walking the source tree, so only
     * the roots themselves are needed — their parents and children remain visible.
     *
     * @param project project whose Kotlin roots must not be listed as other sources
     * @return paths of `src/main/kotlin` and `src/test/kotlin` when they exist, otherwise an
     *         empty set
     */
    @JvmStatic
    fun excludedPaths(project: Project): Set<Path> =
        KotlinProjectSourceGroups.findRoots(project.projectDirectory)
            .mapNotNull { root -> FileUtil.toFile(root.folder)?.toPath() }
            .toSet()

    /**
     * Creates the Maven other-sources exclusion for [project], or `null` when it is not
     * available.
     *
     * Never throws: when the SPI cannot be resolved (older NetBeans releases without the
     * interface) or the proxy cannot be created, Maven simply keeps showing its default
     * other sources instead of failing to load the project.
     *
     * @param project Maven project whose Kotlin roots must not appear as other sources
     * @param loader class loader able to resolve the Maven SPI; by default the project's own
     *        class loader, which is the Maven module's loader
     * @return proxy implementing Maven's `OtherSourcesExclude`, or `null` if unavailable
     */
    @JvmStatic
    @JvmOverloads
    fun create(project: Project, loader: ClassLoader? = project.javaClass.classLoader): Any? {
        if (loader == null) {
            return null
        }
        val spi = try {
            Class.forName(SPI_CLASS_NAME, false, loader)
        } catch (e: ClassNotFoundException) {
            return null
        } catch (e: LinkageError) {
            return null
        }
        return try {
            createProxy(project, loader, spi)
        } catch (e: RuntimeException) {
            null
        } catch (e: LinkageError) {
            null
        }
    }

    /**
     * Creates a dynamic proxy implementing [spi] and backed by [project]'s Kotlin roots.
     *
     * @param project project whose Kotlin roots are reported as excluded
     * @param loader class loader that can resolve [spi]; the proxy class is defined there
     * @param spi Maven's other-sources exclusion interface
     * @return object implementing [spi]
     */
    @JvmStatic
    fun createProxy(project: Project, loader: ClassLoader, spi: Class<*>): Any =
        Proxy.newProxyInstance(loader, arrayOf(spi), InvocationHandler { proxy, method, args ->
            when {
                method.name == "excludedFolders" -> excludedPaths(project)
                method.name == "equals" -> proxy === args?.get(0)
                method.name == "hashCode" -> System.identityHashCode(proxy)
                method.name == "toString" -> "KotlinOtherSourcesExclude[${project.projectDirectory.path}]"
                else -> null
            }
        })
}

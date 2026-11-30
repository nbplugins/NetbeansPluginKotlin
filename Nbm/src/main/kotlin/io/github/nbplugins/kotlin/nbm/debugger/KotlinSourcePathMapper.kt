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

import com.intellij.psi.util.PsiTreeUtil
import io.github.nbplugins.kotlin.nbm.projectsextensions.KotlinProjectHelper.isMavenProject
import io.github.nbplugins.kotlin.nbm.projectsextensions.maven.MavenHelper
import org.jetbrains.kotlin.builder.KotlinPsiManager
import org.jetbrains.kotlin.fileClasses.JvmFileClassUtil
import org.jetbrains.kotlin.log.KotlinLogger
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtFile
import org.netbeans.api.project.Project
import org.openide.filesystems.FileObject

/**
 * Maps a path reported by the debugger to a Kotlin source file.
 *
 * The JPDA debugger resolves a stack frame to a source path taken from the Kotlin SMAP: for
 * a class that is `some/pkg/FileKt`, for a nested or anonymous class `some/pkg/File$Nested`.
 * The SMAP records the *class* internal name, not the `.kt` file name, so the only way to find
 * the source is to compare the path with the fully qualified names of the classes and the
 * file facade ([JvmFileClassUtil]) in the project's Kotlin files.
 */
object KotlinSourcePathMapper {

    /**
     * Finds the Kotlin source file of [project] (including Kotlin sources of Maven dependency
     * projects) that defines the class named by [relativePath].
     *
     * Exact class/facade matches are preferred over enclosing-class matches, so a class that is
     * itself present in the project is never shadowed by a file whose class name is only a prefix
     * of the searched one.
     *
     * @param project the project to search
     * @param relativePath slash-separated class path such as `some/pkg/File$Nested`
     * @return the source file, or `null` when no Kotlin file matches
     */
    @JvmStatic
    fun findSourceFile(project: Project, relativePath: String): FileObject? {
        if (relativePath.isEmpty()) return null
        val sources = collectSources(project)
        return sources.firstOrNull { (_, ktFile) -> exactMatch(ktFile, relativePath) }?.first
                ?: sources.firstOrNull { (_, ktFile) -> matches(ktFile, relativePath) }?.first
    }

    /**
     * Tests whether [ktFile] is the Kotlin source of the class named by [relativePath].
     *
     * Matches a class whose fully qualified name equals the path (nested classes are also
     * accepted in `$`-separated form, as JDI reports JVM names), a class enclosing an
     * anonymous/local class, or the file facade of top-level declarations.
     *
     * @param ktFile parsed Kotlin file
     * @param relativePath slash-separated class path
     * @return `true` when the file contains the declaration of the class
     */
    @JvmStatic
    fun matches(ktFile: KtFile, relativePath: String): Boolean {
        if (relativePath.isEmpty()) return false
        val dotPath = relativePath.replace('/', '.')
        if (!packageMatches(ktFile, dotPath)) return false
        return classMatches(ktFile, dotPath) || facadeMatches(ktFile, dotPath)
    }

    /**
     * Collects the parsed Kotlin files of [project] and, for Maven projects, of the projects
     * it depends on (sources that may be open in the debugger as well).
     */
    private fun collectSources(project: Project): List<Pair<FileObject, KtFile>> {
        val files = LinkedHashSet<FileObject>()
        files.addAll(KotlinPsiManager.getFilesByProject(project, true))
        if (project.isMavenProject()) {
            for (dependency in MavenHelper.getDependencyProjects(project)) {
                files.addAll(KotlinPsiManager.getFilesByProject(dependency, false))
            }
        }
        return files.mapNotNull { file ->
            try {
                KotlinPsiManager.getParsedFile(file)?.let { file to it }
            } catch (ex: Exception) {
                // A single unparsable file must not break source resolution for the session.
                KotlinLogger.INSTANCE.logWarning("Could not parse $file for the debugger: $ex")
                null
            }
        }
    }

    /** Cheap filter: the file's package must be a prefix of the searched path. */
    private fun packageMatches(ktFile: KtFile, dotPath: String): Boolean {
        val packageName = ktFile.packageFqName.asString()
        return packageName.isEmpty() || dotPath.startsWith("$packageName.")
    }

    private fun classNames(ktFile: KtFile): Sequence<String> =
            PsiTreeUtil.findChildrenOfType(ktFile, KtClass::class.java)
                    .asSequence()
                    .mapNotNull { it.fqName?.asString() }

    private fun facadeName(ktFile: KtFile): String? =
            try {
                JvmFileClassUtil.getFileClassInfoNoResolve(ktFile).facadeClassFqName.asString()
            } catch (ex: RuntimeException) {
                null
            }

    /** Exact match: the path names a top-level class, a nested class or the file facade. */
    private fun exactMatch(ktFile: KtFile, relativePath: String): Boolean {
        val dotPath = relativePath.replace('/', '.')
        if (!packageMatches(ktFile, dotPath)) return false
        if (classNames(ktFile).any { it == dotPath }) return true
        if (relativePath.indexOf('$') >= 0) {
            val nestedPath = dotPath.replace('$', '.')
            if (classNames(ktFile).any { it == nestedPath }) return true
        }
        return facadeName(ktFile) == dotPath
    }

    /**
     * Loose match: the path belongs to a class nested in (or a lambda declared in) a declaration
     * of this file, so the enclosing class or the facade is a prefix of the path.
     */
    private fun classMatches(ktFile: KtFile, dotPath: String): Boolean {
        val nestedPath = dotPath.replace('$', '.')
        return classNames(ktFile).any { className ->
            nestedPath == className || nestedPath.startsWith("$className.")
        }
    }

    private fun facadeMatches(ktFile: KtFile, dotPath: String): Boolean {
        val facade = facadeName(ktFile) ?: return false
        val nestedPath = dotPath.replace('$', '.')
        return nestedPath == facade || nestedPath.startsWith("$facade.")
    }
}

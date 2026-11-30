/**
 * *****************************************************************************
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
 ******************************************************************************
 */
package io.github.nbplugins.kotlin.nbm.debugger;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import io.github.nbplugins.kotlin.nbm.projectsextensions.KotlinProjectHelper;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ui.OpenProjects;
import org.netbeans.spi.debugger.ContextProvider;
import org.netbeans.spi.debugger.jpda.SourcePathProvider;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.URLMapper;

/**
 * Resolves Kotlin class paths reported by the JPDA debugger to the Kotlin source files.
 *
 * <p>The provider answers only for paths that name Kotlin classes, Kotlin source files or Kotlin
 * file facades; all other questions are left to the default Java {@code SourcePathProvider},
 * which is registered next to this one. The debugger composes every registered provider into a
 * compound provider, so returning {@code null}/empty values here does not hide Java sources.</p>
 *
 * <p>Unlike the original implementation, this class does not extend the friend-only
 * {@code org.netbeans.modules.debugger.jpda.projects.SourcePathProviderImpl}; the lookup is done by
 * {@link KotlinSourcePathMapper}. The session's own source roots are read through the public
 * {@link SourcePathProvider} SPI, so the sources of the debugged project take precedence over an
 * identically named class in another open project.</p>
 *
 * @author Alexander.Baratynski
 */
public class KotlinSourcePathProvider extends SourcePathProvider {

    /** Maximum number of resolved paths kept in the cache. */
    private static final int URL_CACHE_SIZE = 100;

    private static final String[] EMPTY = new String[0];

    /** Extension of Java source paths, which belong to the default Java provider. */
    private static final String JAVA_EXTENSION = ".java";

    /** Debugger session context; {@code null} when the provider is created outside a session. */
    private final ContextProvider contextProvider;

    /** Access-ordered cache {@code relativePath -> url}, guarded by itself. */
    private final Map<String, String> urlCache =
            Collections.synchronizedMap(new LinkedHashMap<String, String>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > URL_CACHE_SIZE;
                }
            });

    private final PropertyChangeSupport propertyChangeSupport = new PropertyChangeSupport(this);

    /**
     * Creates the provider without a debugger context; used when the provider is instantiated
     * outside a session.
     */
    public KotlinSourcePathProvider() {
        this.contextProvider = null;
    }

    /**
     * Creates the provider for a debugger session.
     *
     * @param contextProvider the debugger session context, used to read the session's source roots
     */
    public KotlinSourcePathProvider(ContextProvider contextProvider) {
        this.contextProvider = contextProvider;
    }

    /**
     * Returns no relative path: the default Java provider answers this question for Java sources,
     * and Kotlin sources are located by {@link #getURL} only.
     *
     * @param url resource url
     * @param directorySeparator requested directory separator
     * @param includeExtension whether the extension should be included
     * @return always {@code null}
     */
    @Override
    public String getRelativePath(String url, char directorySeparator, boolean includeExtension) {
        return null;
    }

    /**
     * Translates a Kotlin class path (for example {@code some/pkg/FileKt}) to the url of the
     * Kotlin source file that declares it.
     *
     * <p>Successful resolutions are cached, but the cache key contains the session's source
     * roots: when the session switches to another set of roots (for example another checkout of
     * the same sources), the previously cached urls no longer apply. A cached url is also
     * revalidated against the file system, because a Kotlin file may be renamed or moved while
     * its class name (and thus its class path) stays the same. Misses are not cached at all: a
     * path may be requested before its project is opened, and the provider is not notified about
     * project or source changes.</p>
     *
     * <p>Java source paths are rejected immediately: the default Java provider resolves them, and
     * scanning Kotlin sources for them would read unrelated projects.</p>
     *
     * @param relativePath slash-separated class path reported by the debugger
     * @param global whether the global path should be used (not used; open projects are searched)
     * @return the source url, or {@code null} when no Kotlin source matches
     */
    @Override
    public String getURL(String relativePath, boolean global) {
        if (relativePath == null || relativePath.isEmpty() || relativePath.endsWith(JAVA_EXTENSION)) {
            return null;
        }
        String[] sessionRoots = sessionSourceRoots();
        String cacheKey = cacheKey(relativePath, sessionRoots);
        String cached = urlCache.get(cacheKey);
        if (cached != null) {
            if (isExistingFile(cached)) {
                return cached;
            }
            urlCache.remove(cacheKey);
        }
        String url = resolve(relativePath, sessionRoots);
        if (url != null) {
            urlCache.put(cacheKey, url);
        }
        return url;
    }

    /**
     * Tells whether the url still points to an existing file.
     *
     * @param url a previously resolved source url
     * @return {@code true} when the file exists and is valid
     */
    private static boolean isExistingFile(String url) {
        try {
            FileObject file = URLMapper.findFileObject(new URL(url));
            return file != null && file.isValid();
        } catch (MalformedURLException ex) {
            return false;
        }
    }

    /**
     * Builds the cache key of a path. The session roots participate in the key so that a change
     * of the roots invalidates the previously resolved urls.
     *
     * @param relativePath slash-separated class path
     * @param sessionRoots the session's source roots, in their reported order
     * @return the cache key
     */
    private static String cacheKey(String relativePath, String[] sessionRoots) {
        if (sessionRoots.length == 0) {
            return relativePath;
        }
        // '\u0000' cannot occur in a file-system path or a class name.
        return String.join("\u0000", sessionRoots) + '\u0000' + relativePath;
    }

    /**
     * Searches the open Kotlin projects for the source of the given class path, preferring the
     * files under the source roots of the current debugger session.
     *
     * @param relativePath slash-separated class path
     * @param sessionRoots the session's source roots, in their reported order
     * @return the source url, or {@code null}
     */
    private static String resolve(String relativePath, String[] sessionRoots) {
        if (sessionRoots.length > 0) {
            String url = resolveInOpenProjects(relativePath, sessionRoots);
            if (url != null) {
                return url;
            }
        }
        return resolveInOpenProjects(relativePath, null);
    }

    /**
     * Searches the Kotlin source files of the open projects for the given path.
     *
     * @param relativePath slash-separated class path
     * @param rootPaths absolute source roots to restrict the search to, or {@code null} to
     *        search the whole projects
     * @return the source url, or {@code null}
     */
    private static String resolveInOpenProjects(String relativePath, String[] rootPaths) {
        for (Project project : OpenProjects.getDefault().getOpenProjects()) {
            if (!KotlinProjectHelper.INSTANCE.checkProject(project)) {
                continue;
            }
            FileObject file = rootPaths == null
                    ? KotlinSourcePathMapper.findSourceFile(project, relativePath)
                    : KotlinSourcePathMapper.findSourceFileUnderRoots(project, relativePath, rootPaths);
            if (file != null) {
                return file.toURL().toString();
            }
        }
        return null;
    }

    /**
     * Reads the source roots of the current debugger session from the other providers registered
     * in it (the default Java provider reports the project and library sources).
     *
     * <p>A provider constructed for the global debugger root has no session properties, so its
     * {@code getSourceRoots} can fail; such a provider simply contributes nothing.</p>
     *
     * @return absolute source roots of the session, empty when they are not available
     */
    private String[] sessionSourceRoots() {
        if (contextProvider == null) {
            return EMPTY;
        }
        try {
            Set<String> roots = new LinkedHashSet<>();
            for (SourcePathProvider provider : contextProvider.lookup(null, SourcePathProvider.class)) {
                if (provider == this) {
                    continue;
                }
                String[] providerRoots = provider.getSourceRoots();
                if (providerRoots != null) {
                    Collections.addAll(roots, providerRoots);
                }
            }
            return roots.toArray(new String[0]);
        } catch (RuntimeException | LinkageError ex) {
            // The session lookup is optional: fall back to scanning the open projects.
            return EMPTY;
        }
    }

    /**
     * Returns no source roots: the default Java provider reports the source roots for the whole
     * session, and duplicating them here would make the debugger show every root twice.
     *
     * @return an empty array
     */
    @Override
    public String[] getSourceRoots() {
        return EMPTY;
    }

    /**
     * Ignores the source roots: they are managed by the default Java provider.
     *
     * @param sourceRoots the requested source roots
     */
    @Override
    public void setSourceRoots(String[] sourceRoots) {
    }

    /**
     * Returns no original source roots, see {@link #getSourceRoots()}.
     *
     * @return an empty array
     */
    @Override
    public String[] getOriginalSourceRoots() {
        return EMPTY;
    }

    /**
     * Adds a listener notified when the source path changes.
     *
     * @param l the listener
     */
    @Override
    public void addPropertyChangeListener(PropertyChangeListener l) {
        propertyChangeSupport.addPropertyChangeListener(l);
    }

    /**
     * Removes a source path listener.
     *
     * @param l the listener
     */
    @Override
    public void removePropertyChangeListener(PropertyChangeListener l) {
        propertyChangeSupport.removePropertyChangeListener(l);
    }
}

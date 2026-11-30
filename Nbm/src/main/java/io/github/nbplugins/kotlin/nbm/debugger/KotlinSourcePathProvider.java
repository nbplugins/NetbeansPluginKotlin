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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import io.github.nbplugins.kotlin.nbm.projectsextensions.KotlinProjectHelper;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ui.OpenProjects;
import org.netbeans.spi.debugger.ContextProvider;
import org.netbeans.spi.debugger.jpda.SourcePathProvider;
import org.openide.filesystems.FileObject;

/**
 * Resolves Kotlin class paths reported by the JPDA debugger to the Kotlin source files.
 *
 * <p>The provider answers only for paths that name Kotlin classes or Kotlin file facades; all
 * other questions are left to the default Java {@code SourcePathProvider}, which is registered
 * next to this one. The debugger composes every registered provider into a compound provider, so
 * returning {@code null}/empty values here does not hide Java sources.</p>
 *
 * <p>Unlike the original implementation, this class does not extend the friend-only
 * {@code org.netbeans.modules.debugger.jpda.projects.SourcePathProviderImpl}; the lookup is done by
 * {@link KotlinSourcePathMapper}.</p>
 *
 * @author Alexander.Baratynski
 */
public class KotlinSourcePathProvider extends SourcePathProvider {

    /** Maximum number of resolved paths kept in the cache. */
    private static final int URL_CACHE_SIZE = 100;

    /** Cache value for a path that did not resolve to any Kotlin source. */
    private static final String NOT_FOUND = "";

    private static final String[] EMPTY = new String[0];

    /** Access-ordered cache {@code relativePath -> url or NOT_FOUND}, guarded by itself. */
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
    }

    /**
     * Creates the provider for a debugger session.
     *
     * @param contextProvider the debugger session context (not used by this provider)
     */
    public KotlinSourcePathProvider(ContextProvider contextProvider) {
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
     * @param relativePath slash-separated class path reported by the debugger
     * @param global whether the global path should be used (not used; open projects are searched)
     * @return the source url, or {@code null} when no Kotlin source matches
     */
    @Override
    public String getURL(String relativePath, boolean global) {
        if (relativePath == null || relativePath.isEmpty()) {
            return null;
        }
        String cached = urlCache.get(relativePath);
        if (cached == null) {
            String url = resolve(relativePath);
            cached = url == null ? NOT_FOUND : url;
            urlCache.put(relativePath, cached);
        }
        return NOT_FOUND.equals(cached) ? null : cached;
    }

    /**
     * Searches the open Kotlin projects for the source of the given class path.
     *
     * @param relativePath slash-separated class path
     * @return the source url, or {@code null}
     */
    private static String resolve(String relativePath) {
        for (Project project : OpenProjects.getDefault().getOpenProjects()) {
            if (!KotlinProjectHelper.INSTANCE.checkProject(project)) {
                continue;
            }
            FileObject file = KotlinSourcePathMapper.findSourceFile(project, relativePath);
            if (file != null) {
                return file.toURL().toString();
            }
        }
        return null;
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

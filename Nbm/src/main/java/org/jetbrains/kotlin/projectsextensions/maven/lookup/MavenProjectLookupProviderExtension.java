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
package org.jetbrains.kotlin.projectsextensions.maven.lookup;

import io.github.nbplugins.kotlin.nbm.projectsextensions.KotlinProjectSources;
import io.github.nbplugins.kotlin.nbm.projectsextensions.maven.KotlinOtherSourcesExclude;
import io.github.nbplugins.kotlin.nbm.projectsextensions.maven.MavenProjectOpenedHook;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.kotlin.projectsextensions.KotlinPrivilegedTemplates;
import org.netbeans.api.project.Project;
import org.netbeans.spi.project.LookupProvider;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;

/**
 * Adds the Kotlin-specific services to the lookup of a Maven project.
 *
 * The Maven project's lookup is built while the project itself is being loaded, so a failure
 * here prevents the project from opening at all. Every service added here must therefore be
 * safe to construct: the optional Maven "other sources" exclusion is created through a proxy
 * (see {@link KotlinOtherSourcesExclude}) and is simply skipped when unavailable.
 *
 * @author Alexander.Baratynski
 */
public class MavenProjectLookupProviderExtension implements LookupProvider {

    /**
     * Creates the additional lookup of a Maven project.
     *
     * @param lkp lookup of the project being loaded
     * @return lookup containing the Kotlin project services, including the other-sources
     *         exclusion when the Maven SPI is available
     */
    @Override
    public Lookup createAdditionalLookup(Lookup lkp) {
        Project project = lkp.lookup(Project.class);

        List<Object> content = new ArrayList<>(4);
        content.add(new KotlinPrivilegedTemplates());
        content.add(new MavenProjectOpenedHook(project));
        content.add(new KotlinProjectSources(project));
        Object otherSourcesExclude = KotlinOtherSourcesExclude.create(project);
        if (otherSourcesExclude != null) {
            content.add(otherSourcesExclude);
        }
        return Lookups.fixed(content.toArray());
    }

}

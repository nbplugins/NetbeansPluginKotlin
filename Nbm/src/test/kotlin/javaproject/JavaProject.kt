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
package javaproject

import javaproject.mockservices.MockActiveDocumentProvider
import javaproject.mockservices.MockEditorMimeTypesImpl
import javaproject.mockservices.MockFileOwnerQueryImplementation
import javaproject.mockservices.MockKotlinParserFactory
import javaproject.mockservices.MockOpenProjectsTrampoline
import javaproject.mockservices.TestEnvironmentFactory
import org.netbeans.api.java.platform.JavaPlatformManager
import org.netbeans.api.project.Project
import org.netbeans.api.project.ProjectManager
import org.netbeans.api.project.ui.OpenProjects
import org.netbeans.junit.MockServices
import org.netbeans.junit.NbTestCase
import org.netbeans.modules.java.source.parsing.JavacParserFactory
import org.netbeans.modules.parsing.implspi.EnvironmentFactory
import org.netbeans.modules.project.ant.AntBasedProjectFactorySingleton
import org.openide.util.Lookup

/**
 *
 * @author Alexander.Baratynski
 */
object JavaProject : NbTestCase("Java project") {

    /** Mock service classes installed into the global lookup; see [ensureMockServices]. */
    private val MOCK_SERVICES = arrayOf(
            JavaAntBasedProjectType::class.java,
            AntBasedProjectFactorySingleton::class.java,
            org.netbeans.modules.project.ant.StandardAntArtifactQueryImpl::class.java,
            TestEnvironmentFactory::class.java,
            MockKotlinParserFactory::class.java,
            MockActiveDocumentProvider::class.java,
            MockOpenProjectsTrampoline::class.java,
            JavaPlatformManager::class.java,
            JavacParserFactory::class.java,
            MockEditorMimeTypesImpl::class.java,
            MockFileOwnerQueryImplementation::class.java)

    /** Whether [MOCK_SERVICES] were registered at least once by [ensureMockServices]. */
    private var mockServicesRegistered = false

    val javaProject: Project

    init {
        ensureMockServices()
        javaProject = createJavaProject()
        MockFileOwnerQueryImplementation.project = javaProject
        OpenProjects.getDefault().open(arrayOf<Project>(javaProject), false)
    }

    /**
     * Makes the mock services visible through `Lookup.getDefault`, registering them on the
     * first call and repairing the registration when they are no longer visible.
     *
     * [MockServices.setServices] installs the services by setting a special context class
     * loader and resetting the default lookup. That only takes effect while the default lookup
     * has not been created yet. When another test class touches `Lookup.getDefault` first,
     * NetBeans materializes [org.netbeans.core.startup.MainLookup] (the `core-startup` `Lookup`
     * service) with delegates built from the plain class loader, the mock services are invisible
     * for the rest of the test run, and tests that need them fail — for example the parsing API
     * throws `EnvironmentFactory missing` and `FileOwnerQuery` finds no project owner. Since the
     * test-class order is the (non-deterministic) file-system order, such runs fail only
     * sometimes.
     *
     * Re-registering still repairs that state: [MockServices.setServices] replaces
     * `MainLookup`'s class-loader delegates, so the services become visible again. The default
     * lookup is queried only after the first registration, so the first call never materializes
     * `Lookup.getDefault` before the mock services exist.
     */
    @Synchronized
    fun ensureMockServices() {
        if (!mockServicesRegistered) {
            MockServices.setServices(*MOCK_SERVICES)
            mockServicesRegistered = true
            return
        }
        if (Lookup.getDefault().lookup(EnvironmentFactory::class.java) == null) {
            MockServices.setServices(*MOCK_SERVICES)
        }
    }

    private fun createJavaProject(): Project {
        return ProjectManager.getDefault().findProject(JavaProjectUnzipper.INSTANCE.getTestProject())
    }
}
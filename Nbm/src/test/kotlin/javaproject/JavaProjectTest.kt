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

import javaproject.mockservices.MockEditorMimeTypesImpl
import org.netbeans.junit.MockServices
import org.netbeans.junit.NbTestCase
import org.netbeans.modules.parsing.implspi.EnvironmentFactory
import org.openide.util.Lookup

/**
 * Tests for the mock-services registration of [JavaProject].
 *
 * The mock services are shared by all test classes of the module and live in the global lookup,
 * so these tests check that [JavaProject.ensureMockServices] keeps them visible no matter what
 * earlier test classes did to the global lookup.
 */
class JavaProjectTest : NbTestCase("Java project mock services") {

    /**
     * When another test class replaces the mock services with its own set, a later test must be
     * able to restore them. Without the repair the parsing API would fail with
     * `EnvironmentFactory missing` for the rest of the run, and which test fails would depend
     * on the (file-system) order of the test classes.
     */
    fun testEnsureMockServicesRestoresUnregisteredServices() {
        JavaProject.ensureMockServices()
        try {
            MockServices.setServices(MockEditorMimeTypesImpl::class.java)
            assertNull("the replaced service set must not see the parsing environment",
                    Lookup.getDefault().lookup(EnvironmentFactory::class.java))
        } finally {
            JavaProject.ensureMockServices()
        }
        assertNotNull("the parsing environment must be visible again",
                Lookup.getDefault().lookup(EnvironmentFactory::class.java))
    }

    /** A repeated call must neither throw nor unregister the services. */
    fun testEnsureMockServicesIsIdempotent() {
        JavaProject.ensureMockServices()
        JavaProject.ensureMockServices()
        assertNotNull(Lookup.getDefault().lookup(EnvironmentFactory::class.java))
    }
}

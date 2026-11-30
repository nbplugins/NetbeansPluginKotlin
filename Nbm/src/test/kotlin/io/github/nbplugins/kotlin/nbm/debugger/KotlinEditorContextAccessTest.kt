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

import javaproject.JavaProject
import org.netbeans.junit.NbTestCase

/**
 * Unit tests for [KotlinEditorContextAccess]: the lookup must never throw, even when no debugger
 * is present, and repeated lookups must return the same service instance.
 */
class KotlinEditorContextAccessTest : NbTestCase("Kotlin editor context access") {

    override fun setUp() {
        super.setUp()
        // The debugger API starts global lookups on its own threads; make sure the test JVM has
        // the mock services even when an earlier test class materialized the default lookup.
        JavaProject.ensureMockServices()
    }

    fun testGetDoesNotThrow() {
        // The debugger is usually absent in the test harness; the call must return null then.
        KotlinEditorContextAccess.get()
    }

    fun testGetIsStable() {
        assertEquals(KotlinEditorContextAccess.get(), KotlinEditorContextAccess.get())
    }
}

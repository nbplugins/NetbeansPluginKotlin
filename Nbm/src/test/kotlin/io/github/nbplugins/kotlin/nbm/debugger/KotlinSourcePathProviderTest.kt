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

import java.beans.PropertyChangeListener
import org.netbeans.junit.NbTestCase

/**
 * Unit tests for [KotlinSourcePathProvider] that do not need an open project: the empty answers
 * this compound provider gives to the questions owned by the default Java provider.
 */
class KotlinSourcePathProviderTest : NbTestCase("Kotlin source path provider") {

    private val provider = KotlinSourcePathProvider()

    fun testJavaSourcePathIsRejected() {
        assertNull(provider.getURL("some/pkg/Foo.java", false))
    }

    fun testNullAndEmptyPathsAreRejected() {
        assertNull(provider.getURL(null, false))
        assertNull(provider.getURL("", false))
    }

    fun testRelativePathIsLeftToTheJavaProvider() {
        assertNull(provider.getRelativePath("file:/tmp/Foo.kt", '/', true))
    }

    fun testSourceRootsAreEmpty() {
        assertEquals(0, provider.sourceRoots.size)
        assertEquals(0, provider.originalSourceRoots.size)
    }

    fun testSetSourceRootsIsIgnored() {
        provider.sourceRoots = arrayOf("/tmp")
        assertEquals(0, provider.sourceRoots.size)
    }

    fun testPropertyChangeListenersAreAccepted() {
        val listener = PropertyChangeListener { }
        provider.addPropertyChangeListener(listener)
        provider.removePropertyChangeListener(listener)
    }
}

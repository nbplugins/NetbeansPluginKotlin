/*******************************************************************************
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
package javaproject.mockservices

import org.netbeans.api.project.Project
import org.netbeans.spi.project.FileOwnerQueryImplementation
import org.openide.filesystems.FileObject
import org.openide.filesystems.FileUtil
import org.openide.filesystems.URLMapper
import java.net.URI

/**
 * Test-only [FileOwnerQueryImplementation] resolving files inside the mock test
 * project back to that project.
 *
 * <p>The mock Ant project is created before the NetBeans module system starts.
 * Starting it lazily later in the same JVM replaces the project manager used by
 * the default owner query, so `FileOwnerQuery.getOwner` starts returning `null`
 * for files that were owned before. This mock keeps ownership stable regardless
 * of test execution order.
 */
class MockFileOwnerQueryImplementation : FileOwnerQueryImplementation {

    override fun getOwner(file: FileObject): Project? {
        val project = project ?: return null
        val root = project.projectDirectory
        return if (file == root || FileUtil.isParentOf(root, file)) project else null
    }

    override fun getOwner(file: URI): Project? {
        val fileObject = URLMapper.findFileObject(file.toURL()) ?: return null
        return getOwner(fileObject)
    }

    companion object {
        /** The test project set by [javaproject.JavaProject] once it is created. */
        @Volatile
        var project: Project? = null
    }
}

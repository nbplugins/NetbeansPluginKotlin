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

import org.jetbrains.kotlin.log.KotlinLogger
import org.netbeans.api.debugger.DebuggerManager
import org.netbeans.spi.debugger.jpda.EditorContext

/**
 * Provides access to the debugger's [EditorContext] through public NetBeans SPI.
 *
 * The debugger module used to be reached through
 * `org.netbeans.modules.debugger.jpda.EditorContextBridge`, which is friend-only for the
 * `debugger.jpda` module and therefore cannot be loaded from this plugin. The bridge only
 * wraps [DebuggerManager.lookupFirst] over the [EditorContext] service, so the lookup is
 * performed here directly.
 *
 * No compound provider is needed: NetBeans registers exactly one [EditorContext]
 * implementation (`EditorContextImpl`), so the first result is the only one.
 */
object KotlinEditorContextAccess {

    /** Cached service instance; `null` is never cached so a lookup can succeed later. */
    @Volatile
    private var cached: EditorContext? = null

    /**
     * Returns the debugger [EditorContext], or `null` when the debugger module is not
     * available (for example in a trimmed-down IDE) or the lookup fails.
     *
     * @return the editor context service, or `null`
     */
    @JvmStatic
    fun get(): EditorContext? {
        cached?.let { return it }
        return try {
            DebuggerManager.getDebuggerManager()
                    .lookupFirst(null, EditorContext::class.java)
                    ?.also { cached = it }
        } catch (ex: Throwable) {
            KotlinLogger.INSTANCE.logWarning("Kotlin editor context is not available: $ex")
            null
        }
    }
}

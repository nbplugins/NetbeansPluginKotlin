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

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.swing.SwingUtilities;
import kotlin.Pair;
import org.netbeans.api.debugger.ActionsManager;
import org.netbeans.api.debugger.Breakpoint;
import org.netbeans.api.debugger.DebuggerManager;
import org.netbeans.api.debugger.jpda.JPDABreakpoint;
import org.netbeans.api.debugger.jpda.JPDADebugger;
import org.netbeans.api.debugger.jpda.LineBreakpoint;
import org.netbeans.api.debugger.jpda.MethodBreakpoint;
import org.netbeans.api.debugger.jpda.event.JPDABreakpointEvent;
import org.netbeans.api.debugger.jpda.event.JPDABreakpointListener;
import org.netbeans.spi.debugger.ActionsProvider;
import org.netbeans.spi.debugger.ActionsProviderSupport;
import org.netbeans.spi.debugger.ContextProvider;
import org.netbeans.spi.debugger.jpda.EditorContext;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.URLMapper;

/**
 * Toggles a breakpoint in the Kotlin file currently shown in the editor.
 *
 * <p>The provider handles the {@code toggleBreakpoint} action for the {@code text/x-kotlin} MIME
 * type and asks the debugger's {@link EditorContext} for the current position. The context is
 * obtained through {@link KotlinEditorContextAccess} (public SPI) instead of the friend-only
 * {@code EditorContextBridge}.</p>
 *
 * @author Alexander.Baratynski
 */
@ActionsProvider.Registrations({
    @ActionsProvider.Registration(path="", actions={ "toggleBreakpoint" }, activateForMIMETypes={ KotlinToggleBreakpointActionProvider.KOTLIN_MIME_TYPE }),
    @ActionsProvider.Registration(path="netbeans-JPDASession", actions={ "toggleBreakpoint" }, activateForMIMETypes={ KotlinToggleBreakpointActionProvider.KOTLIN_MIME_TYPE })
})
public class KotlinToggleBreakpointActionProvider extends ActionsProviderSupport
        implements PropertyChangeListener {

    /** MIME type of Kotlin sources, as registered by the plugin's language support. */
    static final String KOTLIN_MIME_TYPE = "text/x-kotlin";

    private JPDADebugger debugger;
    private final Map<Breakpoint, Object> annotations = new HashMap<>();

    /**
     * Creates the provider for the global debugger root, where no session (and thus no
     * {@link JPDADebugger}) exists.
     */
    public KotlinToggleBreakpointActionProvider() {
        addEditorContextListener();
        enableAllActions();
    }

    /**
     * Creates the provider for a debugger session.
     *
     * @param lookupProvider the session context; the {@link JPDADebugger} may be absent when the
     *                       provider is instantiated for the global debugger root
     */
    public KotlinToggleBreakpointActionProvider(ContextProvider lookupProvider) {
        debugger = lookupProvider.lookupFirst(null, JPDADebugger.class);
        if (debugger != null) {
            debugger.addPropertyChangeListener(JPDADebugger.PROP_STATE, this);
        }
        enableAllActions();
        addEditorContextListener();
    }

    /** Registers this provider as a listener of the editor context, when available. */
    private void addEditorContextListener() {
        EditorContext context = KotlinEditorContextAccess.get();
        if (context != null) {
            context.addPropertyChangeListener(this);
        }
    }

    private void destroy() {
        if (debugger != null) {
            debugger.removePropertyChangeListener(JPDADebugger.PROP_STATE, this);
            debugger = null;
        }
        EditorContext context = KotlinEditorContextAccess.get();
        if (context != null) {
            context.removePropertyChangeListener(this);
        }
    }

    /**
     * The action is enabled only while a Kotlin editor has focus.
     *
     * <p>{@code activateForMIMETypes} controls the lazy activation of the provider, not the
     * dispatch after activation: without this check the provider would stay enabled in Java
     * editors too, where the default Java provider also handles {@code toggleBreakpoint}.</p>
     *
     * @param action the debugger action
     * @return {@code true} when the action is {@code toggleBreakpoint} and the current editor
     *         shows a Kotlin file
     */
    @Override
    public boolean isEnabled(Object action) {
        return ActionsManager.ACTION_TOGGLE_BREAKPOINT.equals(action) && isKotlinEditor();
    }

    /** Tells whether the current editor shows a Kotlin file with a valid caret position. */
    private static boolean isKotlinEditor() {
        return isKotlinEditor(KotlinEditorContextAccess.get());
    }

    /**
     * Tells whether the given context points at a Kotlin file with a valid caret position.
     *
     * @param context the editor context, may be {@code null}
     * @return {@code true} when the current editor shows a Kotlin file
     */
    private static boolean isKotlinEditor(EditorContext context) {
        if (context == null || context.getCurrentLineNumber() < 0) {
            return false;
        }
        String url = context.getCurrentURL();
        if (url == null || url.trim().isEmpty()) {
            return false;
        }
        try {
            FileObject file = URLMapper.findFileObject(new URL(url));
            return file != null && KOTLIN_MIME_TYPE.equals(file.getMIMEType());
        } catch (MalformedURLException ex) {
            return false;
        }
    }

    @Override
    public void doAction(Object o) {
        EditorContext context = KotlinEditorContextAccess.get();
        if (!isKotlinEditor(context)) {
            return;
        }
        DebuggerManager manager = DebuggerManager.getDebuggerManager();
        JPDABreakpoint breakpoint;

        final int lineNumber = context.getCurrentLineNumber();
        if (lineNumber < 0) {
            return;
        }
        final String urlStr = context.getCurrentURL();
        if (urlStr == null || urlStr.trim().isEmpty()) {
            return;
        }

        Pair<String, String> functionNameAndClassName = KotlinDebugUtils.getFunctionNameAndContainingClass(urlStr, lineNumber);
        if (functionNameAndClassName != null) {
            MethodBreakpoint mBr = KotlinDebugUtils.findMethodBreakpoint(manager, functionNameAndClassName.getFirst(),
                    functionNameAndClassName.getSecond());
            if (mBr != null) {
                manager.removeBreakpoint(mBr);
                removeAnnotation(context, mBr);
                return;
            }
            breakpoint = MethodBreakpoint.create(functionNameAndClassName.getFirst(),
                    functionNameAndClassName.getSecond());
        } else {
            LineBreakpoint lBr = KotlinDebugUtils.findBreakpoint(urlStr, lineNumber);
            if (lBr != null) {
                manager.removeBreakpoint(lBr);
                removeAnnotation(context, lBr);
                return;
            }
            breakpoint = LineBreakpoint.create(urlStr, lineNumber);
            String className = KotlinDebugUtils.getPreferredClassName(urlStr, lineNumber);
            if (className == null) {
                className = "";
            }
            ((LineBreakpoint) breakpoint).setPreferredClassName(className);
        }

        breakpoint.addJPDABreakpointListener(new JPDABreakpointListener() {
            @Override
            public void breakpointReached(final JPDABreakpointEvent event) {
                SwingUtilities.invokeLater(new Runnable() {
                    @Override
                    public void run() {
                        EditorContext current = KotlinEditorContextAccess.get();
                        if (current != null) {
                            current.showSource(urlStr, lineNumber, null);
                        }
                    }
                });
            }
        });

        Object annotation = KotlinDebugUtils.annotate(breakpoint, urlStr, lineNumber);
        if (annotation != null) {
            annotations.put(breakpoint, annotation);
        }
        manager.addBreakpoint(breakpoint);
    }

    /**
     * Removes the plugin's own breakpoint annotation for a breakpoint being toggled off.
     *
     * @param context the editor context
     * @param breakpoint the breakpoint being removed
     */
    private void removeAnnotation(EditorContext context, Breakpoint breakpoint) {
        Object annotation = annotations.remove(breakpoint);
        if (annotation != null) {
            context.removeAnnotation(annotation);
        }
    }

    @Override
    public Set<?> getActions() {
        return Collections.singleton(ActionsManager.ACTION_TOGGLE_BREAKPOINT);
    }

    @Override
    public void propertyChange(PropertyChangeEvent evt) {
        EditorContext context = KotlinEditorContextAccess.get();
        if (context == null) {
            return;
        }
        String url = context.getCurrentURL();
        FileObject fo;
        try {
            fo = url == null ? null : URLMapper.findFileObject(new URL(url));
        } catch (MalformedURLException ex) {
            fo = null;
        }
        setEnabled(ActionsManager.ACTION_TOGGLE_BREAKPOINT,
                (context.getCurrentLineNumber() >= 0) &&
                        (fo != null && KOTLIN_MIME_TYPE.equals(fo.getMIMEType())));
        if (debugger != null && debugger.getState() == JPDADebugger.STATE_DISCONNECTED) {
            destroy();
        }
    }

    /**
     * Runs the action on the event dispatch thread and reports its completion.
     *
     * <p>The notifier must run even when {@link #doAction} returns early (the editor is not a
     * Kotlin file, no debugger is present) or throws; callers of
     * {@code ActionsManager.postAction} wait for it to finish the action.</p>
     *
     * @param action the debugger action to perform
     * @param actionPerformedNotifier notification run after the action finishes
     */
    @Override
    public void postAction(final Object action, final Runnable actionPerformedNotifier) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                try {
                    doAction(action);
                } finally {
                    actionPerformedNotifier.run();
                }
            }
        });
    }

    private void enableAllActions() {
        setEnabled(ActionsManager.ACTION_TOGGLE_BREAKPOINT, true);
        setEnabled(ActionsManager.ACTION_CONTINUE, true);
        setEnabled(ActionsManager.ACTION_EVALUATE, true);
        setEnabled(ActionsManager.ACTION_FIX, true);
        setEnabled(ActionsManager.ACTION_KILL, true);
        setEnabled(ActionsManager.ACTION_MAKE_CALLEE_CURRENT, true);
        setEnabled(ActionsManager.ACTION_NEW_WATCH, true);
        setEnabled(ActionsManager.ACTION_MAKE_CALLER_CURRENT, true);
        setEnabled(ActionsManager.ACTION_PAUSE, true);
        setEnabled(ActionsManager.ACTION_POP_TOPMOST_CALL, true);
        setEnabled(ActionsManager.ACTION_RESTART, true);
        setEnabled(ActionsManager.ACTION_RUN_INTO_METHOD, true);
        setEnabled(ActionsManager.ACTION_RUN_TO_CURSOR, true);
        setEnabled(ActionsManager.ACTION_START, true);
        setEnabled(ActionsManager.ACTION_STEP_INTO, true);
        setEnabled(ActionsManager.ACTION_STEP_OPERATION, true);
        setEnabled(ActionsManager.ACTION_STEP_OUT, true);
        setEnabled(ActionsManager.ACTION_STEP_OVER, true);
    }
}

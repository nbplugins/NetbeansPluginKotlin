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

import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import javax.swing.text.StyledDocument;
import kotlin.Pair;
import org.jetbrains.kotlin.builder.KotlinPsiManager;
import org.jetbrains.kotlin.fileClasses.JvmFileClassUtil;
import org.jetbrains.kotlin.name.FqName;
import org.jetbrains.kotlin.psi.KtClass;
import org.jetbrains.kotlin.psi.KtClassOrObject;
import org.jetbrains.kotlin.psi.KtDeclaration;
import org.jetbrains.kotlin.psi.KtFile;
import org.jetbrains.kotlin.psi.KtFunction;
import org.jetbrains.kotlin.psi.psiUtil.KtPsiUtilKt;
import org.jetbrains.kotlin.utils.ProjectUtils;
import org.netbeans.api.debugger.Breakpoint;
import org.netbeans.api.debugger.DebuggerManager;
import org.netbeans.api.debugger.jpda.FieldBreakpoint;
import org.netbeans.api.debugger.jpda.JPDABreakpoint;
import org.netbeans.api.debugger.jpda.LineBreakpoint;
import org.netbeans.api.debugger.jpda.MethodBreakpoint;
import org.netbeans.spi.debugger.jpda.EditorContext;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.text.NbDocument;
import org.openide.util.Exceptions;
import org.openide.util.Utilities;

/**
 *
 * @author Alexander.Baratynski
 */
class KotlinDebugUtils {

    private static KtDeclaration findDeclarationBeforeEndOffset(KtFile ktFile, StyledDocument doc, int startOffset, int endOffset, int initialStartOffset) {
        PsiElement element = null;
        if (startOffset > endOffset) {
            return null;
        }

        element = ktFile.findElementAt(startOffset);
        if (element == null) {
            return null;
        }

        KtDeclaration declaration = PsiTreeUtil.getNonStrictParentOfType(element, KtDeclaration.class);

        if (declaration != null && declaration instanceof KtFunction
                && declaration.getTextRange().getStartOffset() < endOffset
                && declaration.getTextRange().getStartOffset() > initialStartOffset) {
            return declaration;
        }

        return findDeclarationBeforeEndOffset(ktFile, doc, element.getTextRange().getEndOffset() + 1, endOffset, initialStartOffset);
    }

    private static KtDeclaration findDeclarationAtLine(KtFile ktFile, StyledDocument doc, int line) {
        int lineNumber = NbDocument.findLineNumber(doc, doc.getLength());
        if (lineNumber == line - 1) {
            return null;
        }
        int startOffset = NbDocument.findLineOffset(doc, line - 1);
        int endOffset = NbDocument.findLineOffset(doc, line);

        return findDeclarationBeforeEndOffset(ktFile, doc, startOffset, endOffset, startOffset);
    }

    private static FileObject getFileObjectFromJar(URL url){
        String separator = "!/";
        String[] pathParts = url.getPath().split(separator);
        if (pathParts.length < 2){
            return null;
        }
        
        URL archiveFile = FileUtil.getArchiveFile(url);
        File jar = FileUtil.archiveOrDirForURL(archiveFile);
        jar = jar.getAbsoluteFile();
        
        FileObject fob = FileUtil.toFileObject(jar);
        fob = FileUtil.getArchiveRoot(fob);
        
        String[] internalPathParts = pathParts[1].split("/");
        for (String pathPart : internalPathParts){
            fob = fob.getFileObject(pathPart);
        }
        return fob;
    }
    
    private static FileObject getFileFromUrlString(String urlStr) {
        try {
            URL url = new URL(urlStr);
            if (url.getProtocol().equals("jar")) {
                return getFileObjectFromJar(url);
            }
            File file = Utilities.toFile(url.toURI());
            if (file == null) {
                return null;
            }
            return FileUtil.toFileObject(file);
        } catch (MalformedURLException | URISyntaxException ex) {
            Exceptions.printStackTrace(ex);
        }
        
        return null;
    }
    
    static Pair<String, String> getFunctionNameAndContainingClass(String urlStr, int lineNumber) {
        String name;
        String classFqName;

        try {
            FileObject fo = getFileFromUrlString(urlStr);
            if (fo == null) {
                return null;
            }
            KtFile ktFile = KotlinPsiManager.INSTANCE.getParsedFile(fo);
            if (ktFile == null) {
                return null;
            }
            StyledDocument doc = ProjectUtils.getDocumentFromFileObject(fo);
            if (doc == null) {
                return null;
            }
            KtDeclaration declaration = findDeclarationAtLine(ktFile, doc, lineNumber);
            if (declaration == null) {
                return null;
            }
            name = declaration.getName();
            if (name == null) {
                return null;
            }
            KtClass containingClass = KtPsiUtilKt.containingClass(declaration);
            if (containingClass != null) {
                FqName fqName = containingClass.getFqName();
                if (fqName != null) {
                    classFqName = fqName.asString();
                } else {
                    classFqName = JvmFileClassUtil.getFileClassInfoNoResolve(ktFile).getFacadeClassFqName().toString();
                }
            } else {
                classFqName = JvmFileClassUtil.getFileClassInfoNoResolve(ktFile).getFacadeClassFqName().toString();
            }
        } catch (IOException ex) {
            Exceptions.printStackTrace(ex);
            return null;
        }

        return new Pair<>(classFqName, name);
    }

    /** Suffix appended to a breakpoint class name; matches all classes generated in that class. */
    private static final String NESTED_CLASS_SUFFIX = "$*";

    /**
     * Computes the class name pattern a Kotlin line breakpoint at {@code line} is submitted to.
     *
     * <p>The name ends with {@code $*}, a JDI suffix filter: it matches the outermost top-level
     * class of the line and every class the Kotlin compiler generates inside it (nested classes,
     * companion objects, anonymous objects and non-inline lambdas). Inline lambdas compile into
     * the top-level class itself, so the exact class name is submitted as well by
     * {@link KotlinBreakpointsClassFilter}.</p>
     *
     * @param urlStr url of the Kotlin file
     * @param line one-based line number of the breakpoint
     * @return the class name pattern, or {@code null} when the file is unknown or cannot be parsed
     */
    static String getPreferredClassName(String urlStr, int line) {
        try {
            FileObject fo = getFileFromUrlString(urlStr);
            if (fo == null) {
                return null;
            }
            KtFile ktFile = KotlinPsiManager.INSTANCE.getParsedFile(fo);
            if (ktFile == null) {
                return null;
            }
            StyledDocument doc = ProjectUtils.getDocumentFromFileObject(fo);
            if (doc == null) {
                return getPreferredClassName(ktFile, -1);
            }
            return getPreferredClassName(ktFile, NbDocument.findLineOffset(doc, line - 1));
        } catch (IOException | RuntimeException ex) {
            Exceptions.printStackTrace(ex);
            return null;
        }
    }

    /**
     * Computes the class name pattern for the declaration covering {@code offset}.
     *
     * <p>The top-level class or object whose text range contains the offset determines the
     * pattern; code of top-level functions and properties, as well as of a file without any
     * top-level class, belongs to the file class returned by
     * {@link JvmFileClassUtil#getFileClassInfoNoResolve(KtFile)}. That file class is used for
     * multi-file Kotlin classes too, where the top-level code compiles into a part class and the
     * facade has another name.</p>
     *
     * @param ktFile parsed Kotlin file
     * @param offset offset in the file, or a negative value when the line offset is unknown
     * @return the outermost class (or file class) name followed by {@code $*}, or {@code null}
     *         when the file class name cannot be computed
     */
    static String getPreferredClassName(KtFile ktFile, int offset) {
        String fileClassName;
        try {
            fileClassName = JvmFileClassUtil.getFileClassInfoNoResolve(ktFile)
                    .getFileClassFqName().asString();
        } catch (RuntimeException ex) {
            return null;
        }
        for (KtDeclaration declaration : ktFile.getDeclarations()) {
            if (!(declaration instanceof KtClassOrObject)
                    || !declaration.getTextRange().contains(offset)) {
                continue;
            }
            FqName fqName = ((KtClassOrObject) declaration).getFqName();
            if (fqName != null) {
                return fqName.asString() + NESTED_CLASS_SUFFIX;
            }
        }
        return fileClassName + NESTED_CLASS_SUFFIX;
    }

    static Object annotate(JPDABreakpoint b, String url, int line) {
        String annotationType;
        if (b instanceof FieldBreakpoint) {
            annotationType = b.isEnabled()
                    ? EditorContext.FIELD_BREAKPOINT_ANNOTATION_TYPE
                    : EditorContext.DISABLED_FIELD_BREAKPOINT_ANNOTATION_TYPE;
        } else if (b instanceof MethodBreakpoint) {
            annotationType = b.isEnabled()
                    ? EditorContext.METHOD_BREAKPOINT_ANNOTATION_TYPE
                    : EditorContext.DISABLED_METHOD_BREAKPOINT_ANNOTATION_TYPE;
        } else {
            return null;
        }

        EditorContext context = KotlinEditorContextAccess.get();
        return context == null ? null : context.annotate(url, line, annotationType, null);
    }

    static MethodBreakpoint findMethodBreakpoint(DebuggerManager manager, String className, String functionName) {
        Breakpoint[] breakpoints = manager.getBreakpoints();
        for (Breakpoint breakpoint : breakpoints) {
            if (!(breakpoint instanceof MethodBreakpoint)) {
                continue;
            }
            MethodBreakpoint methodBreakpoint = (MethodBreakpoint) breakpoint;
            if (methodBreakpoint.getMethodName().equals(functionName)) {
                String[] classFilters = methodBreakpoint.getClassFilters();
                for (String classFilter : classFilters) {
                    if (match(classFilter, className)) {
                        return methodBreakpoint;
                    }
                }
            }
        }

        return null;
    }

    private static boolean match(String name, String pattern) {
        if (pattern.startsWith("*")) {
            return name.endsWith(pattern.substring(1));
        } else if (pattern.endsWith("*")) {
            return name.startsWith(
                    pattern.substring(0, pattern.length() - 1)
            );
        }

        return name.equals(pattern);
    }

    static LineBreakpoint findBreakpoint(String url, int lineNumber) {
        Breakpoint[] breakpoints = DebuggerManager.getDebuggerManager().getBreakpoints();
        for (Breakpoint breakpoint : breakpoints) {
            if (!(breakpoint instanceof LineBreakpoint)) {
                continue;
            }
            LineBreakpoint lb = (LineBreakpoint) breakpoint;
            if (!lb.getURL().equals(url)) {
                continue;
            }
            if (lb.getLineNumber() == lineNumber) {
                return lb;
            }
        }
        return null;
    }

}

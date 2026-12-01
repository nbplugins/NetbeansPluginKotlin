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
package io.github.nbplugins.kotlin.nbm.projectsextensions.j2se.classpath;

import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import io.github.nbplugins.kotlin.nbm.projectsextensions.ClassPathMerger;
import org.jetbrains.kotlin.projectsextensions.ClassPathExtender;
import org.jetbrains.kotlin.projectsextensions.j2se.classpath.BootClassPathImplementation;
import org.jetbrains.kotlin.projectsextensions.j2se.classpath.SourcePathImplementation;
import io.github.nbplugins.kotlin.nbm.projectsextensions.KotlinProjectHelper;
import org.netbeans.api.java.classpath.ClassPath;
import org.netbeans.api.project.Project;
import org.netbeans.api.project.ProjectManager;
import org.netbeans.api.project.SourceGroup;
import org.netbeans.spi.java.classpath.ClassPathFactory;
import org.netbeans.spi.java.classpath.ClassPathProvider;
import org.netbeans.spi.java.classpath.PathResourceImplementation;
import org.netbeans.spi.java.classpath.support.ClassPathSupport;
import org.netbeans.spi.java.project.classpath.support.ProjectClassPathSupport;
import org.netbeans.spi.project.support.ant.AntProjectHelper;
import org.netbeans.spi.project.support.ant.PropertyEvaluator;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Exceptions;
import org.openide.util.Mutex;
import org.openide.util.WeakListeners;

/**
 *
 * @author Alexander.Baratynski
 */
public class J2SEExtendedClassPathProvider implements ClassPathProvider, PropertyChangeListener, ClassPathExtender {

    private static final String BUILD_CLASSES_DIR = "build.classes.dir"; // NOI18N
    private static final String DIST_JAR = "dist.jar"; // NOI18N
    private static final String BUILD_TEST_CLASSES_DIR = "build.test.classes.dir"; // NOI18N
    private static final String JAVAC_CLASSPATH = "javac.classpath";    //NOI18N
    private static final String KOTLINC_CLASSPATH = "kotlinc.classpath";
    private static final String JAVAC_TEST_CLASSPATH = "javac.test.classpath";  //NOI18N
    private static final String RUN_CLASSPATH = "run.classpath";    //NOI18N
    private static final String RUN_TEST_CLASSPATH = "run.test.classpath";  //NOI18N
    private final AntProjectHelper helper;
    private final File projectDirectory;
    private final PropertyEvaluator evaluator;
    // SourceRoots referenced as Object to avoid static bytecode dep on java.api.common
    private final Object sourceRoots;
    private final Object testSourceRoots;
    private final ClassPath[] cache = new ClassPath[8];
    private final Map<String, FileObject> dirCache = new HashMap<>();
    private final BootClassPathImplementation bootClassPathImpl;
    private final Project project;

    public J2SEExtendedClassPathProvider(Project project) {
        Class projectClass = project.getClass();
        this.project = project;
        this.helper = getAntProjectHelper(projectClass, project);
        this.projectDirectory = FileUtil.toFile(helper.getProjectDirectory());
        assert this.projectDirectory != null;
        this.evaluator = getEvaluator(projectClass, project);
        this.sourceRoots = getSourceRoots(projectClass, project);
        this.testSourceRoots = getTestSourceRoots(projectClass, project);
        this.bootClassPathImpl = new BootClassPathImplementation(project, evaluator);
        evaluator.addPropertyChangeListener(WeakListeners.propertyChange(J2SEExtendedClassPathProvider.this, evaluator));
    }

    private Object getTestSourceRoots(Class clazz, Project project) {
        try {
            Method ev = clazz.getMethod("getTestSourceRoots");
            return ev.invoke(project);
        } catch (ReflectiveOperationException ex) {
            Exceptions.printStackTrace(ex);
        } catch (NoClassDefFoundError ex) {
            Exceptions.printStackTrace(ex);
        }
        return null;
    }

    private Object getSourceRoots(Class clazz, Project project) {
        try {
            Method ev = clazz.getMethod("getSourceRoots");
            return ev.invoke(project);
        } catch (ReflectiveOperationException ex) {
            Exceptions.printStackTrace(ex);
        } catch (NoClassDefFoundError ex) {
            Exceptions.printStackTrace(ex);
        }
        return null;
    }

    private PropertyEvaluator getEvaluator(Class clazz, Project project) {
        PropertyEvaluator eval = null;
        try {
            Method ev = clazz.getMethod("evaluator");
            eval = (PropertyEvaluator) ev.invoke(project);
        } catch (ReflectiveOperationException ex) {
            Exceptions.printStackTrace(ex);
        }
        assert eval != null : "PropertyEvaluator NPE";
        return eval;
    }

    private AntProjectHelper getAntProjectHelper(Class clazz, Project project) {
        AntProjectHelper helper = null;
        try {
            Method getAntProjectHelper = clazz.getMethod("getAntProjectHelper");
            helper = (AntProjectHelper) getAntProjectHelper.invoke(project);
        } catch (ReflectiveOperationException ex) {
            Exceptions.printStackTrace(ex);
        }
        assert helper != null : "AntProjectHelper NPE";
        return helper;
    }

    private FileObject getDir(final String propname) {
        return ProjectManager.mutex().readAccess(new Mutex.Action<FileObject>() {
            public @Override FileObject run() {
                synchronized (J2SEExtendedClassPathProvider.this) {
                    FileObject fo = J2SEExtendedClassPathProvider.this.dirCache.get(propname);
                    if (fo == null || !fo.isValid()) {
                        String prop = evaluator.getProperty(propname);
                        if (prop != null) {
                            fo = helper.resolveFileObject(prop);
                            J2SEExtendedClassPathProvider.this.dirCache.put(propname, fo);
                        }
                    }
                    return fo;
                }
            }
        });
    }

    /** Call getRoots() on a SourceRoots object via reflection. */
    private static FileObject[] getRoots(Object sourceRootsObj) {
        if (sourceRootsObj == null) return new FileObject[0];
        try {
            Method m = sourceRootsObj.getClass().getMethod("getRoots");
            return (FileObject[]) m.invoke(sourceRootsObj);
        } catch (ReflectiveOperationException ex) {
            Exceptions.printStackTrace(ex);
            return new FileObject[0];
        }
    }

    private FileObject[] getPrimarySrcPath() {
        return getRoots(this.sourceRoots);
    }

    private FileObject[] getTestSrcDir() {
        return getRoots(this.testSourceRoots);
    }

    private FileObject getBuildClassesDir() {
        return getDir(BUILD_CLASSES_DIR);
    }

    private FileObject getDistJar() {
        return getDir(DIST_JAR);
    }

    private FileObject getBuildTestClassesDir() {
        return getDir(BUILD_TEST_CLASSES_DIR);
    }

    /**
     * Find what a given file represents.
     * @param file a file in the project
     * @return one of: <dl>
     *         <dt>0</dt> <dd>normal source</dd>
     *         <dt>1</dt> <dd>test source</dd>
     *         <dt>2</dt> <dd>built class (unpacked)</dd>
     *         <dt>3</dt> <dd>built test class</dd>
     *         <dt>4</dt> <dd>built class (in dist JAR)</dd>
     *         <dt>-1</dt> <dd>something else</dd>
     *         </dl>
     */
    public int getType(FileObject file) {
        FileObject[] srcPath = getPrimarySrcPath();
        for (FileObject root : srcPath) {
            if (root.equals(file) || FileUtil.isParentOf(root, file)) {
                return 0;
            }
        }
        srcPath = getTestSrcDir();
        for (FileObject root : srcPath) {
            if (root.equals(file) || FileUtil.isParentOf(root, file)) {
                return 1;
            }
        }
        FileObject dir = getBuildClassesDir();
        if (dir != null && (dir.equals(file) || FileUtil.isParentOf(dir, file))) {
            return 2;
        }
        dir = getDistJar(); // not really a dir at all, of course
        if (dir != null && dir.equals(FileUtil.getArchiveFile(file))) {
            // XXX check whether this is really the root
            return 4;
        }
        dir = getBuildTestClassesDir();
        if (dir != null && (dir.equals(file) || FileUtil.isParentOf(dir, file))) {
            return 3;
        }
        return -1;
    }

    private ClassPath getCompileTimeClasspath(FileObject file) {
        int type = getType(file);
        return this.getCompileTimeClasspath(type);
    }

    private synchronized ClassPath getCompileTimeClasspath(int type) {
        if (type < 0 || type > 1) {
            // Not a source file.
            return null;
        }
        ClassPath cp = cache[type];
        if (cp == null) {
            switch (type) {
                case 0:
                    cp = ClassPathFactory.createClassPath(
                        ProjectClassPathSupport.createPropertyBasedClassPathImplementation(
                        projectDirectory, evaluator, new String[] {JAVAC_CLASSPATH, KOTLINC_CLASSPATH})); // NOI18N
                    break;
                case 1:
                    cp = ClassPathFactory.createClassPath(
                        ProjectClassPathSupport.createPropertyBasedClassPathImplementation(
                        projectDirectory, evaluator, new String[] {JAVAC_TEST_CLASSPATH, KOTLINC_CLASSPATH})); // NOI18N
                    break;
            }
            cache[type] = cp;
        }
        return cp;
    }

    private ClassPath getRunTimeClasspath(FileObject file) {
        int type = getType(file);
        if (type < 0 || type > 4) {
            return null;
        } else if (type > 1) {
            type -= 2;
        }
        return this.getRunTimeClasspath(type);
    }

    private synchronized ClassPath getRunTimeClasspath(int type) {
        ClassPath cp = cache[type + 2];
        if (cp == null) {
            switch (type) {
                case 0:
                    cp = ClassPathFactory.createClassPath(
                            ProjectClassPathSupport.createPropertyBasedClassPathImplementation(
                            projectDirectory, evaluator, new String[] {RUN_CLASSPATH})); // NOI18N
                    break;
                case 1:
                    cp = ClassPathFactory.createClassPath(
                            ProjectClassPathSupport.createPropertyBasedClassPathImplementation(
                            projectDirectory, evaluator, new String[] {RUN_TEST_CLASSPATH})); // NOI18N
                    break;
                case 2:
                    cp = ClassPathFactory.createClassPath(
                            ProjectClassPathSupport.createPropertyBasedClassPathImplementation(
                            projectDirectory, evaluator, new String[] {RUN_CLASSPATH}));
                    break;
            }
            cache[type + 2] = cp;
        }
        return cp;
    }

    private ClassPath getSourcepath(FileObject file) {
        int type = getType(file);
        return this.getSourcepath(type);
    }

    /**
     * Returns the SOURCE classpath for a main (0) or test (1) source root.
     *
     * Source paths use dedicated cache slots (5 and 6): slots 0/1 are already taken by the
     * compile classpaths, slots 2-4 by the runtime classpaths, and slot 7 by BOOT. Sharing a
     * slot with the compile classpath made whichever type was queried first replace the other.
     *
     * @param type 0 for main sources, 1 for test sources
     * @return the source classpath, or null when the project has no such source roots
     */
    private synchronized ClassPath getSourcepath(int type) {
        if (type < 0 || type > 1) {
            return null;
        }
        ClassPath cp = cache[type + 5];
        if (cp == null) {
            switch (type) {
                case 0:
                    if (this.sourceRoots == null) return null;
                    cp = ClassPathFactory.createClassPath(new SourcePathImplementation(this.sourceRoots, helper, evaluator));
                    break;
                case 1:
                    if (this.testSourceRoots == null) return null;
                    cp = ClassPathFactory.createClassPath(new SourcePathImplementation(this.testSourceRoots, helper, evaluator));
                    break;
            }
            cache[type + 5] = cp;
        }
        return cp;
    }

    private synchronized ClassPath getBootClassPath() {
        ClassPath cp = cache[7];
        if (cp == null) {
            cp = ClassPathFactory.createClassPath(new BootClassPathImplementation(project, evaluator));
            cache[7] = cp;
        }
        return cp;
    }

    @Override
    public ClassPath findClassPath(FileObject file, String type) {
        if (type.equals(ClassPath.COMPILE)) {
            return getCompileTimeClasspath(file);
        } else if (type.equals(ClassPath.EXECUTE)) {
            return getRunTimeClasspath(file);
        } else if (type.equals(ClassPath.SOURCE)) {
            return getSourcepath(file);
        } else if (type.equals(ClassPath.BOOT)) {
            return getBootClassPath();
        } else {
            return null;
        }
    }

    /**
     * Returns array of all classpaths of the given type in the project.
     * The result is used for example for GlobalPathRegistry registrations.
     */
    public ClassPath[] getProjectClassPaths(final String type) {
        return ProjectManager.mutex().readAccess(new Mutex.Action<ClassPath[]>() {
            @Override
            public ClassPath[] run() {
                if (ClassPath.BOOT.equals(type)) {
                    return new ClassPath[]{getBootClassPath()};
                }
                if (ClassPath.COMPILE.equals(type)) {
                    ClassPath[] l = new ClassPath[2];
                    l[0] = getCompileTimeClasspath(0);
                    l[1] = getCompileTimeClasspath(1);
                    return l;
                }
                if (ClassPath.SOURCE.equals(type)) {
                    ClassPath[] l = new ClassPath[2];
                    l[0] = getSourcepath(0);
                    l[1] = getSourcepath(1);
                    return l;
                }
                assert false;
                return null;
            }
        });
    }

    /**
     * Returns the whole-project classpath for {@code type}, main and test sources combined.
     *
     * The K2 analysis session takes its source roots from this SOURCE result, so returning
     * only the main path hides test Kotlin files from analysis (no semantic highlighting and
     * an empty Navigator). The same merge supplies test-scope dependencies through COMPILE.
     *
     * @param type classpath type requested by the Kotlin plugin
     * @return merged main and test classpath, or the boot classpath for {@link ClassPath#BOOT}
     */
    @Override
    public ClassPath getProjectSourcesClassPath(String type) {
        if (ClassPath.BOOT.equals(type)) {
            return getBootClassPath();
        }
        if (ClassPath.COMPILE.equals(type)) {
            return ClassPathMerger.merge(Arrays.asList(getCompileTimeClasspath(0), getCompileTimeClasspath(1)));
        }
        if (ClassPath.SOURCE.equals(type)) {
            return ClassPathMerger.merge(Arrays.asList(getSourcepath(0), getSourcepath(1)));
        }
        if (ClassPath.EXECUTE.equals(type)) {
            return ClassPathMerger.merge(Arrays.asList(getRunTimeClasspath(0), getRunTimeClasspath(1)));
        }
        assert false;
        return null;
    }

    @Override
    public synchronized void propertyChange(PropertyChangeEvent evt) {
        dirCache.remove(evt.getPropertyName());
        KotlinProjectHelper.INSTANCE.updateExtendedClassPath(project);
    }

    public String[] getPropertyName(final Object roots, final String type) {
        try {
            Method isTest = roots.getClass().getMethod("isTest");
            boolean test = (Boolean) isTest.invoke(roots);
            if (test) {
                if (ClassPath.COMPILE.equals(type)) {
                    return new String[] {JAVAC_TEST_CLASSPATH};
                } else if (ClassPath.EXECUTE.equals(type)) {
                    return new String[]{RUN_TEST_CLASSPATH};
                } else {
                    return null;
                }
            } else {
                if (ClassPath.COMPILE.equals(type)) {
                    return new String[] {JAVAC_CLASSPATH};
                } else if (ClassPath.EXECUTE.equals(type)) {
                    return new String[]{RUN_CLASSPATH};
                } else {
                    return null;
                }
            }
        } catch (ReflectiveOperationException ex) {
            Exceptions.printStackTrace(ex);
            return null;
        }
    }

    public String[] getPropertyName(SourceGroup sg, String type) {
        FileObject root = sg.getRootFolder();
        FileObject[] path = getPrimarySrcPath();
        for (FileObject fo : path) {
            if (fo.equals(root)) {
                if (ClassPath.COMPILE.equals(type)) {
                    return new String[] {JAVAC_CLASSPATH};
                } else if (ClassPath.EXECUTE.equals(type)) {
                    return new String[] {RUN_CLASSPATH};
                } else {
                    return null;
                }
            }
        }
        path = getTestSrcDir();
        for (FileObject fo : path) {
            if (fo.equals(root)) {
                if (ClassPath.COMPILE.equals(type)) {
                    return new String[] {JAVAC_TEST_CLASSPATH};
                } else if (ClassPath.EXECUTE.equals(type)) {
                    return new String[] {RUN_TEST_CLASSPATH};
                } else {
                    return null;
                }
            }
        }
        return null;
    }

}

package org.codehaus.gmavenplus.mojo;

import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;
import org.apache.maven.shared.model.fileset.util.FileSetManager;

import java.io.File;
import java.util.*;

import static java.util.Collections.singletonList;


/**
 * This mojo provides access to the Groovy sources.
 *
 * @author Keegan Witt
 */
public abstract class AbstractGroovySourcesMojo extends AbstractGroovyMojo {

    protected enum SourceRootScope {
        MAIN("removeCompileSourceRoot"),
        TEST("removeTestCompileSourceRoot");

        private final String removalMethod;

        SourceRootScope(String removalMethod) {
            this.removalMethod = removalMethod;
        }

        String getDirectoryName() {
            return name().toLowerCase(Locale.ROOT);
        }

        String getRemovalMethod() {
            return removalMethod;
        }
    }

    /**
     * Gets the set of included files from the specified source files or source directory (if sources are null).
     *
     * @param fromSources        The sources to get the included files from
     * @param includeJavaSources Whether to include Java sources
     * @return The included files from the specified sources
     */
    protected SortedSet<File> getFiles(final FileSet[] fromSources, final boolean includeJavaSources) {
        return getFilesFromFilesets(getFilesets(fromSources, includeJavaSources));
    }

    /**
     * Gets the set of included files from the specified source files or source directory (if sources are null).
     *
     * @param fromSources        The sources to get the included files from
     * @param includeJavaSources Whether to include Java sources
     * @return The included files from the specified sources
     */
    protected SortedSet<File> getTestFiles(final FileSet[] fromSources, final boolean includeJavaSources) {
        return getFilesFromFilesets(getTestFilesets(fromSources, includeJavaSources));
    }

    protected SortedSet<File> getFilesFromFilesets(final FileSet[] fileSets) {
        SortedSet<File> files = new TreeSet<>();
        FileSetManager fileSetManager = new FileSetManager();

        for (FileSet fileSet : fileSets) {
            for (String include : fileSetManager.getIncludedFiles(fileSet)) {
                files.add(new File(fileSet.getDirectory(), include));
            }
        }

        return files;
    }

    /**
     * Gets the set of included filesets from the specified source files or source directory (if sources are null).
     *
     * @param fromSources        The sources to get the included files from
     * @param includeJavaSources Whether to include Java sources
     * @return The included filesets from the specified sources
     */
    protected FileSet[] getFilesets(final FileSet[] fromSources, final boolean includeJavaSources) {
        return getFilesets(project, fromSources, includeJavaSources);
    }

    /**
     * Gets the set of included filesets for the specified project.
     *
     * @param targetProject      The Maven project to resolve sources from
     * @param fromSources        The sources to get the included files from
     * @param includeJavaSources Whether to include Java sources
     * @return The included filesets from the specified sources
     */
    protected FileSet[] getFilesets(final MavenProject targetProject, final FileSet[] fromSources, final boolean includeJavaSources) {
        FileSet[] result;
        FileSet[] groovyFileSets;

        if (fromSources != null) {
            groovyFileSets = fromSources;
        } else if (targetProject.getBasedir() != null) {
            FileSet groovyFileSet = new FileSet();
            String groovyDirectory = "src" + File.separator + SourceRootScope.MAIN.getDirectoryName()
                    + File.separator + "groovy";
            groovyFileSet.setDirectory(targetProject.getBasedir() + File.separator + groovyDirectory);
            groovyFileSet.setIncludes(singletonList(GROOVY_SOURCES_PATTERN));
            groovyFileSets = new FileSet[]{groovyFileSet};
        } else {
            groovyFileSets = new FileSet[0];
        }

        if (includeJavaSources && targetProject.getCompileSourceRoots() != null) {
            List<FileSet> javaFileSets = new ArrayList<>();
            for (String sourceRoot : targetProject.getCompileSourceRoots()) {
                FileSet javaFileSet = new FileSet();
                javaFileSet.setDirectory(sourceRoot);
                javaFileSet.setIncludes(singletonList(JAVA_SOURCES_PATTERN));
                javaFileSets.add(javaFileSet);
            }
            FileSet[] javaFileSetsArr = javaFileSets.toArray(new FileSet[javaFileSets.size()]);
            result = Arrays.copyOf(groovyFileSets, groovyFileSets.length + javaFileSetsArr.length);
            System.arraycopy(javaFileSetsArr, 0, result, groovyFileSets.length, javaFileSetsArr.length);
        } else {
            result = groovyFileSets;
        }

        return result;
    }

    /**
     * Gets the set of included filesets from the specified source files or source directory (if sources are null).
     *
     * @param fromSources        The sources to get the included files from
     * @param includeJavaSources Whether to include Java sources
     * @return The included filesets from the specified sources
     */
    protected FileSet[] getTestFilesets(final FileSet[] fromSources, final boolean includeJavaSources) {
        return getTestFilesets(project, fromSources, includeJavaSources);
    }

    /**
     * Gets the set of included test filesets for the specified project.
     *
     * @param targetProject      The Maven project to resolve test sources from
     * @param fromSources        The sources to get the included files from
     * @param includeJavaSources Whether to include Java sources
     * @return The included filesets from the specified sources
     */
    protected FileSet[] getTestFilesets(final MavenProject targetProject, final FileSet[] fromSources, final boolean includeJavaSources) {
        FileSet[] result;
        FileSet[] groovyFileSets;

        if (fromSources != null) {
            groovyFileSets = fromSources;
        } else if (targetProject.getBasedir() != null) {
            FileSet groovyFileSet = new FileSet();
            String groovyDirectory = "src" + File.separator + SourceRootScope.TEST.getDirectoryName()
                    + File.separator + "groovy";
            groovyFileSet.setDirectory(targetProject.getBasedir() + File.separator + groovyDirectory);
            groovyFileSet.setIncludes(singletonList(GROOVY_SOURCES_PATTERN));
            groovyFileSets = new FileSet[]{groovyFileSet};
        } else {
            groovyFileSets = new FileSet[0];
        }

        if (includeJavaSources && targetProject.getTestCompileSourceRoots() != null) {
            List<FileSet> javaFileSets = new ArrayList<>();
            for (String sourceRoot : targetProject.getTestCompileSourceRoots()) {
                FileSet javaFileSet = new FileSet();
                javaFileSet.setDirectory(sourceRoot);
                javaFileSet.setIncludes(singletonList(JAVA_SOURCES_PATTERN));
                javaFileSets.add(javaFileSet);
            }
            FileSet[] javaFileSetsArr = javaFileSets.toArray(new FileSet[javaFileSets.size()]);
            result = Arrays.copyOf(groovyFileSets, groovyFileSets.length + javaFileSetsArr.length);
            System.arraycopy(javaFileSetsArr, 0, result, groovyFileSets.length, javaFileSetsArr.length);
        } else {
            result = groovyFileSets;
        }

        return result;
    }
}

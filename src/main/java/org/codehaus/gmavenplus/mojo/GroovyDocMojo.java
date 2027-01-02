package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.shared.model.fileset.FileSet;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.util.List;
import java.util.SortedSet;


/**
 * Generates GroovyDoc for the main sources.
 *
 * @author Keegan Witt
 * @since 1.0-beta-1
 */
@Mojo(name = "groovydoc", requiresDependencyResolution = ResolutionScope.RUNTIME, threadSafe = true)
public class GroovyDocMojo extends AbstractGroovyDocMojo {

    /**
     * The Groovy source files (relative paths).
     * Default: "${project.basedir}/src/main/groovy/&#42;&#42;/&#42;.groovy"
     */
    @Parameter
    protected FileSet[] sources;

    /**
     * The location for the generated API docs.
     */
    @Parameter(defaultValue = "${project.build.directory}/gapidocs")
    protected File groovyDocOutputDirectory;

    /**
     * Whether to include Java sources in GroovyDoc generation.
     *
     * @since 1.0-beta-2
     */
    @Parameter(defaultValue = "true")
    protected boolean groovyDocJavaSources;

    protected FileSet[] getGroovyDocFilesets() {
        return getFilesets(sources, groovyDocJavaSources);
    }

    protected SortedSet<File> getGroovyDocFiles() {
        return getFiles(sources, groovyDocJavaSources);
    }

    protected List<String> getGroovyDocClasspathElements() throws DependencyResolutionRequiredException, MojoExecutionException {
        return project.getRuntimeClasspathElements();
    }

    /**
     * Executes this mojo.
     *
     * @throws MojoExecutionException If an unexpected problem occurs (causes a "BUILD ERROR" message to be displayed)
     */
    @Override
    public void execute() throws MojoExecutionException {
        try {
            try {
                getLog().debug("Project compile classpath:\n" + project.getCompileClasspathElements());
            } catch (DependencyResolutionRequiredException e) {
                getLog().debug("Unable to log project compile classpath");
            }
            doGroovyDocGeneration(getGroovyDocFilesets(), getGroovyDocClasspathElements(), groovyDocOutputDirectory);
        } catch (ClassNotFoundException e) {
            throw new MojoExecutionException("Unable to get a Groovy class from classpath (" + e.getMessage() + "). Ensure groovy-groovydoc is on your project or plugin classpath.", e);
        } catch (InvocationTargetException e) {
            throw new MojoExecutionException("Error occurred while calling a method on a Groovy class from classpath.", unwrapInvocationTargetException(e));
        } catch (InstantiationException e) {
            throw new MojoExecutionException("Error occurred while instantiating a Groovy class from classpath.", e);
        } catch (IllegalAccessException e) {
            throw new MojoExecutionException("Unable to access a method on a Groovy class from classpath.", e);
        } catch (DependencyResolutionRequiredException e) {
            throw new MojoExecutionException("Compile dependencies weren't resolved.", e);
        } catch (MalformedURLException e) {
            throw new MojoExecutionException("Unable to add project compile dependencies to classpath.", e);
        }
    }

}

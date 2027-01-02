package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;

import java.io.File;
import java.util.List;
import java.util.SortedSet;

/**
 * Create an aggregated GroovyDoc jar for the main sources across a multi-module project. Note by default this will
 * also generate the aggregated GroovyDoc (unless <code>invokeGroovyDoc</code> is <code>false</code>).
 *
 * @since 6.0.0
 */
@Mojo(name = "groovydoc-aggregate-jar", defaultPhase = LifecyclePhase.PACKAGE, aggregator = true, requiresDependencyResolution = ResolutionScope.RUNTIME, threadSafe = true)
public class GroovyDocAggregateJarMojo extends GroovyDocJarMojo {

    /**
     * The projects in the reactor for aggregation.
     */
    @Parameter(defaultValue = "${reactorProjects}", readonly = true, required = true)
    protected List<MavenProject> reactorProjects;

    @Override
    protected boolean isAggregateGroovyDoc() {
        return true;
    }

    @Override
    protected FileSet[] getGroovyDocFilesets() {
        return getAggregateFilesets(reactorProjects, sources, groovyDocJavaSources);
    }

    @Override
    protected SortedSet<File> getGroovyDocFiles() {
        return getAggregateFiles(reactorProjects, sources, groovyDocJavaSources);
    }

    @Override
    protected List<String> getGroovyDocClasspathElements() throws DependencyResolutionRequiredException {
        return getAggregateRuntimeClasspathElements(reactorProjects);
    }

    @Override
    public void execute() throws MojoExecutionException {
        if (!isExecutionRoot() || (invokeGroovyDoc && !canGenerateAggregateJar(this::getGroovyDocFiles, groovyDocOutputDirectory))) {
            return;
        }
        super.execute();
    }

}

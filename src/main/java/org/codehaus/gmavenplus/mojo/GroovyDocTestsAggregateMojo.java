package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;

import java.io.File;
import java.util.List;
import java.util.SortedSet;

/**
 * Generates aggregated GroovyDoc for the test sources across a multi-module project.
 *
 * @since 6.0.0
 */
@Mojo(name = "groovydocTests-aggregate", aggregator = true, requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class GroovyDocTestsAggregateMojo extends GroovyDocTestsMojo {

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
        return getAggregateTestFilesets(reactorProjects, testSources, testGroovyDocJavaSources);
    }

    @Override
    protected SortedSet<File> getGroovyDocFiles() {
        return getAggregateTestFiles(reactorProjects, testSources, testGroovyDocJavaSources);
    }

    @Override
    protected List<String> getGroovyDocClasspathElements() throws DependencyResolutionRequiredException {
        return getAggregateTestClasspathElements(reactorProjects);
    }

    @Override
    public void execute() throws MojoExecutionException {
        if (!isExecutionRoot()) {
            return;
        }
        super.execute();
    }

}

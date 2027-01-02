package org.codehaus.gmavenplus.mojo;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectDependenciesResolver;
import org.apache.maven.shared.model.fileset.FileSet;

import javax.inject.Inject;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;

/**
 * Generates an aggregated Maven Site report for the test sources across a multi-module project.
 *
 * @since 6.0.0
 */
@Mojo(name = "groovydocTests-aggregate-report", aggregator = true, requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class GroovyDocTestsAggregateReportMojo extends GroovyDocTestsReportMojo {

    /**
     * The projects in the reactor for aggregation.
     */
    @Parameter(defaultValue = "${reactorProjects}", readonly = true, required = true)
    protected List<MavenProject> reactorProjects;

    @Inject
    protected ProjectDependenciesResolver projectDependenciesResolver;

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
    protected List<String> getGroovyDocClasspathElements() throws MojoExecutionException {
        return getAggregateReportClasspathElements(reactorProjects, projectDependenciesResolver, true);
    }

    @Override
    protected String getReportDirectoryName() {
        return "aggregate-testgapidocs";
    }

    @Override
    public String getName(Locale locale) {
        return "Aggregated Test Groovydoc";
    }

    @Override
    public String getDescription(Locale locale) {
        return "Aggregated Groovydoc API documentation for the test sources.";
    }

    @Override
    public boolean canGenerateReport() {
        return isExecutionRoot() && super.canGenerateReport();
    }

}

package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.SortedSet;

/**
 * Generates an aggregated Maven Site report for the test sources across a multi-module project.
 *
 * @since 5.1.1
 */
@Mojo(name = "groovydocTests-aggregate-report", aggregator = true, requiresDependencyResolution = ResolutionScope.TEST, threadSafe = true)
public class GroovyDocTestsAggregateReportMojo extends GroovyDocTestsReportMojo {

    /**
     * The projects in the reactor for aggregation.
     */
    @Parameter(defaultValue = "${reactorProjects}", readonly = true, required = true)
    protected List<MavenProject> reactorProjects;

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
    public String getDescription(Locale locale) {
        return "Aggregated Groovydoc API documentation for the test sources.";
    }

    @Override
    public boolean canGenerateReport() {
        return isExecutionRoot() && super.canGenerateReport();
    }

}

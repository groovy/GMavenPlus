package org.codehaus.gmavenplus.mojo;

import org.apache.maven.model.Build;
import org.apache.maven.project.MavenProject;
import org.apache.maven.reporting.MavenReport;
import org.apache.maven.shared.model.fileset.FileSet;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@RunWith(Parameterized.class)
public class GroovyDocAggregateReportMojoTest {

    @Parameterized.Parameters(name = "testSources={0}")
    public static Iterable<Object[]> parameters() {
        return Arrays.asList(new Object[][]{{false}, {true}});
    }

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final boolean testSources;
    private AbstractGroovyDocMojo mojo;
    private MavenReport report;
    private MavenProject rootProject;
    private MavenProject childProject;
    private File childSourceDirectory;
    private File standaloneOutput;

    public GroovyDocAggregateReportMojoTest(boolean testSources) {
        this.testSources = testSources;
    }

    @Before
    public void setup() throws Exception {
        mojo = testSources ? spy(new GroovyDocTestsAggregateReportMojo()) : spy(new GroovyDocAggregateReportMojo());
        report = (MavenReport) mojo;

        File rootDir = temporaryFolder.newFolder("root");
        File childDir = temporaryFolder.newFolder("root", "child");
        rootProject = createProject(rootDir, true, Collections.singletonList("root-cp"));
        childProject = createProject(childDir, false, Arrays.asList("root-cp", "child-cp"));

        childSourceDirectory = new File(childDir, "src/" + (testSources ? "test" : "main") + "/groovy");
        assertTrue(childSourceDirectory.mkdirs());

        mojo.project = rootProject;
        setReactorProjects(Arrays.asList(rootProject, childProject));
        standaloneOutput = temporaryFolder.newFolder("standalone");
        if (testSources) {
            ((GroovyDocTestsMojo) mojo).testGroovyDocOutputDirectory = standaloneOutput;
            ((GroovyDocTestsMojo) mojo).testGroovyDocJavaSources = true;
        } else {
            ((GroovyDocMojo) mojo).groovyDocOutputDirectory = standaloneOutput;
            ((GroovyDocMojo) mojo).groovyDocJavaSources = true;
        }
        report.setReportOutputDirectory(temporaryFolder.newFolder("site"));
        doAnswer(invocation -> {
            File output = invocation.getArgument(2);
            Files.createDirectories(output.toPath());
            Files.write(new File(output, "index.html").toPath(), "<html></html>".getBytes(StandardCharsets.UTF_8));
            return null;
        }).when(mojo).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
    }

    @Test
    public void metadataMatchesAggregateReportType() {
        assertTrue(report.isExternalReport());
        assertEquals(MavenReport.CATEGORY_PROJECT_REPORTS, report.getCategoryName());
        assertEquals(testSources ? "Test Groovydoc" : "Groovydoc", report.getName(Locale.ENGLISH));
        assertTrue(report.getDescription(Locale.ENGLISH).contains("Aggregated"));
        assertEquals(outputDirectoryName() + "/index", report.getOutputPath());
        assertEquals(report.getOutputPath(), report.getOutputName());
    }

    @Test
    public void nonExecutionRootSuppressesAggregateReport() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");
        mojo.project = childProject;

        assertFalse(report.canGenerateReport());
        report.generate(null, Locale.ENGLISH);
        mojo.execute();
        verify(mojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    @Test
    public void emptyReactorSuppressesAggregateReport() throws Exception {
        assertFalse(report.canGenerateReport());
        report.generate(null, Locale.ENGLISH);
        verify(mojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    @Test
    public void childSourcesEnableAggregateReportOnExecutionRoot() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");

        File expectedOutput = new File(report.getReportOutputDirectory(), outputDirectoryName());
        assertTrue(report.canGenerateReport());
        report.generate(null, Locale.ENGLISH);

        verify(mojo).doGroovyDocGeneration(any(FileSet[].class),
                eq(Arrays.asList("root-cp", "child-cp")),
                eq(expectedOutput));
        assertEquals(standaloneOutput, testSources
                ? ((GroovyDocTestsMojo) mojo).testGroovyDocOutputDirectory
                : ((GroovyDocMojo) mojo).groovyDocOutputDirectory);
    }

    @Test
    public void skipGroovyDocSuppressesAggregateReport() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");
        mojo.skipGroovyDoc = true;

        assertFalse(report.canGenerateReport());
        report.generate(null, Locale.ENGLISH);
        verify(mojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    private MavenProject createProject(File basedir, boolean executionRoot, List<String> classpath) throws Exception {
        MavenProject project = spy(new MavenProject());
        project.setFile(new File(basedir, "pom.xml"));
        project.setBuild(new Build());
        doReturn(executionRoot).when(project).isExecutionRoot();
        doReturn(classpath).when(project).getRuntimeClasspathElements();
        doReturn(classpath).when(project).getTestClasspathElements();
        return project;
    }

    private void setReactorProjects(List<MavenProject> projects) {
        if (testSources) {
            ((GroovyDocTestsAggregateReportMojo) mojo).reactorProjects = projects;
        } else {
            ((GroovyDocAggregateReportMojo) mojo).reactorProjects = projects;
        }
    }

    private String outputDirectoryName() {
        return testSources ? "testgapidocs" : "gapidocs";
    }

    private void writeSource(File directory, String name) throws Exception {
        Files.write(new File(directory, name).toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
    }
}

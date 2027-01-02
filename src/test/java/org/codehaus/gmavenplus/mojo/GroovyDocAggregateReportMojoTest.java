package org.codehaus.gmavenplus.mojo;

import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Build;
import org.apache.maven.model.Dependency;
import org.apache.maven.project.DependencyResolutionException;
import org.apache.maven.project.DependencyResolutionRequest;
import org.apache.maven.project.DependencyResolutionResult;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectDependenciesResolver;
import org.apache.maven.reporting.MavenReport;
import org.apache.maven.reporting.MavenReportException;
import org.apache.maven.shared.model.fileset.FileSet;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.ArtifactProperties;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.DefaultDependencyNode;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.mockito.ArgumentCaptor;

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
    private ProjectDependenciesResolver resolver;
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
        rootProject = createProject(rootDir, true, "root-cp");
        childProject = createProject(childDir, false, "child-cp");

        childSourceDirectory = new File(childDir, "src/" + (testSources ? "test" : "main") + "/groovy");
        assertTrue(childSourceDirectory.mkdirs());

        mojo.project = rootProject;
        mojo.session = mock(MavenSession.class);
        setReactorProjects(Arrays.asList(rootProject, childProject));
        standaloneOutput = temporaryFolder.newFolder("standalone");
        resolver = mock(ProjectDependenciesResolver.class);
        if (testSources) {
            ((GroovyDocTestsAggregateReportMojo) mojo).projectDependenciesResolver = resolver;
            ((GroovyDocTestsMojo) mojo).testGroovyDocOutputDirectory = standaloneOutput;
            ((GroovyDocTestsMojo) mojo).testGroovyDocJavaSources = true;
        } else {
            ((GroovyDocAggregateReportMojo) mojo).projectDependenciesResolver = resolver;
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
        assertEquals(testSources ? "Aggregated Test Groovydoc" : "Aggregated Groovydoc", report.getName(Locale.ENGLISH));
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
    public void resolvesChildDependenciesWhenSiteHasNotPopulatedArtifacts() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");
        declareChildDependency();
        File groovy = temporaryFolder.newFile("groovy.jar");
        DependencyResolutionResult result = mock(DependencyResolutionResult.class);
        org.eclipse.aether.graph.Dependency runtimeDependency = createDependency("groovy", "runtime", groovy);
        org.eclipse.aether.graph.Dependency testDependency = createDependency("test-jar", "test",
                temporaryFolder.newFile("test.jar"));
        when(result.getResolvedDependencies()).thenReturn(testSources
                ? Arrays.asList(runtimeDependency, testDependency)
                : Collections.singletonList(runtimeDependency));
        when(resolver.resolve(any())).thenReturn(result);

        report.generate(null, Locale.ENGLISH);

        ArgumentCaptor<DependencyResolutionRequest> requestCaptor = ArgumentCaptor.forClass(DependencyResolutionRequest.class);
        verify(resolver).resolve(requestCaptor.capture());
        DependencyResolutionRequest request = requestCaptor.getValue();
        assertSame(childProject, request.getMavenProject());
        List<String> classpath;
        if (testSources) {
            assertNull(request.getResolutionFilter());
            classpath = Arrays.asList("root-cp", "child-cp", groovy.getPath(), testDependency.getArtifact().getFile().getPath());
        } else {
            assertTrue(request.getResolutionFilter().accept(new DefaultDependencyNode(runtimeDependency), Collections.emptyList()));
            assertFalse(request.getResolutionFilter().accept(new DefaultDependencyNode(testDependency), Collections.emptyList()));
            classpath = Arrays.asList("root-cp", "child-cp", groovy.getPath());
        }
        verify(mojo).doGroovyDocGeneration(any(FileSet[].class), eq(classpath), any(File.class));
        assertTrue(childProject.getArtifacts().isEmpty());
    }

    @Test
    public void keepsResolvedDependenciesWhenReactorArtifactHasNotBeenBuilt() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");
        declareChildDependency();
        File groovy = temporaryFolder.newFile("groovy.jar");
        DependencyResolutionResult result = mock(DependencyResolutionResult.class);
        when(result.getResolvedDependencies()).thenReturn(Collections.singletonList(createDependency("groovy", "runtime", groovy)));
        when(result.getUnresolvedDependencies()).thenReturn(Collections.singletonList(createDependency("root", "compile", null)));
        DependencyResolutionException failure = new DependencyResolutionException(result, "Missing root artifact", null);
        when(resolver.resolve(any())).thenThrow(failure);

        report.generate(null, Locale.ENGLISH);

        verify(mojo).doGroovyDocGeneration(any(FileSet[].class),
                eq(Arrays.asList("root-cp", "child-cp", groovy.getPath())), any(File.class));
    }

    @Test
    public void propagatesUnresolvedExternalDependencies() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");
        declareChildDependency();
        DependencyResolutionResult result = mock(DependencyResolutionResult.class);
        when(result.getUnresolvedDependencies()).thenReturn(Collections.singletonList(createDependency("groovy", "runtime", null)));
        DependencyResolutionException failure = new DependencyResolutionException(result, "Missing Groovy artifact", null);
        when(resolver.resolve(any())).thenThrow(failure);

        MavenReportException exception = assertThrows(MavenReportException.class, () -> report.generate(null, Locale.ENGLISH));
        assertSame(failure, exception.getCause().getCause());
    }

    @Test
    public void skipGroovyDocSuppressesAggregateReport() throws Exception {
        writeSource(childSourceDirectory, "ChildExample.groovy");
        mojo.skipGroovyDoc = true;

        assertFalse(report.canGenerateReport());
        report.generate(null, Locale.ENGLISH);
        verify(mojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    private MavenProject createProject(File basedir, boolean executionRoot, String classpath) {
        MavenProject project = new MavenProject();
        project.setFile(new File(basedir, "pom.xml"));
        project.setGroupId("example");
        project.setArtifactId(basedir.getName());
        project.setVersion("1.0");
        project.setExecutionRoot(executionRoot);
        Build build = new Build();
        build.setOutputDirectory(classpath);
        project.setBuild(build);
        return project;
    }

    private void declareChildDependency() {
        Dependency dependency = new Dependency();
        dependency.setGroupId("example");
        dependency.setArtifactId("groovy");
        dependency.setVersion("1.0");
        childProject.getModel().addDependency(dependency);
    }

    private org.eclipse.aether.graph.Dependency createDependency(String artifactId, String scope, File file) {
        Artifact artifact = new DefaultArtifact("example", artifactId, "", "jar", "1.0")
                .setFile(file)
                .setProperties(Collections.singletonMap(ArtifactProperties.CONSTITUTES_BUILD_PATH, "true"));
        return new org.eclipse.aether.graph.Dependency(artifact, scope);
    }

    private void setReactorProjects(List<MavenProject> projects) {
        if (testSources) {
            ((GroovyDocTestsAggregateReportMojo) mojo).reactorProjects = projects;
        } else {
            ((GroovyDocAggregateReportMojo) mojo).reactorProjects = projects;
        }
    }

    private String outputDirectoryName() {
        return testSources ? "aggregate-testgapidocs" : "aggregate-gapidocs";
    }

    private void writeSource(File directory, String name) throws Exception {
        Files.write(new File(directory, name).toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
    }
}

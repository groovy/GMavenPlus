package org.codehaus.gmavenplus.mojo;

import org.apache.maven.model.Build;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;
import org.codehaus.gmavenplus.model.GroovyDocConfiguration;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.mockito.ArgumentCaptor;
import org.mockito.verification.VerificationMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@RunWith(Parameterized.class)
public class GroovyDocAggregateMojoTest {

    @Parameterized.Parameters(name = "testSources={0}")
    public static Iterable<Object[]> parameters() {
        return Arrays.asList(new Object[][]{{false}, {true}});
    }

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final boolean testSources;
    private AbstractGroovyDocMojo mojo;
    private MavenProject rootProject;
    private MavenProject moduleA;
    private MavenProject moduleB;
    private File moduleAGroovyDir;
    private File moduleAJavaDir;
    private File moduleBGroovyDir;
    private File outputDir;

    public GroovyDocAggregateMojoTest(boolean testSources) {
        this.testSources = testSources;
    }

    @Before
    public void setup() throws Exception {
        mojo = testSources ? spy(new GroovyDocTestsAggregateMojo()) : spy(new GroovyDocAggregateMojo());

        File rootDir = temporaryFolder.newFolder("root");
        File moduleADir = temporaryFolder.newFolder("root", "module-a");
        File moduleBDir = temporaryFolder.newFolder("root", "module-b");

        rootProject = createProject(rootDir, true, Collections.singletonList("shared-cp"));
        moduleA = createProject(moduleADir, false, Arrays.asList("shared-cp", "module-a-cp"));
        moduleB = createProject(moduleBDir, false, Arrays.asList("shared-cp", "module-b-cp"));

        String scopeDir = testSources ? "test" : "main";
        moduleAGroovyDir = new File(moduleADir, "src/" + scopeDir + "/groovy");
        moduleAJavaDir = new File(moduleADir, "src/" + scopeDir + "/java");
        moduleBGroovyDir = new File(moduleBDir, "src/" + scopeDir + "/groovy");
        assertTrue(moduleAGroovyDir.mkdirs());
        assertTrue(moduleAJavaDir.mkdirs());
        assertTrue(moduleBGroovyDir.mkdirs());

        if (testSources) {
            moduleA.addTestCompileSourceRoot(moduleAJavaDir.getAbsolutePath());
        } else {
            moduleA.addCompileSourceRoot(moduleAJavaDir.getAbsolutePath());
        }

        writeSource(moduleAGroovyDir, "AGroovy.groovy");
        writeSource(moduleAJavaDir, "AJava.java");
        writeSource(moduleBGroovyDir, "BGroovy.groovy");

        outputDir = temporaryFolder.newFolder("output");
        mojo.project = rootProject;
        setReactorProjects(mojo, Arrays.asList(rootProject, moduleA, moduleB));
        if (testSources) {
            ((GroovyDocTestsMojo) mojo).testGroovyDocOutputDirectory = outputDir;
            ((GroovyDocTestsMojo) mojo).testGroovyDocJavaSources = true;
        } else {
            ((GroovyDocMojo) mojo).groovyDocOutputDirectory = outputDir;
            ((GroovyDocMojo) mojo).groovyDocJavaSources = true;
        }
        doNothing().when(mojo).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
    }

    @Test
    public void aggregatesSourcesAndDeduplicatesClasspathAcrossReactor() throws Exception {
        mojo.execute();

        ArgumentCaptor<FileSet[]> fileSetsCaptor = ArgumentCaptor.forClass(FileSet[].class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> classpathCaptor = ArgumentCaptor.forClass(List.class);
        verify(mojo).doGroovyDocGeneration(fileSetsCaptor.capture(), classpathCaptor.capture(), eq(outputDir));

        List<String> dirs = Arrays.stream(fileSetsCaptor.getValue())
                .map(FileSet::getDirectory)
                .collect(Collectors.toList());
        assertEquals(Arrays.asList(
                moduleAGroovyDir.getAbsolutePath(),
                moduleAJavaDir.getAbsolutePath(),
                moduleBGroovyDir.getAbsolutePath()
        ), dirs);

        assertEquals(Arrays.asList("shared-cp", "module-a-cp", "module-b-cp"), classpathCaptor.getValue());
    }

    @Test
    public void skipsExecutionWhenNotExecutionRoot() throws Exception {
        mojo.project = moduleA;
        mojo.execute();
        verify(mojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    @Test
    public void honorsJavaSourceInclusionFlag() throws Exception {
        if (testSources) {
            ((GroovyDocTestsMojo) mojo).testGroovyDocJavaSources = false;
        } else {
            ((GroovyDocMojo) mojo).groovyDocJavaSources = false;
        }
        mojo.execute();

        ArgumentCaptor<FileSet[]> fileSetsCaptor = ArgumentCaptor.forClass(FileSet[].class);
        verify(mojo).doGroovyDocGeneration(fileSetsCaptor.capture(), anyList(), eq(outputDir));

        List<String> dirs = Arrays.stream(fileSetsCaptor.getValue())
                .map(FileSet::getDirectory)
                .collect(Collectors.toList());
        assertEquals(Arrays.asList(
                moduleAGroovyDir.getAbsolutePath(),
                moduleBGroovyDir.getAbsolutePath()
        ), dirs);
    }

    @Test
    public void explicitSourcesAreNotDuplicatedPerReactorProject() throws Exception {
        File customDir = temporaryFolder.newFolder("custom");
        writeSource(customDir, "Custom.groovy");
        FileSet customFileSet = new FileSet();
        customFileSet.setDirectory(customDir.getAbsolutePath());
        customFileSet.setIncludes(Collections.singletonList("**/*.groovy"));
        if (testSources) {
            ((GroovyDocTestsMojo) mojo).testSources = new FileSet[]{customFileSet};
        } else {
            ((GroovyDocMojo) mojo).sources = new FileSet[]{customFileSet};
        }

        mojo.execute();

        ArgumentCaptor<FileSet[]> fileSetsCaptor = ArgumentCaptor.forClass(FileSet[].class);
        verify(mojo).doGroovyDocGeneration(fileSetsCaptor.capture(), anyList(), eq(outputDir));

        List<String> dirs = Arrays.stream(fileSetsCaptor.getValue())
                .map(FileSet::getDirectory)
                .collect(Collectors.toList());
        assertEquals(Arrays.asList(
                customDir.getAbsolutePath(),
                moduleAJavaDir.getAbsolutePath()
        ), dirs);
    }

    @Test
    public void fallsBackToCurrentProjectWhenReactorProjectsEmpty() throws Exception {
        setReactorProjects(mojo, Collections.emptyList());
        mojo.project = moduleA;
        doReturn(true).when(moduleA).isExecutionRoot();

        mojo.execute();

        ArgumentCaptor<FileSet[]> fileSetsCaptor = ArgumentCaptor.forClass(FileSet[].class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> classpathCaptor = ArgumentCaptor.forClass(List.class);
        verify(mojo).doGroovyDocGeneration(fileSetsCaptor.capture(), classpathCaptor.capture(), eq(outputDir));

        List<String> dirs = Arrays.stream(fileSetsCaptor.getValue())
                .map(FileSet::getDirectory)
                .collect(Collectors.toList());
        assertEquals(Arrays.asList(
                moduleAGroovyDir.getAbsolutePath(),
                moduleAJavaDir.getAbsolutePath()
        ), dirs);
        assertEquals(Arrays.asList("shared-cp", "module-a-cp"), classpathCaptor.getValue());
    }

    @Test
    public void aggregateJarSkipsWhenNotExecutionRoot() throws Exception {
        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Arrays.asList(rootProject, moduleA, moduleB), true);
        jarMojo.project = moduleA;

        jarMojo.execute();

        verifyAggregateJarArchive(jarMojo, never());
        verify(jarMojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    @Test
    public void aggregateJarGeneratesArchiveOnExecutionRoot() throws Exception {
        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Arrays.asList(rootProject, moduleA, moduleB), true);

        jarMojo.execute();

        verify(jarMojo).doGroovyDocGeneration(any(FileSet[].class),
                eq(Arrays.asList("shared-cp", "module-a-cp", "module-b-cp")), eq(outputDir));
        verifyAggregateJarArchive(jarMojo, times(1));
    }

    @Test
    public void aggregateJarSkipsStaleOutputWhenSourceDirectoriesAreMissing() throws Exception {
        writeSource(outputDir, "index.html");
        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Collections.singletonList(rootProject), true);

        assertAggregateJarSkipped(jarMojo);
    }

    @Test
    public void aggregateJarSkipsStaleOutputWhenNoSourcesMatch() throws Exception {
        writeSource(outputDir, "index.html");
        File emptyModuleDir = temporaryFolder.newFolder("root", "empty");
        File emptySourceDir = new File(emptyModuleDir, "src/" + (testSources ? "test" : "main") + "/groovy");
        assertTrue(emptySourceDir.mkdirs());
        writeSource(emptySourceDir, "notes.txt");
        MavenProject emptyModule = createProject(emptyModuleDir, false, Collections.emptyList());
        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Arrays.asList(rootProject, emptyModule), true);

        assertAggregateJarSkipped(jarMojo);
    }

    @Test
    public void aggregateJarSkipsStaleOutputWhenGroovyDocIsSkipped() throws Exception {
        writeSource(outputDir, "index.html");
        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Arrays.asList(rootProject, moduleA, moduleB), true);
        jarMojo.skipGroovyDoc = true;

        assertAggregateJarSkipped(jarMojo);
    }

    @Test
    public void aggregateJarCanArchiveExistingDocsWithoutInvokingGeneration() throws Exception {
        writeSource(outputDir, "index.html");
        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Collections.singletonList(rootProject), false);
        jarMojo.skipGroovyDoc = true;

        jarMojo.execute();

        verifyAggregateJarArchive(jarMojo, times(1));
        verify(jarMojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    @Test
    public void aggregateJarReplacesDocumentationFromAnEarlierLargerReactor() throws Exception {
        useRealGeneration(mojo);
        File stalePage = new File(outputDir, "BGroovy.html");
        File unrelatedPage = new File(outputDir, "unrelated.html");
        writeSource(outputDir, unrelatedPage.getName());
        doAnswer(invocation -> {
            writeSource(outputDir, "AGroovy.html");
            writeSource(outputDir, stalePage.getName());
            return true;
        }).when(mojo).performInProcessGroovyDocGeneration(any());
        mojo.execute();
        assertTrue(stalePage.isFile());

        AbstractGroovyDocMojo jarMojo = createAggregateJarMojo(Arrays.asList(rootProject, moduleA), true);
        useRealGeneration(jarMojo);
        doAnswer(invocation -> {
            assertFalse(stalePage.exists());
            writeSource(outputDir, "AGroovy.html");
            return true;
        }).when(jarMojo).performInProcessGroovyDocGeneration(any());
        jarMojo.execute();

        verifyAggregateJarArchive(jarMojo, times(1));
        assertTrue(new File(outputDir, "AGroovy.html").isFile());
        assertTrue(unrelatedPage.isFile());
        assertFalse(stalePage.exists());
    }

    @Test
    public void stagesCollidingSourcesAndCachesTheirOriginalContents() throws Exception {
        File packageA = new File(moduleAGroovyDir, "example");
        File packageB = new File(moduleBGroovyDir, "example");
        assertTrue(packageA.mkdirs());
        assertTrue(packageB.mkdirs());
        writeSource(packageA, "Types.groovy");
        File sourceB = new File(packageB, "Types.groovy");
        Files.write(sourceB.toPath(), "package example; class TypeB {}".getBytes(StandardCharsets.UTF_8));

        useRealGeneration(mojo);
        mojo.useIncrementalGroovyDoc = true;
        String firstPath = "example" + File.separator + "Types.groovy";
        String stagedPath = "example" + File.separator + "Types_gmavenplus_1.groovy";
        doAnswer(invocation -> {
            GroovyDocConfiguration configuration = invocation.getArgument(0);
            assertTrue(configuration.getSelectedSources().contains(firstPath));
            assertTrue(configuration.getSelectedSources().contains(stagedPath));
            FileSet[] roots = configuration.getSourceDirectories();
            File copiedSource = new File(roots[roots.length - 1].getDirectory(), stagedPath);
            assertArrayEquals(Files.readAllBytes(sourceB.toPath()), Files.readAllBytes(copiedSource.toPath()));
            writeSource(outputDir, "index.html");
            return true;
        }).when(mojo).performInProcessGroovyDocGeneration(any());

        mojo.execute();
        mojo.execute();

        ArgumentCaptor<GroovyDocConfiguration> configuration = ArgumentCaptor.forClass(GroovyDocConfiguration.class);
        verify(mojo).performInProcessGroovyDocGeneration(configuration.capture());
        FileSet[] roots = configuration.getValue().getSourceDirectories();
        assertFalse(new File(roots[roots.length - 1].getDirectory()).exists());

        Files.write(sourceB.toPath(), "package example; class TypeC {}".getBytes(StandardCharsets.UTF_8));
        mojo.execute();
        verify(mojo, times(2)).performInProcessGroovyDocGeneration(any());
    }

    private void useRealGeneration(AbstractGroovyDocMojo target) throws Exception {
        rootProject.getBuild().setDirectory(new File(rootProject.getBasedir(), "target").getAbsolutePath());
        doReturn(new Properties()).when(target).setupProperties();
        doCallRealMethod().when(target).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
    }

    private void assertAggregateJarSkipped(AbstractGroovyDocMojo jarMojo) throws Exception {
        jarMojo.execute();

        verifyAggregateJarArchive(jarMojo, never());
        verify(jarMojo, never()).doGroovyDocGeneration(any(), anyList(), any());
        assertTrue(new File(outputDir, "index.html").isFile());
    }

    private AbstractGroovyDocMojo createAggregateJarMojo(List<MavenProject> projects, boolean invokeGroovyDoc) throws Exception {
        File fakeJar = new File(temporaryFolder.getRoot(), "aggregated.jar");
        if (testSources) {
            GroovyDocTestsAggregateJarMojo jarMojo = spy(new GroovyDocTestsAggregateJarMojo());
            jarMojo.project = rootProject;
            jarMojo.reactorProjects = projects;
            jarMojo.testGroovyDocOutputDirectory = outputDir;
            jarMojo.testGroovyDocJavaSources = true;
            jarMojo.invokeGroovyDoc = invokeGroovyDoc;
            jarMojo.finalName = "root-1.0";
            doNothing().when(jarMojo).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
            doReturn(fakeJar).when(jarMojo).generateArchive(eq(outputDir), anyString());
            return jarMojo;
        }
        GroovyDocAggregateJarMojo jarMojo = spy(new GroovyDocAggregateJarMojo());
        jarMojo.project = rootProject;
        jarMojo.reactorProjects = projects;
        jarMojo.groovyDocOutputDirectory = outputDir;
        jarMojo.groovyDocJavaSources = true;
        jarMojo.invokeGroovyDoc = invokeGroovyDoc;
        jarMojo.finalName = "root-1.0";
        doNothing().when(jarMojo).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
        doReturn(fakeJar).when(jarMojo).generateArchive(eq(outputDir), anyString());
        return jarMojo;
    }

    private void verifyAggregateJarArchive(AbstractGroovyDocMojo jarMojo, VerificationMode mode) throws Exception {
        if (testSources) {
            verify((GroovyDocTestsAggregateJarMojo) jarMojo, mode).generateArchive(any(), anyString());
        } else {
            verify((GroovyDocAggregateJarMojo) jarMojo, mode).generateArchive(any(), anyString());
        }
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

    private void setReactorProjects(AbstractGroovyDocMojo target, List<MavenProject> projects) {
        if (testSources) {
            ((GroovyDocTestsAggregateMojo) target).reactorProjects = projects;
        } else {
            ((GroovyDocAggregateMojo) target).reactorProjects = projects;
        }
    }

    private void writeSource(File directory, String name) throws Exception {
        Files.write(new File(directory, name).toPath(), "class Example {}".getBytes(StandardCharsets.UTF_8));
    }
}

package org.codehaus.gmavenplus.mojo;

import org.apache.maven.model.Build;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.MavenProjectHelper;
import org.apache.maven.shared.model.fileset.FileSet;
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
        AbstractGroovyDocMojo jarMojo = testSources
                ? spy(new GroovyDocTestsAggregateJarMojo())
                : spy(new GroovyDocAggregateJarMojo());
        jarMojo.project = moduleA;
        if (testSources) {
            ((GroovyDocTestsAggregateJarMojo) jarMojo).reactorProjects = Arrays.asList(rootProject, moduleA, moduleB);
            ((GroovyDocTestsAggregateJarMojo) jarMojo).invokeGroovyDoc = true;
        } else {
            ((GroovyDocAggregateJarMojo) jarMojo).reactorProjects = Arrays.asList(rootProject, moduleA, moduleB);
            ((GroovyDocAggregateJarMojo) jarMojo).invokeGroovyDoc = true;
        }

        jarMojo.execute();
        verify(jarMojo, never()).doGroovyDocGeneration(any(), anyList(), any());
    }

    @Test
    public void aggregateJarGeneratesArchiveOnExecutionRoot() throws Exception {
        File fakeJar = new File(temporaryFolder.getRoot(), "aggregated.jar");
        if (testSources) {
            GroovyDocTestsAggregateJarMojo jarMojo = spy(new GroovyDocTestsAggregateJarMojo());
            jarMojo.project = rootProject;
            jarMojo.reactorProjects = Arrays.asList(rootProject, moduleA, moduleB);
            jarMojo.testGroovyDocOutputDirectory = outputDir;
            jarMojo.testGroovyDocJavaSources = true;
            jarMojo.invokeGroovyDoc = true;
            jarMojo.attach = false;
            jarMojo.finalName = "root-1.0";
            doNothing().when(jarMojo).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
            doReturn(fakeJar).when(jarMojo).generateArchive(eq(outputDir), anyString());

            jarMojo.execute();

            verify(jarMojo).doGroovyDocGeneration(any(FileSet[].class),
                    eq(Arrays.asList("shared-cp", "module-a-cp", "module-b-cp")),
                    eq(outputDir));
            verify(jarMojo).generateArchive(eq(outputDir), anyString());
        } else {
            GroovyDocAggregateJarMojo jarMojo = spy(new GroovyDocAggregateJarMojo());
            jarMojo.project = rootProject;
            jarMojo.reactorProjects = Arrays.asList(rootProject, moduleA, moduleB);
            jarMojo.groovyDocOutputDirectory = outputDir;
            jarMojo.groovyDocJavaSources = true;
            jarMojo.invokeGroovyDoc = true;
            jarMojo.attach = false;
            jarMojo.finalName = "root-1.0";
            doNothing().when(jarMojo).doGroovyDocGeneration(any(FileSet[].class), anyList(), any(File.class));
            doReturn(fakeJar).when(jarMojo).generateArchive(eq(outputDir), anyString());

            jarMojo.execute();

            verify(jarMojo).doGroovyDocGeneration(any(FileSet[].class),
                    eq(Arrays.asList("shared-cp", "module-a-cp", "module-b-cp")),
                    eq(outputDir));
            verify(jarMojo).generateArchive(eq(outputDir), anyString());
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

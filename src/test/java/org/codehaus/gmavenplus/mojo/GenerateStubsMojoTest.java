package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.model.Build;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;
import org.apache.maven.toolchain.ToolchainManager;
import org.codehaus.gmavenplus.model.GroovyStubConfiguration;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.util.Collections;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;


/**
 * @author Keegan Witt
 */
public class GenerateStubsMojoTest {
    private static final String INTENTIONAL_EXCEPTION_MESSAGE = "Intentionally blowing up.";

    @Spy
    private GenerateStubsMojo generateStubsMojo;

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
        doReturn(new TreeSet<File>()).when(generateStubsMojo).getFiles(any(FileSet[].class), eq(false));
        doReturn(new TreeSet<File>()).when(generateStubsMojo).getStubs(any(File.class));
        generateStubsMojo.project = mock(MavenProject.class);
        generateStubsMojo.stubsOutputDirectory = mock(File.class);
        doReturn(mock(Build.class)).when(generateStubsMojo.project).getBuild();
        generateStubsMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(new Version(1, 8, 2)).when(generateStubsMojo.classWrangler).getGroovyVersion();
        generateStubsMojo.toolchainManager = mock(ToolchainManager.class);
    }

    @Test
    public void testCallsExpectedMethods() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        doNothing().when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateStubsMojo.execute();
        verify(generateStubsMojo, times(1)).doStubGeneration(anySet(), anyList(), any(File.class));
        verify(generateStubsMojo, times(1)).logGeneratedStubs(any(File.class));
        verify(generateStubsMojo, times(1)).resetStubModifiedDates(anySet());
    }

    @Test
    public void testSkipsLoggingAndResettingStubDatesWhenUpToDate() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        doAnswer(invocation -> {
            generateStubsMojo.stubsGenerated = false;
            return null;
        }).when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateStubsMojo.execute();
        verify(generateStubsMojo, times(1)).doStubGeneration(anySet(), anyList(), any(File.class));
        verify(generateStubsMojo, never()).logGeneratedStubs(any(File.class));
        verify(generateStubsMojo, never()).resetStubModifiedDates(anySet());
        verify(generateStubsMojo.project, times(1)).addCompileSourceRoot(any());
    }

    @Test(expected = MojoExecutionException.class)
    public void testClassNotFoundExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        doThrow(new ClassNotFoundException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateStubsMojo.execute();
    }

    @Test
    public void testInvocationTargetExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        Exception cause = new RuntimeException(INTENTIONAL_EXCEPTION_MESSAGE);
        doThrow(new InvocationTargetException(cause, INTENTIONAL_EXCEPTION_MESSAGE)).when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        try {
            generateStubsMojo.execute();
            org.junit.Assert.fail("Expected MojoExecutionException");
        } catch (MojoExecutionException e) {
            org.junit.Assert.assertSame(cause, e.getCause());
        }
    }

    @Test(expected = MojoExecutionException.class)
    public void testInstantiationExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        doThrow(new InstantiationException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateStubsMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testIllegalAccessExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        doThrow(new IllegalAccessException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateStubsMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testDependencyResolutionRequiredExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(mock(DependencyResolutionRequiredException.class)).when(generateStubsMojo.project).getCompileClasspathElements();
        generateStubsMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testMalformedURLExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateStubsMojo).groovyVersionSupportsAction();
        doThrow(new MalformedURLException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateStubsMojo.execute();
    }

    @Test
    public void testGroovyVersionSupportsActionTrue() {
        doReturn(Version.parseFromString("1.5.0")).when(generateStubsMojo.classWrangler).getGroovyVersion();
        assertTrue(generateStubsMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testGroovyVersionSupportsActionFalse() {
        doReturn(Version.parseFromString("1.0")).when(generateStubsMojo.classWrangler).getGroovyVersion();
        assertFalse(generateStubsMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testReleaseWinsOverCompilerTargetWhenSettingStubTargetBytecode() throws Exception {
        Set<File> sources = new TreeSet<>();
        sources.add(mock(File.class));
        Properties properties = new Properties();
        properties.setProperty("maven.compiler.release", "17");
        properties.setProperty("maven.compiler.target", "11");
        doReturn(properties).when(generateStubsMojo.project).getProperties();
        doReturn(true).when(generateStubsMojo).performInProcessStubGeneration(any(GroovyStubConfiguration.class), anyList());

        generateStubsMojo.doStubGeneration(sources, Collections.emptyList(), mock(File.class));

        ArgumentCaptor<GroovyStubConfiguration> configurationCaptor = ArgumentCaptor.forClass(GroovyStubConfiguration.class);
        verify(generateStubsMojo).performInProcessStubGeneration(configurationCaptor.capture(), anyList());
        Assert.assertEquals("17", configurationCaptor.getValue().getTargetBytecode());
    }

}

package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.model.Build;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockitoAnnotations;
import org.mockito.Spy;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.util.TreeSet;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;


/**
 * @author Keegan Witt
 */
public class GenerateTestStubsMojoTest {
    private static final String INTENTIONAL_EXCEPTION_MESSAGE = "Intentionally blowing up.";

    @Spy
    private GenerateTestStubsMojo generateTestStubsMojo;

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
        doReturn(new TreeSet<File>()).when(generateTestStubsMojo).getTestFiles(any(FileSet[].class), eq(false));
        doReturn(new TreeSet<File>()).when(generateTestStubsMojo).getStubs(any(File.class));
        generateTestStubsMojo.project = mock(MavenProject.class);
        generateTestStubsMojo.testStubsOutputDirectory = mock(File.class);
        doReturn(mock(Build.class)).when(generateTestStubsMojo.project).getBuild();
        generateTestStubsMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(new Version(1, 8, 2)).when(generateTestStubsMojo.classWrangler).getGroovyVersion();
    }

    @Test
    public void testCallsExpectedMethods() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        doNothing().when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateTestStubsMojo.execute();
        verify(generateTestStubsMojo, times(1)).doStubGeneration(anySet(), anyList(), any(File.class));
        verify(generateTestStubsMojo, times(1)).logGeneratedStubs(any(File.class));
        verify(generateTestStubsMojo, times(1)).resetStubModifiedDates(anySet());
    }

    @Test
    public void testSkipsLoggingAndResettingStubDatesWhenUpToDate() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        doAnswer(invocation -> {
            generateTestStubsMojo.stubsGenerated = false;
            return null;
        }).when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateTestStubsMojo.execute();
        verify(generateTestStubsMojo, times(1)).doStubGeneration(anySet(), anyList(), any(File.class));
        verify(generateTestStubsMojo, never()).logGeneratedStubs(any(File.class));
        verify(generateTestStubsMojo, never()).resetStubModifiedDates(anySet());
        verify(generateTestStubsMojo.project, times(1)).addTestCompileSourceRoot(any());
    }

    @Test
    public void testSkipped() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        generateTestStubsMojo.skipTests = true;
        generateTestStubsMojo.execute();
        verify(generateTestStubsMojo, never()).doStubGeneration(anySet(), anyList(), any(File.class));
    }

    @Test(expected = MojoExecutionException.class)
    public void testClassNotFoundExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        doThrow(new ClassNotFoundException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateTestStubsMojo.execute();
    }

    @Test
    public void testInvocationTargetExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        Exception cause = new RuntimeException(INTENTIONAL_EXCEPTION_MESSAGE);
        doThrow(new InvocationTargetException(cause, INTENTIONAL_EXCEPTION_MESSAGE)).when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        try {
            generateTestStubsMojo.execute();
            org.junit.Assert.fail("Expected MojoExecutionException");
        } catch (MojoExecutionException e) {
            org.junit.Assert.assertSame(cause, e.getCause());
        }
    }

    @Test(expected = MojoExecutionException.class)
    public void testInstantiationExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        doThrow(new InstantiationException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateTestStubsMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testIllegalAccessExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        doThrow(new IllegalAccessException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateTestStubsMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testDependencyResolutionRequiredExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(mock(DependencyResolutionRequiredException.class)).when(generateTestStubsMojo.project).getTestClasspathElements();
        generateTestStubsMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testMalformedURLExceptionThrowsMojoExecutionException() throws Exception {
        doReturn(true).when(generateTestStubsMojo).groovyVersionSupportsAction();
        doThrow(new MalformedURLException(INTENTIONAL_EXCEPTION_MESSAGE)).when(generateTestStubsMojo).doStubGeneration(anySet(), anyList(), any(File.class));
        generateTestStubsMojo.execute();
    }

    @Test
    public void testGroovyVersionSupportsActionTrue() {
        doReturn(Version.parseFromString("1.5.0")).when(generateTestStubsMojo.classWrangler).getGroovyVersion();
        assertTrue(generateTestStubsMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testGroovyVersionSupportsActionFalse() {
        doReturn(Version.parseFromString("1.0")).when(generateTestStubsMojo.classWrangler).getGroovyVersion();
        assertFalse(generateTestStubsMojo.groovyVersionSupportsAction());
    }

}

package org.codehaus.gmavenplus.mojo;

import org.apache.maven.artifact.DependencyResolutionRequiredException;
import org.apache.maven.model.Build;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.apache.maven.shared.model.fileset.FileSet;
import org.apache.maven.toolchain.ToolchainManager;
import org.codehaus.gmavenplus.model.GroovyCompileConfiguration;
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
public class CompileMojoTest {
    private static final String INTENTIONAL_EXCEPTION_MESSAGE = "Intentionally blowing up.";

    @Spy
    private CompileMojo compileMojo;

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
        Set<File> sources = new TreeSet<>();
        sources.add(mock(File.class));
        doReturn(sources).when(compileMojo).getTestFiles(any(FileSet[].class), eq(false));
        compileMojo.outputDirectory = mock(File.class);
        compileMojo.project = mock(MavenProject.class);
        doReturn(mock(Build.class)).when(compileMojo.project).getBuild();
        doReturn(true).when(compileMojo).groovyVersionSupportsAction();
        compileMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(new Version(1, 5, 0)).when(compileMojo.classWrangler).getGroovyVersion();
        compileMojo.toolchainManager = mock(ToolchainManager.class);
    }

    @Test
    public void testCallsExpectedMethods() throws Exception {
        doNothing().when(compileMojo).doCompile(anySet(), anyList(), any(File.class));
        compileMojo.execute();
        verify(compileMojo, never()).logPluginClasspath();
    }

    @Test(expected = MojoExecutionException.class)
    public void testClassNotFoundExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(new ClassNotFoundException(INTENTIONAL_EXCEPTION_MESSAGE)).when(compileMojo).doCompile(anySet(), anyList(), any(File.class));
        compileMojo.execute();
    }

    @Test
    public void testInvocationTargetExceptionThrowsMojoExecutionException() throws Exception {
        Exception cause = new RuntimeException(INTENTIONAL_EXCEPTION_MESSAGE);
        doThrow(new InvocationTargetException(cause, INTENTIONAL_EXCEPTION_MESSAGE)).when(compileMojo).doCompile(anySet(), anyList(), any(File.class));
        try {
            compileMojo.execute();
            Assert.fail("Expected MojoExecutionException");
        } catch (MojoExecutionException e) {
            Assert.assertSame(cause, e.getCause());
        }
    }

    @Test(expected = MojoExecutionException.class)
    public void testInstantiationExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(new InstantiationException(INTENTIONAL_EXCEPTION_MESSAGE)).when(compileMojo).doCompile(anySet(), anyList(), any(File.class));
        compileMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testIllegalAccessExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(new IllegalAccessException(INTENTIONAL_EXCEPTION_MESSAGE)).when(compileMojo).doCompile(anySet(), anyList(), any(File.class));
        compileMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testDependencyResolutionRequiredExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(mock(DependencyResolutionRequiredException.class)).when(compileMojo.project).getCompileClasspathElements();
        compileMojo.execute();
    }

    @Test(expected = MojoExecutionException.class)
    public void testMalformedURLExceptionThrowsMojoExecutionException() throws Exception {
        doThrow(new MalformedURLException(INTENTIONAL_EXCEPTION_MESSAGE)).when(compileMojo).doCompile(anySet(), anyList(), any(File.class));
        compileMojo.execute();
    }

    @Test
    public void testGroovyVersionSupportsActionTrue() {
        compileMojo = new CompileMojo();
        compileMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(new Version(1, 5, 0)).when(compileMojo.classWrangler).getGroovyVersion();
        assertTrue(compileMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testGroovyVersionSupportsActionFalse() {
        compileMojo = new CompileMojo();
        compileMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(new Version(1, 0)).when(compileMojo.classWrangler).getGroovyVersion();
        assertFalse(compileMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testReleaseWinsOverCompilerTargetWhenSettingCompileTargetBytecode() throws Exception {
        Set<File> sources = new TreeSet<>();
        sources.add(mock(File.class));
        Properties properties = new Properties();
        properties.setProperty("maven.compiler.release", "17");
        properties.setProperty("maven.compiler.target", "11");
        doReturn(properties).when(compileMojo.project).getProperties();
        doReturn(true).when(compileMojo).performInProcessCompilation(any(GroovyCompileConfiguration.class), anyList());

        compileMojo.doCompile(sources, Collections.emptyList(), mock(File.class));

        ArgumentCaptor<GroovyCompileConfiguration> configurationCaptor = ArgumentCaptor.forClass(GroovyCompileConfiguration.class);
        verify(compileMojo).performInProcessCompilation(configurationCaptor.capture(), anyList());
        Assert.assertEquals("17", configurationCaptor.getValue().getTargetBytecode());
    }

}

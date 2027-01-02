package org.codehaus.gmavenplus.util;

import org.apache.maven.plugin.logging.Log;
import org.codehaus.gmavenplus.model.internal.Version;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static java.util.Collections.emptyList;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;


/**
 * Unit tests for the ClassWrangler class.
 *
 * @author Keegan Witt
 */
public class ClassWranglerTest {

    private ClassLoader originalContextClassLoader;

    @Rule
    public TemporaryFolder tmpDir = new TemporaryFolder();

    @Before
    public void saveContextClassLoader() {
        originalContextClassLoader = Thread.currentThread().getContextClassLoader();
    }

    @After
    public void restoreContextClassLoader() {
        Thread.currentThread().setContextClassLoader(originalContextClassLoader);
    }

    @Test
    public void testGetGroovyJar() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doThrow(new ClassNotFoundException("Throwing exception to force GMavenPlus to get version from jar.")).when(classWrangler).getClass(anyString());
        doReturn("some/path/groovy-all-1.5.0.jar").when(classWrangler).getJarPath();
        assertEquals("groovy-all-1.5.0.jar", classWrangler.getGroovyJar());
    }

    @Test
    public void testGetGroovyVersionStringFromGroovySystemThenFromInvokerHelper() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doThrow(new ClassNotFoundException("Throwing exception to force GMavenPlus to try other methods."))
                .when(classWrangler).getClass(anyString());
        doReturn("some/path/groovy-all-1.5.0.jar").when(classWrangler).getJarPath();
        ArgumentCaptor<String> classArg = ArgumentCaptor.forClass(String.class);
        classWrangler.getGroovyVersionString();
        verify(classWrangler, times(2)).getClass(classArg.capture());
        assertEquals("groovy.lang.GroovySystem", classArg.getAllValues().get(0));
        assertEquals("org.codehaus.groovy.runtime.InvokerHelper", classArg.getAllValues().get(1));
    }

    @Test
    public void testGetGroovyVersionStringFromJar() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doThrow(new ClassNotFoundException("Throwing exception to force GMavenPlus to get version from jar.")).when(classWrangler).getClass(anyString());
        doReturn("some/path/groovy-all-1.5.0.jar").when(classWrangler).getJarPath();
        assertEquals("1.5.0", classWrangler.getGroovyVersionString());
    }

    @Test
    public void testGetGroovyVersionWithIndyFromJar() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doThrow(new ClassNotFoundException("Throwing exception to force GMavenPlus to get version from jar.")).when(classWrangler).getClass(anyString());
        doReturn("some/path/groovy-all-2.4.0-indy.jar").when(classWrangler).getJarPath();
        assertEquals("2.4.0", classWrangler.getGroovyVersion().toString());
    }

    @Test
    public void testGetGroovyVersionWithGrooidFromJar() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doThrow(new ClassNotFoundException("Throwing exception to force GMavenPlus to get version from jar.")).when(classWrangler).getClass(anyString());
        doReturn("some/path/groovy-all-2.4.0-grooid.jar").when(classWrangler).getJarPath();
        assertEquals("2.4.0", classWrangler.getGroovyVersion().toString());
    }

    @Test
    public void testIsGroovyIndyTrue() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doReturn(null).when(classWrangler).getClass(anyString());  // make it appear Groovy is indy
        assertTrue(classWrangler.isGroovyIndy());
    }

    @Test
    public void testIsGroovyIndyFalse() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        doThrow(new ClassNotFoundException("Throwing exception to make it appear Groovy is not indy.")).when(classWrangler).getClass(anyString());
        assertFalse(classWrangler.isGroovyIndy());
    }

    @Test
    public void testGroovyAtLeast() {
        Version v1 = new Version(1, 5, 0);
        Version v2 = new Version(1, 5, 0);
        Version v3 = new Version(1, 6, 0);
        Version v0 = new Version(1, 4, 0);

        assertTrue(ClassWrangler.groovyAtLeast(v1, v2));
        assertTrue(ClassWrangler.groovyAtLeast(v3, v1));
        assertFalse(ClassWrangler.groovyAtLeast(v0, v1));
    }

    @Test
    public void testGroovyIs() {
        Version v1 = new Version(1, 5, 0);
        Version v2 = new Version(1, 5, 0);
        Version v3 = new Version(1, 6, 0);

        assertTrue(ClassWrangler.groovyIs(v1, v2));
        assertFalse(ClassWrangler.groovyIs(v1, v3));
    }

    @Test
    public void testGroovyNewerThan() {
        Version v1 = new Version(1, 5, 0);
        Version v2 = new Version(1, 5, 0);
        Version v3 = new Version(1, 6, 0);

        assertTrue(ClassWrangler.groovyNewerThan(v3, v1));
        assertFalse(ClassWrangler.groovyNewerThan(v1, v2));
        assertFalse(ClassWrangler.groovyNewerThan(v1, v3));
    }

    @Test
    public void testGroovyOlderThan() {
        Version v1 = new Version(1, 5, 0);
        Version v2 = new Version(1, 5, 0);
        Version v0 = new Version(1, 4, 0);

        assertTrue(ClassWrangler.groovyOlderThan(v0, v1));
        assertFalse(ClassWrangler.groovyOlderThan(v1, v2));
        assertFalse(ClassWrangler.groovyOlderThan(v1, v0));
    }

    @Test
    public void testGetGroovyVersionPreservesCause() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        IllegalArgumentException cause = new IllegalArgumentException("Unparseable version");
        doThrow(cause).when(classWrangler).getGroovyVersionString();

        RuntimeException thrown = assertThrows(RuntimeException.class, classWrangler::getGroovyVersion);
        assertEquals("Unable to determine Groovy version. Is Groovy declared as a dependency?", thrown.getMessage());
        assertSame(cause, thrown.getCause());
    }

    @Test
    public void testGetGroovyJarPreservesCause() throws Exception {
        ClassWrangler classWrangler = spy(new ClassWrangler(emptyList(), null, mock(Log.class)));
        ClassNotFoundException cause = new ClassNotFoundException("groovy.lang.GroovyObject");
        doThrow(cause).when(classWrangler).getJarPath();

        RuntimeException thrown = assertThrows(RuntimeException.class, classWrangler::getGroovyJar);
        assertEquals("Unable to determine Groovy version. Is Groovy declared as a dependency?", thrown.getMessage());
        assertSame(cause, thrown.getCause());
    }

    @Test
    public void testCloseRestoresContextClassLoader() throws Exception {
        ClassWrangler classWrangler = new ClassWrangler(emptyList(), null, mock(Log.class));
        assertSame(classWrangler.getClassLoader(), Thread.currentThread().getContextClassLoader());

        classWrangler.close();
        assertSame(originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    public void testCloseIsIdempotent() throws Exception {
        ClassWrangler classWrangler = new ClassWrangler(emptyList(), null, mock(Log.class));
        classWrangler.close();
        classWrangler.close();
        assertSame(originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    public void testCloseReleasesJarFileHandle() throws Exception {
        File jarFile = tmpDir.newFile("sample.jar");
        try (JarOutputStream jos = new JarOutputStream(new FileOutputStream(jarFile))) {
            jos.putNextEntry(new JarEntry("sample/resource.txt"));
            jos.write("hello".getBytes("UTF-8"));
            jos.closeEntry();
        }

        try (ClassWrangler classWrangler = new ClassWrangler(Collections.singletonList(jarFile.getAbsolutePath()), null, mock(Log.class))) {
            assertNotNull(classWrangler.getClassLoader().getResource("sample/resource.txt"));
        }

        assertSame(originalContextClassLoader, Thread.currentThread().getContextClassLoader());
        Files.delete(jarFile.toPath());
        assertFalse(jarFile.exists());
    }

    @Test
    public void testCloseRestoresContextClassLoaderEvenWhenCloseFails() throws Exception {
        ClassWrangler classWrangler = new ClassWrangler(emptyList(), null, mock(Log.class)) {
            @Override
            protected ClassLoader createNewClassLoader(List<?> classpath, ClassLoader parent) {
                return new URLClassLoader(new URL[0], parent) {
                    @Override
                    public void close() throws IOException {
                        throw new IOException("close failure");
                    }
                };
            }
        };

        try {
            classWrangler.close();
            fail("Expected IOException");
        } catch (IOException e) {
            assertEquals("close failure", e.getMessage());
        }
        assertSame(originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

}

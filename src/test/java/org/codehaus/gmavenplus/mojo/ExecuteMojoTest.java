package org.codehaus.gmavenplus.mojo;

import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.execution.ExecutionEvent;
import org.apache.maven.execution.ExecutionListener;
import org.apache.maven.execution.MavenExecutionRequest;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugin.descriptor.MojoDescriptor;
import org.apache.maven.project.MavenProject;
import org.codehaus.gmavenplus.model.internal.Version;
import org.codehaus.gmavenplus.util.ClassWrangler;
import org.codehaus.gmavenplus.util.FileUtils;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.MockitoAnnotations;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;


/**
 * Unit tests for the ExecuteMojo class.
 *
 * @author Keegan Witt
 */
public class ExecuteMojoTest {
    private ExecuteMojo executeMojo;

    @Rule
    public TemporaryFolder tmpDir = new TemporaryFolder();

    @Before
    public void setup() {
        MockitoAnnotations.openMocks(this);
        executeMojo = new ExecuteMojo();
        executeMojo.bindPropertiesToSeparateVariables = true;
        executeMojo.mojoExecution = mock(MojoExecution.class);
        executeMojo.project = mock(MavenProject.class);
        MojoDescriptor mockMojoDescriptor = mock(MojoDescriptor.class);
        doReturn(mockMojoDescriptor).when(executeMojo.mojoExecution).getMojoDescriptor();
        doReturn("execute").when(mockMojoDescriptor).getGoal();
    }

    @Test
    public void testScriptString() throws Exception {
        File file = tmpDir.newFile();
        String line = "hello world";
        executeMojo.scripts = new String[]{"new File('" + file.getAbsolutePath().replaceAll("\\\\", "/") + "').withWriter { w -> w << '" + line + "' }"};

        executeMojo.execute();
        BufferedReader reader = new BufferedReader(new FileReader(file));
        String actualLine = reader.readLine();
        FileUtils.closeQuietly(reader);

        assertEquals(line, actualLine);
    }

    @Test
    public void testScriptExceptionUnwrapsInvocationTargetException() throws Exception {
        executeMojo.scripts = new String[]{"throw new RuntimeException('This is the REAL problem')"};
        try {
            executeMojo.execute();
            org.junit.Assert.fail("Expected MojoExecutionException");
        } catch (MojoExecutionException e) {
            assertTrue(e.getCause() instanceof RuntimeException);
            assertEquals("This is the REAL problem", e.getCause().getMessage());
        }
    }

    @Test
    public void testScriptMojoExecutionExceptionIsRethrownDirectly() throws Exception {
        executeMojo.scripts = new String[]{"throw new org.apache.maven.plugin.MojoExecutionException('Direct execution failure')"};
        try {
            executeMojo.execute();
            org.junit.Assert.fail("Expected MojoExecutionException");
        } catch (MojoExecutionException e) {
            assertEquals("Direct execution failure", e.getMessage());
            assertNull(e.getCause());
        }
    }

    @Test
    public void testScriptMojoFailureExceptionIsRethrownDirectly() throws Exception {
        executeMojo.scripts = new String[]{"throw new org.apache.maven.plugin.MojoFailureException('Direct build failure')"};
        try {
            executeMojo.execute();
            org.junit.Assert.fail("Expected MojoFailureException");
        } catch (MojoFailureException e) {
            assertEquals("Direct build failure", e.getMessage());
        }
    }

    @Test
    public void testScriptPath() throws Exception {
        executeMojo.sourceEncoding = "UTF-8";
        File file = new File("target/testFile.txt");
        String line = "Hello world!";
        executeMojo.scripts = new String[]{new File("src/test/resources/testScript.groovy").getCanonicalPath()};

        String actualLine;
        try {
            executeMojo.execute();
        } finally {
            BufferedReader reader = new BufferedReader(new FileReader(file));
            actualLine = reader.readLine();
            FileUtils.closeQuietly(reader);
            if (!file.delete()) {
                System.err.println("Unable to delete " + file.getAbsolutePath());
            }
        }

        assertEquals(line, actualLine);
    }

    @Test
    public void testScriptURL() throws Exception {
        executeMojo.sourceEncoding = "UTF-8";
        File file = new File("target/testFile.txt");
        String line = "Hello world!";
        executeMojo.scripts = new String[]{new File("src/test/resources/testScript.groovy").toURI().toURL().toString()};

        String actualLine;
        try {
            executeMojo.execute();
        } finally {
            BufferedReader reader = new BufferedReader(new FileReader(file));
            actualLine = reader.readLine();
            FileUtils.closeQuietly(reader);
            if (!file.delete()) {
                System.err.println("Unable to delete " + file.getAbsolutePath());
            }
        }

        assertEquals(line, actualLine);
    }

    @Test
    public void testGroovyVersionSupportsActionTrue() {
        executeMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(Version.parseFromString("1.5.0")).when(executeMojo.classWrangler).getGroovyVersion();
        assertTrue(executeMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testGroovyVersionSupportsActionFalse() {
        executeMojo.classWrangler = mock(ClassWrangler.class);
        doReturn(Version.parseFromString("1.0")).when(executeMojo.classWrangler).getGroovyVersion();
        assertFalse(executeMojo.groovyVersionSupportsAction());
    }

    @Test
    public void testExecuteRestoresContextClassLoaderAndClosesClassWrangler() throws Exception {
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        executeMojo.scripts = new String[]{"1 + 1"};

        executeMojo.execute();

        assertSame(originalTccl, Thread.currentThread().getContextClassLoader());
        assertNull(executeMojo.classWrangler);
    }

    @Test
    public void testExecuteRestoresContextClassLoaderOnScriptFailure() throws Exception {
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        executeMojo.scripts = new String[]{"throw new RuntimeException('boom')"};

        try {
            executeMojo.execute();
            org.junit.Assert.fail("Expected MojoExecutionException");
        } catch (MojoExecutionException expected) {
            assertSame(originalTccl, Thread.currentThread().getContextClassLoader());
            assertNull(executeMojo.classWrangler);
        }
    }

    @Test
    public void testExecuteDefersClosingUntilSessionEndWhenSessionPresent() throws Exception {
        ClassLoader originalTccl = Thread.currentThread().getContextClassLoader();
        MavenExecutionRequest request = new DefaultMavenExecutionRequest();
        ExecutionListener delegate = mock(ExecutionListener.class);
        request.setExecutionListener(delegate);
        MavenSession session = mock(MavenSession.class);
        doReturn(request).when(session).getRequest();
        executeMojo.session = session;
        executeMojo.scripts = new String[]{"1 + 1"};

        executeMojo.execute();

        assertSame(originalTccl, Thread.currentThread().getContextClassLoader());
        assertNull(executeMojo.classWrangler);
        assertTrue(request.getExecutionListener() instanceof ExecuteMojo.SessionCleanupExecutionListener);

        ExecutionEvent sessionEndEvent = mock(ExecutionEvent.class);
        request.getExecutionListener().sessionEnded(sessionEndEvent);

        verify(delegate).sessionEnded(sessionEndEvent);
        assertSame(delegate, request.getExecutionListener());
    }

    @Test
    public void testScriptClasspathDirectoryWithTransitiveSources() throws Exception {
        File sourceRoot = tmpDir.newFolder("groovy-src");
        File pkgDir = new File(sourceRoot, "org/example");
        assertTrue(pkgDir.mkdirs());
        writeFile(new File(pkgDir, "BaseHelper.groovy"),
                "package org.example\nclass BaseHelper { static String prefix() { 'hello' } }\n");
        writeFile(new File(pkgDir, "GreetingHelper.groovy"),
                "package org.example\nclass GreetingHelper { static String greet(String name) { \"${BaseHelper.prefix()}, ${name}!\" } }\n");

        File output = tmpDir.newFile();
        executeMojo.sourceEncoding = "UTF-8";
        executeMojo.scriptClasspath = new String[]{sourceRoot.getCanonicalPath()};
        executeMojo.scripts = new String[]{
                "import org.example.GreetingHelper\n"
                        + "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = GreetingHelper.greet('world')"
        };

        executeMojo.execute();

        assertEquals("hello, world!", readFirstLine(output));
    }

    @Test
    public void testScriptClasspathFileAndDirectoryOrderIndependent() throws Exception {
        File sourceRoot = tmpDir.newFolder("dir-src");
        File pkgDir = new File(sourceRoot, "org/example");
        assertTrue(pkgDir.mkdirs());
        writeFile(new File(pkgDir, "DirHelper.groovy"),
                "package org.example\nclass DirHelper { static String value() { 'from-dir' } }\n");

        File standaloneFile = tmpDir.newFile("StandaloneHelper.groovy");
        writeFile(standaloneFile,
                "package org.other\nimport org.example.DirHelper\n"
                        + "class StandaloneHelper { static String combined() { DirHelper.value() + '+from-file' } }\n");

        File output = tmpDir.newFile();
        executeMojo.sourceEncoding = "UTF-8";
        executeMojo.scriptClasspath = new String[]{
                standaloneFile.getCanonicalPath(),
                sourceRoot.getCanonicalPath()
        };
        executeMojo.scripts = new String[]{
                "import org.other.StandaloneHelper\n"
                        + "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = StandaloneHelper.combined()"
        };

        executeMojo.execute();

        assertEquals("from-dir+from-file", readFirstLine(output));
    }

    @Test
    public void testScriptClasspathFileUrls() throws Exception {
        File sourceRoot = tmpDir.newFolder("url-dir");
        File pkgDir = new File(sourceRoot, "org/example");
        assertTrue(pkgDir.mkdirs());
        writeFile(new File(pkgDir, "UrlDirHelper.groovy"),
                "package org.example\nclass UrlDirHelper { static String part() { 'url-dir' } }\n");

        File urlFile = tmpDir.newFile("UrlFileHelper.groovy");
        writeFile(urlFile,
                "package org.example\nclass UrlFileHelper { static String part() { 'url-file' } }\n");

        File output = tmpDir.newFile();
        executeMojo.sourceEncoding = "UTF-8";
        executeMojo.scriptClasspath = new String[]{
                sourceRoot.toURI().toURL().toString(),
                urlFile.toURI().toURL().toString()
        };
        executeMojo.scripts = new String[]{
                "import org.example.UrlDirHelper\n"
                        + "import org.example.UrlFileHelper\n"
                        + "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = UrlDirHelper.part() + ':' + UrlFileHelper.part()"
        };

        executeMojo.execute();

        assertEquals("url-dir:url-file", readFirstLine(output));
    }

    @Test
    public void testScriptClasspathRelativeToProjectBasedir() throws Exception {
        File basedir = tmpDir.newFolder("project-base");
        File pkgDir = new File(basedir, "src/main/script/org/example");
        assertTrue(pkgDir.mkdirs());
        writeFile(new File(pkgDir, "RelativeHelper.groovy"),
                "package org.example\nclass RelativeHelper { static String message() { 'relative-ok' } }\n");
        doReturn(basedir).when(executeMojo.project).getBasedir();

        File output = tmpDir.newFile();
        executeMojo.scriptClasspath = new String[]{"src/main/script"};
        executeMojo.scripts = new String[]{
                "import org.example.RelativeHelper\n"
                        + "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = RelativeHelper.message()"
        };

        executeMojo.execute();

        assertEquals("relative-ok", readFirstLine(output));
    }

    @Test
    public void testScriptClasspathMissingEntryThrows() {
        executeMojo.scriptClasspath = new String[]{new File(tmpDir.getRoot(), "does-not-exist").getAbsolutePath()};
        executeMojo.scripts = new String[]{"1 + 1"};

        assertThrows(MojoExecutionException.class, () -> executeMojo.execute());
    }

    @Test
    public void testScriptClasspathBlankEntriesIgnored() throws Exception {
        File output = tmpDir.newFile();
        executeMojo.scriptClasspath = new String[]{null, "   "};
        executeMojo.scripts = new String[]{
                "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = 'ok'"
        };

        executeMojo.execute();

        assertEquals("ok", readFirstLine(output));
    }

    @Test
    public void testCompiledScriptInlineWithBindingAccess() throws Exception {
        File sourceDirectory = tmpDir.newFolder();
        writeFile(new File(sourceDirectory, "GreetingFormatter.groovy"),
                "class GreetingFormatter { static String format(prefix, who) { \"$prefix, $who!\" } }");
        File output = tmpDir.newFile();
        executeMojo.scriptClasspath = new String[]{sourceDirectory.getAbsolutePath()};
        executeMojo.properties.put("greetingPrefix", "Hello");
        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("greeter", "def greet(who) { GreetingFormatter.format(greetingPrefix, who) }");
        executeMojo.scripts = new String[]{
                "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = greeter.greet('world')"
        };

        executeMojo.execute();

        assertNotNull(executeMojo.properties.get("greeter"));
        assertEquals("Hello, world!", readFirstLine(output));
    }

    @Test
    public void testCompiledScriptGroovyClass() throws Exception {
        File output = tmpDir.newFile();
        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("calc", "class Calculator { int add(int a, int b) { a + b } }");
        executeMojo.scripts = new String[]{
                "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = String.valueOf(calc.add(2, 3))"
        };

        executeMojo.execute();

        assertNotNull(executeMojo.properties.get("calc"));
        assertEquals("5", readFirstLine(output));
    }

    @Test
    public void testCompiledScriptFileAndUrl() throws Exception {
        executeMojo.sourceEncoding = "UTF-8";
        File fileHelper = tmpDir.newFile("FileHelper.groovy");
        writeFile(fileHelper, "def fromFile() { 'file-ok' }");
        File urlHelper = tmpDir.newFile("UrlHelper.groovy");
        writeFile(urlHelper, "class UrlHelper { String fromUrl() { 'url-ok' } }");
        File output = tmpDir.newFile();

        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("fileHelper", fileHelper.getCanonicalPath());
        executeMojo.compiledScripts.put("urlHelper", urlHelper.toURI().toURL().toString());
        executeMojo.scripts = new String[]{
                "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = fileHelper.fromFile() + ':' + urlHelper.fromUrl()"
        };

        executeMojo.execute();

        assertEquals("file-ok:url-ok", readFirstLine(output));
    }

    @Test
    public void testCompiledScriptBlankNameThrows() {
        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("   ", "def f() { 1 }");
        executeMojo.scripts = new String[]{"1 + 1"};

        assertThrows(MojoExecutionException.class, () -> executeMojo.execute());
    }

    @Test
    public void testCompiledScriptNullBodyThrows() {
        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("helper", null);
        executeMojo.scripts = new String[]{"1 + 1"};

        assertThrows(MojoExecutionException.class, () -> executeMojo.execute());
    }

    @Test
    public void testCompiledScriptMissingUrlRespectsContinueExecuting() throws Exception {
        File missingFile = new File(tmpDir.getRoot(), "does-not-exist.groovy");
        File output = tmpDir.newFile();

        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("missing", missingFile.toURI().toURL().toString());
        executeMojo.scripts = new String[]{
                "new File('" + output.getAbsolutePath().replace("\\", "/") + "').text = 'ran'"
        };

        executeMojo.continueExecuting = false;
        assertThrows(MojoExecutionException.class, () -> executeMojo.execute());

        executeMojo.continueExecuting = true;
        executeMojo.execute();
        assertEquals("ran", readFirstLine(output));
    }

    private static String readFirstLine(final File file) throws Exception {
        BufferedReader reader = new BufferedReader(new FileReader(file));
        try {
            return reader.readLine();
        } finally {
            FileUtils.closeQuietly(reader);
        }
    }

    private static void writeFile(final File file, final String content) throws Exception {
        FileWriter writer = new FileWriter(file);
        try {
            writer.write(content);
        } finally {
            FileUtils.closeQuietly(writer);
        }
    }

}

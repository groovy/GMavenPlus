package org.codehaus.gmavenplus.mojo;

import org.apache.maven.plugin.MojoExecution;
import org.apache.maven.plugin.MojoExecutionException;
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
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;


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
    public void testCompiledScriptInlineWithBindingAccess() throws Exception {
        File output = tmpDir.newFile();
        executeMojo.properties.put("greetingPrefix", "Hello");
        executeMojo.compiledScripts = new LinkedHashMap<>();
        executeMojo.compiledScripts.put("greeter", "def greet(who) { \"${greetingPrefix}, ${who}!\" }");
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

    private static String readFirstLine(File file) throws Exception {
        BufferedReader reader = new BufferedReader(new FileReader(file));
        try {
            return reader.readLine();
        } finally {
            FileUtils.closeQuietly(reader);
        }
    }

    private static void writeFile(File file, String content) throws Exception {
        FileWriter writer = new FileWriter(file);
        try {
            writer.write(content);
        } finally {
            FileUtils.closeQuietly(writer);
        }
    }

}
